package com.objectstorage.admin;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Strictly read-only, non-sensitive DTOs for {@code /api/v1/admin/**}.
 * Never exposes password hashes, session IDs, tokens, credentials, or internal object keys.
 */
public final class AdminAnalyticsDtos {

    private AdminAnalyticsDtos() {
    }

    public record DateWindow(String preset, LocalDate fromDate, LocalDate toDate, Instant fromInstant, Instant toInstantExclusive, String timezone) {
    }

    public record UserSummaryDto(
            long totalUsers,
            long activeUsers,
            long disabledUsers,
            long purgingOrPurgedUsers,
            long adminUsers,
            long newRegistrationsInPeriod,
            long activeUsersInPeriod
    ) {
    }

    public record StorageSummaryDto(
            long totalActiveFiles,
            long totalSoftDeletedFiles,
            long totalRetainedVersions,
            long activeBytes,
            long historicalBytes,
            long recycleBinBytes,
            long pendingCleanupBytes,
            long reservedBytes,
            long totalLogicalUsedBytes,
            long totalAllocatedQuotaBytes,
            boolean physicalDiskCapacityAvailable
    ) {
    }

    public record FileCategoryBreakdownDto(
            String category,
            String contentType,
            long versionCount,
            long totalBytes
    ) {
    }

    public record TransferSummaryDto(
            long uploadAttempts,
            long uploadsSucceeded,
            long uploadsFailed,
            long downloadRequests,
            long downloadsCompleted,
            long downloadsFailed,
            long filesSoftDeleted,
            long incomingBytes,
            long outgoingBytes,
            Double averageUploadDurationMs,
            Double averageDownloadDurationMs,
            Double successRatePercent,
            Instant collectionStartedAt
    ) {
    }

    public record DailyCountPointDto(
            LocalDate date,
            long count
    ) {
    }

    public record DailyTransferPointDto(
            LocalDate date,
            long uploadsSucceeded,
            long uploadsFailed,
            long downloadsCompleted,
            long downloadsFailed,
            long incomingBytes,
            long outgoingBytes
    ) {
    }

    public record RecentActivityItemDto(
            UUID eventId,
            UUID userId,
            String userEmail,
            String displayName,
            String eventType,
            Long bytesTransferred,
            Long durationMs,
            String errorCode,
            Instant occurredAt
    ) {
    }

    public record ComponentHealthDto(
            String status,
            String summary,
            Long latencyMs
    ) {
    }

    public record BackgroundJobSummaryDto(
            long pendingJobs,
            long claimedJobs,
            long retryingJobs,
            long failedJobs,
            long succeededJobs
    ) {
    }

    public record JvmMetricsDto(
            long heapUsedBytes,
            long heapCommittedBytes,
            long heapMaxBytes,
            int availableProcessors,
            long uptimeSeconds
    ) {
    }

    public record SystemHealthDto(
            String overallStatus,
            ComponentHealthDto application,
            ComponentHealthDto database,
            ComponentHealthDto objectStorage,
            BackgroundJobSummaryDto jobs,
            JvmMetricsDto jvm,
            Instant checkedAt
    ) {
    }

    public record AdminOverviewDto(
            DateWindow window,
            UserSummaryDto users,
            StorageSummaryDto storage,
            TransferSummaryDto transfers,
            List<FileCategoryBreakdownDto> storageByCategory,
            List<DailyTransferPointDto> dailyTransfers,
            List<DailyCountPointDto> dailyRegistrations,
            List<RecentActivityItemDto> recentActivity,
            SystemHealthDto health
    ) {
    }

    public record AdminUserRowDto(
            UUID userId,
            String email,
            String accountStatus,
            String role,
            Instant createdAt,
            long activeFileCount,
            long usedBytes,
            long reservedBytes,
            long maxQuotaBytes
    ) {
    }

    public record AdminUserPageDto(
            List<AdminUserRowDto> items,
            int page,
            int size,
            long totalItems,
            int totalPages
    ) {
    }

    public record AdminStorageAnalyticsDto(
            StorageSummaryDto summary,
            List<FileCategoryBreakdownDto> byCategory
    ) {
    }

    public record AdminTransferAnalyticsDto(
            DateWindow window,
            TransferSummaryDto summary,
            List<DailyTransferPointDto> dailyTransfers,
            List<RecentActivityItemDto> recentTransfers
    ) {
    }
}
