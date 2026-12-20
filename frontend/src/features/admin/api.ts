import { apiClient } from "@/api/client";
import type {
  AdminOverview,
  AdminRangePreset,
  AdminStorageAnalytics,
  AdminTransferAnalytics,
  AdminUserPage,
  SystemHealth,
} from "./types";

export const ADMIN_QUERY_KEY = ["admin"] as const;

export interface RangeQuery {
  range?: AdminRangePreset;
  from?: string;
  to?: string;
}

function toRangeParams(q: RangeQuery): Record<string, string> {
  if (q.from && q.to) {
    return { from: q.from, to: q.to };
  }
  return { range: q.range ?? "7d" };
}

export async function fetchAdminOverview(q: RangeQuery): Promise<AdminOverview> {
  const res = await apiClient.get<AdminOverview>("/api/v1/admin/overview", {
    params: toRangeParams(q),
  });
  return res.data;
}

export async function fetchAdminUsers(params: {
  q?: string;
  page: number;
  size: number;
}): Promise<AdminUserPage> {
  const query: Record<string, string | number> = {
    page: params.page,
    size: params.size,
  };
  if (params.q && params.q.trim().length > 0) {
    query.q = params.q.trim();
  }
  const res = await apiClient.get<AdminUserPage>("/api/v1/admin/users", { params: query });
  return res.data;
}

export async function fetchAdminStorage(): Promise<AdminStorageAnalytics> {
  const res = await apiClient.get<AdminStorageAnalytics>("/api/v1/admin/storage");
  return res.data;
}

export async function fetchAdminTransfers(
  q: RangeQuery & { limit?: number }
): Promise<AdminTransferAnalytics> {
  const params: Record<string, string | number> = {
    ...toRangeParams(q),
    limit: q.limit ?? 30,
  };
  const res = await apiClient.get<AdminTransferAnalytics>("/api/v1/admin/transfers", { params });
  return res.data;
}

export async function fetchAdminHealth(): Promise<SystemHealth> {
  const res = await apiClient.get<SystemHealth>("/api/v1/admin/health");
  return res.data;
}
