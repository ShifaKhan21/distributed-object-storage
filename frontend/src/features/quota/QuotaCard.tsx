import { useQuery } from "@tanstack/react-query";
import { AlertTriangle, HardDrive } from "lucide-react";
import { Progress } from "@/components/ui/progress";
import { Skeleton } from "@/components/ui/skeleton";
import { formatBytes } from "@/lib/format";
import { fetchQuota, QUOTA_QUERY_KEY } from "./api";

export function QuotaCard() {
  const { data, isLoading, isError, refetch } = useQuery({
    queryKey: QUOTA_QUERY_KEY,
    queryFn: fetchQuota,
    staleTime: 15_000,
  });

  if (isLoading) {
    return (
      <div className="rounded-xl border border-border bg-background/60 p-3.5 space-y-2.5">
        <div className="flex items-center gap-2">
          <Skeleton className="h-4 w-4 rounded" />
          <Skeleton className="h-3.5 w-20" />
        </div>
        <Skeleton className="h-2 w-full rounded-full" />
        <Skeleton className="h-3 w-32" />
      </div>
    );
  }

  if (isError || !data) {
    return (
      <div className="rounded-xl border border-border bg-background/60 p-3.5 text-xs">
        <p className="font-medium text-foreground">Storage unavailable</p>
        <button
          type="button"
          onClick={() => void refetch()}
          className="mt-1 text-primary hover:underline cursor-pointer"
        >
          Retry
        </button>
      </div>
    );
  }

  const totalUsed = data.committedBytes + data.reservedBytes;
  const percent = data.limitBytes > 0 ? Math.min(100, (totalUsed / data.limitBytes) * 100) : 0;
  const isCritical = percent >= 95 || data.availableBytes === 0;
  const isWarning = !isCritical && percent >= 80;

  return (
    <div className="rounded-xl border border-border bg-background/60 p-3.5 space-y-2.5">
      <div className="flex items-center justify-between gap-2">
        <span className="inline-flex items-center gap-1.5 text-xs font-medium text-foreground">
          <HardDrive className="h-3.5 w-3.5 text-muted-foreground" />
          Storage
        </span>
        <span className="text-[11px] font-medium tabular-nums text-muted-foreground">
          {percent < 1 && totalUsed > 0 ? "<1%" : `${Math.round(percent)}%`}
        </span>
      </div>

      <Progress
        value={percent}
        label="Storage usage"
        indicatorClassName={
          isCritical ? "bg-destructive" : isWarning ? "bg-amber-500" : "bg-primary"
        }
      />

      <div className="space-y-0.5 text-[11px] text-muted-foreground tabular-nums">
        <p>
          <span className="font-medium text-foreground">{formatBytes(totalUsed)}</span>
          {" of "}
          {formatBytes(data.limitBytes)} used
        </p>
        <p>{formatBytes(data.availableBytes)} available</p>
        {data.reservedBytes > 0 && (
          <p className="text-primary">{formatBytes(data.reservedBytes)} reserved for uploads</p>
        )}
      </div>

      {(isWarning || isCritical) && (
        <div
          className={
            isCritical
              ? "flex items-start gap-1.5 rounded-md bg-destructive/10 px-2 py-1.5 text-[11px] text-destructive"
              : "flex items-start gap-1.5 rounded-md bg-amber-500/10 px-2 py-1.5 text-[11px] text-amber-700 dark:text-amber-400"
          }
        >
          <AlertTriangle className="mt-0.5 h-3 w-3 shrink-0" />
          <span>
            {isCritical
              ? "Storage limit nearly full. Uploads may be rejected."
              : "Approaching your storage limit."}
          </span>
        </div>
      )}
    </div>
  );
}
