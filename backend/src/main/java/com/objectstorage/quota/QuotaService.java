package com.objectstorage.quota;

import com.objectstorage.common.exception.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.UUID;

/**
 * Quota application service managing default quota init, read-only usage summaries, and
 * atomic pessimistic-locked reservations/conversions/releases/bucket moves.
 *
 * Always locks {@code storage_quotas} before mutating {@code quota_reservations} (fixed lock order).
 */
@Service
public class QuotaService {

    private final StorageQuotaRepository quotaRepository;
    private final QuotaReservationRepository reservationRepository;
    private final Clock clock;

    QuotaService(StorageQuotaRepository quotaRepository,
                 QuotaReservationRepository reservationRepository,
                 Clock clock) {
        this.quotaRepository = Objects.requireNonNull(quotaRepository, "quotaRepository must not be null");
        this.reservationRepository = Objects.requireNonNull(
                reservationRepository, "reservationRepository must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
    }

    public record ReservationRef(UUID reservationId, long reservedBytes) {
    }

    /**
     * Queues a default 2 GiB quota record (zero usage across all five buckets) for the given user.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public long initializeDefaultQuota(UUID userId) {
        Objects.requireNonNull(userId, "userId must not be null");
        StorageQuotaEntity quota = StorageQuotaEntity.initializeDefault(userId, clock.instant());
        StorageQuotaEntity saved = quotaRepository.save(quota);
        return saved.getMaxQuotaBytes();
    }

    /**
     * Reads the authenticated user's quota summary inside a read-only transaction
     * without acquiring any pessimistic write lock. Never silently creates missing rows.
     */
    @Transactional(readOnly = true)
    public QuotaSummary getQuotaSummary(UUID userId) {
        Objects.requireNonNull(userId, "userId must not be null");
        StorageQuotaEntity quota = quotaRepository.findById(userId)
                .orElseThrow(() -> new IllegalStateException(
                        "Mandatory storage quota record is missing for authenticated user"));
        long totalAccounted = quota.getTotalAccountedBytes();
        long reserved = quota.getReservedBytes();
        long committed = Math.subtractExact(totalAccounted, reserved);
        return new QuotaSummary(
                quota.getMaxQuotaBytes(),
                committed,
                reserved,
                quota.getAvailableBytes(),
                quota.getUpdatedAt());
    }

    /**
     * Atomically locks the user's quota row, validates capacity, reserves bytes, and inserts
     * a HELD {@code quota_reservations} record linked to {@code uploadId}.
     * Caller must already have persisted the parent {@code upload_sessions} row in this tx.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public ReservationRef reserveForUpload(UUID userId, UUID uploadId, long bytes) {
        Objects.requireNonNull(userId, "userId must not be null");
        Objects.requireNonNull(uploadId, "uploadId must not be null");
        if (bytes <= 0L) {
            throw new IllegalArgumentException("bytes must be positive");
        }
        StorageQuotaEntity quota = lockQuota(userId);
        Instant now = monotonicNow(quota);
        if (!quota.canReserve(bytes)) {
            throw new ApiException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "quota-exceeded",
                    "Storage Quota Exceeded",
                    "Available storage quota is insufficient for this upload.",
                    "QUOTA_EXCEEDED");
        }
        quota.reserve(bytes, now);
        QuotaReservationEntity reservation =
                QuotaReservationEntity.holdForUpload(userId, uploadId, bytes, now);
        reservationRepository.saveAndFlush(reservation);
        return new ReservationRef(reservation.getReservationId(), bytes);
    }

    /**
     * Conditionally converts a HELD upload reservation into active usage exactly once.
     * Prevents double conversion using affected-row check on {@code WHERE reservation_state = 'HELD'}.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void convertUploadReservationToActive(UUID userId, UUID uploadId) {
        Objects.requireNonNull(userId, "userId must not be null");
        Objects.requireNonNull(uploadId, "uploadId must not be null");
        StorageQuotaEntity quota = lockQuota(userId);
        Instant now = monotonicNow(quota);
        QuotaReservationEntity reservation = reservationRepository.findByUploadIdAndUserId(uploadId, userId)
                .orElseThrow(() -> new IllegalStateException("Upload quota reservation not found"));
        int updated = reservationRepository.markConvertedIfHeld(reservation.getReservationId(), userId, now);
        if (updated != 1) {
            throw new IllegalStateException("Upload quota reservation is no longer HELD");
        }
        quota.convertReservationToActive(reservation.getReservedBytes(), now);
    }

    /**
     * Conditionally releases a HELD upload reservation exactly once (only when no object was
     * committed or object cleanup is confirmed).
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean releaseUploadReservationIfHeld(UUID userId, UUID uploadId) {
        Objects.requireNonNull(userId, "userId must not be null");
        Objects.requireNonNull(uploadId, "uploadId must not be null");
        StorageQuotaEntity quota = lockQuota(userId);
        Instant now = monotonicNow(quota);
        var opt = reservationRepository.findByUploadIdAndUserId(uploadId, userId);
        if (opt.isEmpty() || opt.get().getReservationState() != QuotaReservationState.HELD) {
            return false;
        }
        QuotaReservationEntity reservation = opt.get();
        int updated = reservationRepository.markReleasedIfHeld(reservation.getReservationId(), userId, now);
        if (updated != 1) {
            return false;
        }
        quota.releaseReservation(reservation.getReservedBytes(), now);
        return true;
    }

    /**
     * Atomically shifts a failed upload's reserved bytes to pending cleanup accounting so
     * charged quota stays held until confirmed physical removal or confirmed absence.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void holdReservationAsPendingCleanup(UUID userId, UUID uploadId) {
        Objects.requireNonNull(userId, "userId must not be null");
        Objects.requireNonNull(uploadId, "uploadId must not be null");
        StorageQuotaEntity quota = lockQuota(userId);
        Instant now = monotonicNow(quota);
        QuotaReservationEntity reservation = reservationRepository.findByUploadIdAndUserId(uploadId, userId)
                .orElseThrow(() -> new IllegalStateException("Upload quota reservation not found"));
        int updated = reservationRepository.markConvertedIfHeld(reservation.getReservationId(), userId, now);
        if (updated != 1) {
            return;
        }
        quota.convertReservationToActive(reservation.getReservedBytes(), now);
        quota.moveFileToPendingCleanup(reservation.getReservedBytes(), 0L, now);
    }

    /**
     * Atomically shifts a soft-deleted file's active and historical bytes into recycle bin accounting.
     * Available storage remains unchanged.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void moveToRecycleBin(UUID userId, long activeBytes, long historicalBytes) {
        Objects.requireNonNull(userId, "userId must not be null");
        if (activeBytes == 0L && historicalBytes == 0L) {
            return;
        }
        StorageQuotaEntity quota = lockQuota(userId);
        quota.moveToRecycleBin(activeBytes, historicalBytes, monotonicNow(quota));
    }

    /**
     * Atomically restores a file's active and historical bytes from recycle bin accounting.
     * Available storage remains unchanged.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void restoreFromRecycleBin(UUID userId, long activeBytes, long historicalBytes) {
        Objects.requireNonNull(userId, "userId must not be null");
        if (activeBytes == 0L && historicalBytes == 0L) {
            return;
        }
        StorageQuotaEntity quota = lockQuota(userId);
        quota.restoreFromRecycleBin(activeBytes, historicalBytes, monotonicNow(quota));
    }

    /**
     * Atomically transfers recycle-bin bytes into pending cleanup when permanent deletion or
     * 7-day retention expiry begins. Available storage remains unchanged until physical cleanup.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void moveRecycleBinToPendingCleanup(UUID userId, long bytes) {
        Objects.requireNonNull(userId, "userId must not be null");
        if (bytes == 0L) {
            return;
        }
        StorageQuotaEntity quota = lockQuota(userId);
        quota.moveRecycleBinToPendingCleanup(bytes, monotonicNow(quota));
    }

    /**
     * Releases pending cleanup bytes EXACTLY ONCE. Caller MUST hold an atomic conditional
     * {@code PENDING_CLEANUP -> PURGED} update in this same transaction (rowcount == 1).
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void releasePendingCleanup(UUID userId, long bytes) {
        Objects.requireNonNull(userId, "userId must not be null");
        if (bytes <= 0L) {
            return;
        }
        StorageQuotaEntity quota = lockQuota(userId);
        quota.releasePendingCleanup(bytes, monotonicNow(quota));
    }

    /**
     * Reserves incoming bytes for restoring a historical version as a brand-new version copy.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public ReservationRef reserveForVersionRestore(UUID userId, UUID sourceVersionId, long bytes) {
        Objects.requireNonNull(userId, "userId must not be null");
        Objects.requireNonNull(sourceVersionId, "sourceVersionId must not be null");
        if (bytes <= 0L) {
            throw new IllegalArgumentException("bytes must be positive");
        }
        StorageQuotaEntity quota = lockQuota(userId);
        Instant now = monotonicNow(quota);
        if (!quota.canReserve(bytes)) {
            throw new ApiException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "quota-exceeded",
                    "Storage Quota Exceeded",
                    "Available storage quota is insufficient to restore this version.",
                    "QUOTA_EXCEEDED");
        }
        quota.reserve(bytes, now);
        QuotaReservationEntity reservation =
                QuotaReservationEntity.holdForRestore(userId, sourceVersionId, bytes, now);
        reservationRepository.saveAndFlush(reservation);
        return new ReservationRef(reservation.getReservationId(), bytes);
    }

    /**
     * Converts a HELD upload reservation while demoting the previous ACTIVE version to historical.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void convertUploadReservationAndReplaceActive(UUID userId, UUID uploadId, long previousActiveBytes) {
        Objects.requireNonNull(userId, "userId must not be null");
        Objects.requireNonNull(uploadId, "uploadId must not be null");
        StorageQuotaEntity quota = lockQuota(userId);
        Instant now = monotonicNow(quota);
        QuotaReservationEntity reservation = reservationRepository.findByUploadIdAndUserId(uploadId, userId)
                .orElseThrow(() -> new IllegalStateException("Upload quota reservation not found"));
        int updated = reservationRepository.markConvertedIfHeld(reservation.getReservationId(), userId, now);
        if (updated != 1) {
            throw new IllegalStateException("Upload quota reservation is no longer HELD");
        }
        quota.replaceActiveVersion(previousActiveBytes, reservation.getReservedBytes(), now);
    }

    /**
     * Converts a HELD restore reservation (recording destinationVersionId) while demoting the
     * previous ACTIVE version to historical.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void convertRestoreReservationAndReplaceActive(UUID userId,
                                                          UUID reservationId,
                                                          UUID destinationVersionId,
                                                          long previousActiveBytes) {
        Objects.requireNonNull(userId, "userId must not be null");
        Objects.requireNonNull(reservationId, "reservationId must not be null");
        Objects.requireNonNull(destinationVersionId, "destinationVersionId must not be null");
        StorageQuotaEntity quota = lockQuota(userId);
        Instant now = monotonicNow(quota);
        int updated = reservationRepository.markRestoreConvertedIfHeld(reservationId, userId, destinationVersionId, now);
        if (updated != 1) {
            throw new IllegalStateException("Restore quota reservation is no longer HELD");
        }
        QuotaReservationEntity reservation = reservationRepository.findById(reservationId)
                .orElseThrow(() -> new IllegalStateException("Restore quota reservation not found"));
        quota.replaceActiveVersion(previousActiveBytes, reservation.getReservedBytes(), now);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public boolean releaseRestoreReservationIfHeld(UUID userId, UUID reservationId) {
        Objects.requireNonNull(userId, "userId must not be null");
        Objects.requireNonNull(reservationId, "reservationId must not be null");
        StorageQuotaEntity quota = lockQuota(userId);
        Instant now = monotonicNow(quota);
        var opt = reservationRepository.findById(reservationId);
        if (opt.isEmpty() || opt.get().getReservationState() != QuotaReservationState.HELD) {
            return false;
        }
        int updated = reservationRepository.markReleasedIfHeld(reservationId, userId, now);
        if (updated != 1) {
            return false;
        }
        quota.releaseReservation(opt.get().getReservedBytes(), now);
        return true;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void holdRestoreReservationAsPendingCleanup(UUID userId, UUID reservationId, UUID destinationVersionId) {
        Objects.requireNonNull(userId, "userId must not be null");
        Objects.requireNonNull(reservationId, "reservationId must not be null");
        Objects.requireNonNull(destinationVersionId, "destinationVersionId must not be null");
        StorageQuotaEntity quota = lockQuota(userId);
        Instant now = monotonicNow(quota);
        int updated = reservationRepository.markRestoreConvertedIfHeld(reservationId, userId, destinationVersionId, now);
        if (updated != 1) {
            return;
        }
        QuotaReservationEntity reservation = reservationRepository.findById(reservationId)
                .orElseThrow(() -> new IllegalStateException("Restore quota reservation not found"));
        quota.convertReservationToActive(reservation.getReservedBytes(), now);
        quota.moveFileToPendingCleanup(reservation.getReservedBytes(), 0L, now);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void moveHistoricalToPendingCleanup(UUID userId, long bytes) {
        Objects.requireNonNull(userId, "userId must not be null");
        if (bytes <= 0L) {
            return;
        }
        StorageQuotaEntity quota = lockQuota(userId);
        quota.moveHistoricalToPendingCleanup(bytes, monotonicNow(quota));
    }

    private StorageQuotaEntity lockQuota(UUID userId) {
        return quotaRepository.findByIdForUpdate(userId)
                .orElseThrow(() -> new IllegalStateException(
                        "Mandatory storage quota record is missing for authenticated user"));
    }

    private Instant monotonicNow(StorageQuotaEntity quota) {
        Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        return now.isBefore(quota.getUpdatedAt()) ? quota.getUpdatedAt() : now;
    }
}
