package com.objectstorage.quota;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.Objects;
import java.util.UUID;

/**
 * Minimal quota application service for initializing mandatory per-user default storage quotas.
 *
 * Reservation and upload quota orchestration are deferred to subsequent stages.
 * {@link #initializeDefaultQuota} requires an active outer transaction ({@code MANDATORY}) so
 * quota creation always commits or rolls back atomically with user creation.
 */
@Service
public class QuotaService {

    private final StorageQuotaRepository quotaRepository;
    private final Clock clock;

    QuotaService(StorageQuotaRepository quotaRepository, Clock clock) {
        this.quotaRepository = Objects.requireNonNull(quotaRepository, "quotaRepository must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
    }

    /**
     * Queues a default 2 GiB quota record (zero usage across all five buckets) for the given user.
     * Avoids both SELECT-before-INSERT (via {@code Persistable}) and an unnecessary early flush.
     *
     * @return the exact initialized {@code max_quota_bytes} limit (single source of truth in {@code quota})
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public long initializeDefaultQuota(UUID userId) {
        Objects.requireNonNull(userId, "userId must not be null");
        StorageQuotaEntity quota = StorageQuotaEntity.initializeDefault(userId, clock.instant());
        StorageQuotaEntity saved = quotaRepository.save(quota);
        return saved.getMaxQuotaBytes();
    }
}
