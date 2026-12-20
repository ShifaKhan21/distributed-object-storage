export interface DateWindow {
  preset: string;
  fromDate: string;
  toDate: string;
  fromInstant: string;
  toInstantExclusive: string;
  timezone: string;
}

export interface UserSummary {
  totalUsers: number;
  activeUsers: number;
  disabledUsers: number;
  purgingOrPurgedUsers: number;
  adminUsers: number;
  newRegistrationsInPeriod: number;
  activeUsersInPeriod: number;
}

export interface StorageSummary {
  totalActiveFiles: number;
  totalSoftDeletedFiles: number;
  totalRetainedVersions: number;
  activeBytes: number;
  historicalBytes: number;
  recycleBinBytes: number;
  pendingCleanupBytes: number;
  reservedBytes: number;
  totalLogicalUsedBytes: number;
  totalAllocatedQuotaBytes: number;
  physicalDiskCapacityAvailable: boolean;
}

export interface FileCategoryBreakdown {
  category: string;
  contentType: string;
  versionCount: number;
  totalBytes: number;
}

export interface TransferSummary {
  uploadAttempts: number;
  uploadsSucceeded: number;
  uploadsFailed: number;
  downloadRequests: number;
  downloadsCompleted: number;
  downloadsFailed: number;
  filesSoftDeleted: number;
  incomingBytes: number;
  outgoingBytes: number;
  averageUploadDurationMs: number | null;
  averageDownloadDurationMs: number | null;
  successRatePercent: number | null;
  collectionStartedAt: string | null;
}

export interface DailyCountPoint {
  date: string;
  count: number;
}

export interface DailyTransferPoint {
  date: string;
  uploadsSucceeded: number;
  uploadsFailed: number;
  downloadsCompleted: number;
  downloadsFailed: number;
  incomingBytes: number;
  outgoingBytes: number;
}

export interface RecentAdminActivityItem {
  eventId: string;
  userId: string;
  userEmail: string;
  displayName: string | null;
  eventType: string;
  bytesTransferred: number | null;
  durationMs: number | null;
  errorCode: string | null;
  occurredAt: string;
}

export interface ComponentHealth {
  status: "UP" | "DOWN" | "DEGRADED" | "DISABLED" | string;
  summary: string;
  latencyMs: number | null;
}

export interface BackgroundJobSummary {
  pendingJobs: number;
  claimedJobs: number;
  retryingJobs: number;
  failedJobs: number;
  succeededJobs: number;
}

export interface JvmMetrics {
  heapUsedBytes: number;
  heapCommittedBytes: number;
  heapMaxBytes: number;
  availableProcessors: number;
  uptimeSeconds: number;
}

export interface SystemHealth {
  overallStatus: string;
  application: ComponentHealth;
  database: ComponentHealth;
  objectStorage: ComponentHealth;
  jobs: BackgroundJobSummary;
  jvm: JvmMetrics;
  checkedAt: string;
}

export interface AdminOverview {
  window: DateWindow;
  users: UserSummary;
  storage: StorageSummary;
  transfers: TransferSummary;
  storageByCategory: FileCategoryBreakdown[];
  dailyTransfers: DailyTransferPoint[];
  dailyRegistrations: DailyCountPoint[];
  recentActivity: RecentAdminActivityItem[];
  health: SystemHealth;
}

export interface AdminUserRow {
  userId: string;
  email: string;
  accountStatus: string;
  role: string;
  createdAt: string;
  activeFileCount: number;
  usedBytes: number;
  reservedBytes: number;
  maxQuotaBytes: number;
}

export interface AdminUserPage {
  items: AdminUserRow[];
  page: number;
  size: number;
  totalItems: number;
  totalPages: number;
}

export interface AdminStorageAnalytics {
  summary: StorageSummary;
  byCategory: FileCategoryBreakdown[];
}

export interface AdminTransferAnalytics {
  window: DateWindow;
  summary: TransferSummary;
  dailyTransfers: DailyTransferPoint[];
  recentTransfers: RecentAdminActivityItem[];
}

export type AdminRangePreset = "today" | "7d" | "30d";
