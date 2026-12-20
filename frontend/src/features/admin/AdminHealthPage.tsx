import { useQuery } from "@tanstack/react-query";
import { Cpu, Database, HardDrive, RefreshCw, Server } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Progress } from "@/components/ui/progress";
import { Skeleton } from "@/components/ui/skeleton";
import { toApiClientError } from "@/lib/errors";
import { formatBytes, formatDateTime } from "@/lib/format";
import { ADMIN_QUERY_KEY, fetchAdminHealth } from "./api";
import { MetricCard, StatusBadge } from "./AdminPrimitives";

function formatUptime(seconds: number): string {
  const days = Math.floor(seconds / 86_400);
  const hours = Math.floor((seconds % 86_400) / 3_600);
  const mins = Math.floor((seconds % 3_600) / 60);
  if (days > 0) return `${days}d ${hours}h ${mins}m`;
  if (hours > 0) return `${hours}h ${mins}m`;
  return `${mins}m ${seconds % 60}s`;
}

export default function AdminHealthPage() {
  const { data, isLoading, isFetching, isError, error, refetch } = useQuery({
    queryKey: [...ADMIN_QUERY_KEY, "health"],
    queryFn: fetchAdminHealth,
    refetchInterval: 30_000,
  });

  if (isLoading) {
    return <Skeleton className="h-72 rounded-xl" />;
  }

  if (isError || !data) {
    return (
      <div className="rounded-xl border border-destructive/30 bg-destructive/10 p-6 text-center">
        <p className="text-sm font-medium text-destructive">{toApiClientError(error).message}</p>
        <Button variant="outline" size="sm" className="mt-4" onClick={() => void refetch()}>
          Retry
        </Button>
      </div>
    );
  }

  const heapPercent =
    data.jvm.heapMaxBytes > 0
      ? Math.min(100, (data.jvm.heapUsedBytes / data.jvm.heapMaxBytes) * 100)
      : 0;

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="flex items-center gap-2">
          <span className="text-sm font-medium text-foreground">Overall status:</span>
          <StatusBadge status={data.overallStatus} />
          <span className="text-xs text-muted-foreground">
            Last checked {formatDateTime(data.checkedAt)}
          </span>
        </div>
        <Button variant="outline" size="sm" onClick={() => void refetch()} disabled={isFetching}>
          <RefreshCw className={`h-3.5 w-3.5 ${isFetching ? "animate-spin" : ""}`} />
          Refresh
        </Button>
      </div>

      <div className="grid grid-cols-1 gap-4 md:grid-cols-3">
        <div className="rounded-xl border border-border bg-card p-5 shadow-xs space-y-2">
          <div className="flex items-center justify-between">
            <span className="inline-flex items-center gap-2 text-sm font-semibold text-foreground">
              <Server className="h-4 w-4 text-primary" />
              Backend API
            </span>
            <StatusBadge status={data.application.status} />
          </div>
          <p className="text-xs text-muted-foreground">{data.application.summary}</p>
          <p className="text-xs text-muted-foreground tabular-nums">
            Uptime: <span className="font-medium text-foreground">{formatUptime(data.jvm.uptimeSeconds)}</span>
          </p>
        </div>

        <div className="rounded-xl border border-border bg-card p-5 shadow-xs space-y-2">
          <div className="flex items-center justify-between">
            <span className="inline-flex items-center gap-2 text-sm font-semibold text-foreground">
              <Database className="h-4 w-4 text-primary" />
              PostgreSQL
            </span>
            <StatusBadge status={data.database.status} />
          </div>
          <p className="text-xs text-muted-foreground">{data.database.summary}</p>
          <p className="text-xs text-muted-foreground tabular-nums">
            Latency: <span className="font-medium text-foreground">{data.database.latencyMs !== null ? `${data.database.latencyMs} ms` : "Unavailable"}</span>
          </p>
        </div>

        <div className="rounded-xl border border-border bg-card p-5 shadow-xs space-y-2">
          <div className="flex items-center justify-between">
            <span className="inline-flex items-center gap-2 text-sm font-semibold text-foreground">
              <HardDrive className="h-4 w-4 text-primary" />
              SeaweedFS (S3)
            </span>
            <StatusBadge status={data.objectStorage.status} />
          </div>
          <p className="text-xs text-muted-foreground">{data.objectStorage.summary}</p>
          <p className="text-xs text-muted-foreground tabular-nums">
            Probe latency: <span className="font-medium text-foreground">{data.objectStorage.latencyMs !== null ? `${data.objectStorage.latencyMs} ms` : "Unavailable"}</span>
          </p>
        </div>
      </div>

      <div className="grid grid-cols-1 gap-4 lg:grid-cols-2">
        <section className="rounded-xl border border-border bg-card p-5 shadow-xs space-y-3">
          <div className="flex items-center justify-between">
            <h2 className="inline-flex items-center gap-2 text-sm font-semibold text-foreground">
              <Cpu className="h-4 w-4 text-muted-foreground" />
              JVM heap memory
            </h2>
            <span className="text-xs font-mono tabular-nums text-muted-foreground">
              {data.jvm.availableProcessors} vCPU
            </span>
          </div>
          <Progress value={heapPercent} label="JVM heap usage" />
          <div className="flex justify-between text-xs text-muted-foreground tabular-nums">
            <span>Used: <strong className="text-foreground">{formatBytes(data.jvm.heapUsedBytes)}</strong></span>
            <span>Committed: {formatBytes(data.jvm.heapCommittedBytes)}</span>
            <span>Max: {data.jvm.heapMaxBytes > 0 ? formatBytes(data.jvm.heapMaxBytes) : "Unbounded"}</span>
          </div>
        </section>

        <section className="grid grid-cols-2 sm:grid-cols-4 gap-3">
          <MetricCard label="Pending jobs" value={String(data.jobs.pendingJobs)} />
          <MetricCard label="Claimed jobs" value={String(data.jobs.claimedJobs)} />
          <MetricCard label="Retrying jobs" value={String(data.jobs.retryingJobs)} />
          <MetricCard label="Failed jobs" value={String(data.jobs.failedJobs)} />
        </section>
      </div>
    </div>
  );
}
