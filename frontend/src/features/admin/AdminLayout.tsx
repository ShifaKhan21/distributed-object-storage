import { NavLink, Outlet } from "react-router-dom";
import {
  Activity,
  BarChart3,
  HardDrive,
  HeartPulse,
  Users,
} from "lucide-react";
import { cn } from "@/lib/utils";

const ADMIN_TABS = [
  { to: "/admin", label: "Overview", icon: BarChart3, end: true },
  { to: "/admin/users", label: "Users", icon: Users, end: false },
  { to: "/admin/storage", label: "Storage", icon: HardDrive, end: false },
  { to: "/admin/transfers", label: "Transfers", icon: Activity, end: false },
  { to: "/admin/health", label: "System Health", icon: HeartPulse, end: false },
];

export function AdminLayout() {
  return (
    <div className="space-y-6">
      <div className="space-y-3 border-b border-border pb-4">
        <div>
          <h1 className="text-[28px] font-semibold tracking-[-0.03em] leading-tight text-foreground">Administration</h1>
          <p className="mt-0.5 text-sm text-muted-foreground">
            Read-only platform analytics from live PostgreSQL records and measured runtime checks.
          </p>
        </div>

        <nav className="flex flex-wrap gap-1.5" aria-label="Admin sections">
          {ADMIN_TABS.map((tab) => {
            const Icon = tab.icon;
            return (
              <NavLink
                key={tab.to}
                to={tab.to}
                end={tab.end}
                className={({ isActive }) =>
                  cn(
                    "inline-flex items-center gap-2 rounded-lg px-3 py-1.5 text-xs font-medium transition-colors",
                    isActive
                      ? "bg-primary text-primary-foreground shadow-xs"
                      : "bg-secondary/70 text-muted-foreground hover:bg-secondary hover:text-foreground"
                  )
                }
              >
                <Icon className="h-3.5 w-3.5" />
                {tab.label}
              </NavLink>
            );
          })}
        </nav>
      </div>

      <Outlet />
    </div>
  );
}
