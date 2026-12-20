import { useEffect } from "react";
import { useLocation } from "react-router-dom";
import { useUploads } from "@/features/uploads/UploadContext";

const DEFAULT_TITLE = "Vaultora · Private Cloud";

const ROUTE_TITLES: Record<string, string> = {
  "/login": "Sign In · Vaultora",
  "/register": "Create Account · Vaultora",
  "/pending-approval": "Pending Approval · Vaultora",
  "/": "My Files · Vaultora",
  "/activity": "Activity · Vaultora",
  "/shares": "Shared Links · Vaultora",
  "/trash": "Recycle Bin · Vaultora",
  "/admin": "Overview · Vaultora Admin",
  "/admin/users": "Users · Vaultora Admin",
  "/admin/storage": "Storage · Vaultora Admin",
  "/admin/transfers": "Transfers · Vaultora Admin",
  "/admin/audit": "Audit History · Vaultora Admin",
  "/admin/health": "System Health · Vaultora Admin",
};

const TRANSFERRING_STATUSES = new Set([
  "queued",
  "hashing",
  "uploading",
  "reconnecting",
  "confirming",
]);

function resolveRouteTitle(pathname: string): string {
  const normalized = pathname.length > 1 ? pathname.replace(/\/+$/, "") : pathname;
  if (Object.prototype.hasOwnProperty.call(ROUTE_TITLES, normalized)) {
    return ROUTE_TITLES[normalized];
  }
  return "Page Not Found · Vaultora";
}

/**
 * Centralized, route-aware browser tab title manager.
 * Displays genuine aggregate byte-weighted upload progress or verification status
 * without exposing filenames, emails, tokens, or other private details.
 */
export function DocumentTitleManager() {
  const { pathname } = useLocation();
  const { items } = useUploads();

  useEffect(() => {
    const activeTransfer = items.filter((it) => TRANSFERRING_STATUSES.has(it.status));
    const verifying = items.some((it) => it.status === "verifying");

    let nextTitle = resolveRouteTitle(pathname) || DEFAULT_TITLE;

    if (activeTransfer.length > 0) {
      const totalBytes = activeTransfer.reduce((acc, it) => acc + Math.max(0, it.file.size), 0);
      const uploadedBytes = activeTransfer.reduce(
        (acc, it) => acc + Math.min(Math.max(0, it.uploadedBytes), Math.max(0, it.file.size)),
        0
      );
      const percent =
        totalBytes > 0 ? Math.min(100, Math.max(0, Math.round((uploadedBytes / totalBytes) * 100))) : 0;
      nextTitle = `↑ ${percent}% · Vaultora`;
    } else if (verifying) {
      nextTitle = "Verifying · Vaultora";
    }

    if (document.title !== nextTitle) {
      document.title = nextTitle;
    }
  }, [pathname, items]);

  return null;
}
