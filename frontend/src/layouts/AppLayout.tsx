import { useEffect, useState } from "react";
import { NavLink, Outlet, useLocation, useNavigate } from "react-router-dom";
import {
  Activity,
  FolderOpen,
  Link2,
  LogOut,
  Menu,
  PanelLeftClose,
  PanelLeftOpen,
  Search,
  ShieldCheck,
  Trash2,
  Upload,
  UploadCloud,
} from "lucide-react";
import { toast } from "sonner";
import { ThemeToggle } from "@/components/ThemeToggle";
import { VaultoraLogo } from "@/components/VaultoraLogo";
import { Button } from "@/components/ui/button";
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
} from "@/components/ui/dropdown-menu";
import { Sheet, SheetContent, SheetTitle } from "@/components/ui/sheet";
import { useAuth } from "@/features/auth/AuthContext";
import { QuotaCard } from "@/features/quota/QuotaCard";
import { useUploads } from "@/features/uploads/UploadContext";
import { UploadDialog } from "@/features/uploads/UploadDialog";
import { UploadQueuePanel } from "@/features/uploads/UploadQueuePanel";
import { cn } from "@/lib/utils";

const SIDEBAR_KEY = "vaultora-sidebar-collapsed";

function getPageTitle(pathname: string): string {
  if (pathname === "/") return "My Files";
  if (pathname.startsWith("/shares")) return "Sharing Links";
  if (pathname.startsWith("/activity")) return "My Activity";
  if (pathname.startsWith("/trash")) return "Recycle Bin";
  if (pathname.startsWith("/admin/users")) return "Administration / Users";
  if (pathname.startsWith("/admin/storage")) return "Administration / Storage";
  if (pathname.startsWith("/admin/transfers")) return "Administration / Transfers";
  if (pathname.startsWith("/admin/health")) return "Administration / System Health";
  if (pathname.startsWith("/admin")) return "Administration / Overview";
  return "Vaultora";
}

function SidebarContent({
  collapsed,
  onToggleCollapse,
  onNavigate,
}: {
  collapsed?: boolean;
  onToggleCollapse?: () => void;
  onNavigate?: () => void;
}) {
  const { user, logout } = useAuth();
  const { hasActiveUploads, items, setDrawerOpen } = useUploads();
  const [loggingOut, setLoggingOut] = useState(false);

  const initials = user?.email ? user.email.slice(0, 2).toUpperCase() : "VT";

  const handleLogout = async () => {
    setLoggingOut(true);
    try {
      await logout();
      toast.success("Signed out");
    } finally {
      setLoggingOut(false);
    }
  };

  const navClass = ({ isActive }: { isActive: boolean }) =>
    cn(
      "group relative flex items-center gap-2.5 rounded-lg px-2.5 py-2 text-[13px] font-medium transition-colors duration-150",
      collapsed && "justify-center px-0",
      isActive
        ? "bg-accent text-accent-foreground"
        : "text-muted-foreground hover:bg-secondary hover:text-foreground"
    );

  return (
    <div className="flex h-full flex-col bg-sidebar text-sidebar-foreground">
      {/* Brand header */}
      <div
        className={cn(
          "flex h-14 items-center border-b border-sidebar-border",
          collapsed ? "justify-center px-2" : "justify-between px-4"
        )}
      >
        <VaultoraLogo showWordmark={!collapsed} size="sm" />
        {onToggleCollapse && !collapsed && (
          <Button
            type="button"
            variant="ghost"
            size="icon-sm"
            onClick={onToggleCollapse}
            aria-label="Collapse sidebar"
            title="Collapse sidebar"
            className="h-7 w-7 text-muted-foreground hover:text-foreground"
          >
            <PanelLeftClose className="h-4 w-4" strokeWidth={1.75} />
          </Button>
        )}
      </div>

      {/* Navigation groups */}
      <nav className="flex-1 overflow-y-auto px-2.5 py-3 space-y-5" aria-label="Primary">
        <div className="space-y-1">
          {!collapsed && (
            <p className="px-2.5 pb-1 text-[11px] font-medium uppercase tracking-wider text-muted-foreground/80">
              Workspace
            </p>
          )}
          <NavLink to="/" end onClick={onNavigate} className={navClass} title="My Files">
            <FolderOpen className="h-4 w-4 shrink-0" strokeWidth={1.75} />
            {!collapsed && <span>My Files</span>}
          </NavLink>
          <NavLink to="/shares" onClick={onNavigate} className={navClass} title="Sharing Links">
            <Link2 className="h-4 w-4 shrink-0" strokeWidth={1.75} />
            {!collapsed && <span>Sharing Links</span>}
          </NavLink>
          <NavLink to="/activity" onClick={onNavigate} className={navClass} title="My Activity">
            <Activity className="h-4 w-4 shrink-0" strokeWidth={1.75} />
            {!collapsed && <span>My Activity</span>}
          </NavLink>
          <NavLink to="/trash" onClick={onNavigate} className={navClass} title="Recycle Bin">
            <Trash2 className="h-4 w-4 shrink-0" strokeWidth={1.75} />
            {!collapsed && <span>Recycle Bin</span>}
          </NavLink>
        </div>

        {(user?.role === "ADMIN" || items.length > 0) && (
          <div className="space-y-1">
            {!collapsed && (
              <p className="px-2.5 pb-1 text-[11px] font-medium uppercase tracking-wider text-muted-foreground/80">
                System
              </p>
            )}
            {user?.role === "ADMIN" && (
              <NavLink to="/admin" onClick={onNavigate} className={navClass} title="Administration">
                <ShieldCheck className="h-4 w-4 shrink-0" strokeWidth={1.75} />
                {!collapsed && <span>Administration</span>}
              </NavLink>
            )}
            {items.length > 0 && (
              <button
                type="button"
                onClick={() => {
                  setDrawerOpen(true);
                  onNavigate?.();
                }}
                title="Upload queue"
                className={cn(
                  "flex w-full items-center gap-2.5 rounded-lg px-2.5 py-2 text-[13px] font-medium text-muted-foreground transition-colors hover:bg-secondary hover:text-foreground cursor-pointer",
                  collapsed && "justify-center px-0"
                )}
              >
                <UploadCloud
                  className={cn("h-4 w-4 shrink-0", hasActiveUploads && "text-primary")}
                  strokeWidth={1.75}
                />
                {!collapsed && (
                  <>
                    <span className="flex-1 text-left">Uploads</span>
                    <span className="rounded bg-secondary px-1.5 py-0.5 text-[11px] font-mono tabular-nums text-foreground">
                      {items.length}
                    </span>
                  </>
                )}
              </button>
            )}
          </div>
        )}
      </nav>

      {/* Bottom quota + controls */}
      <div className="space-y-2.5 px-2.5 pb-3 pt-2 border-t border-sidebar-border">
        {!collapsed && <QuotaCard />}

        {onToggleCollapse && collapsed && (
          <Button
            type="button"
            variant="ghost"
            size="icon-sm"
            onClick={onToggleCollapse}
            aria-label="Expand sidebar"
            title="Expand sidebar"
            className="mx-auto flex text-muted-foreground hover:text-foreground"
          >
            <PanelLeftOpen className="h-4 w-4" strokeWidth={1.75} />
          </Button>
        )}

        <div className={cn("flex items-center", collapsed ? "justify-center" : "justify-between px-1")}>
          {!collapsed && (
            <div className="min-w-0 pr-2">
              <p className="truncate text-xs font-medium text-foreground">{user?.email}</p>
              <p className="text-[11px] text-muted-foreground">
                {user?.role === "ADMIN" ? "Administrator" : "Member"} · {user?.accountStatus ?? "UNKNOWN"}
              </p>
            </div>
          )}
          <div className="flex items-center gap-0.5 shrink-0">
            {!collapsed && <ThemeToggle />}
            <DropdownMenu>
              <DropdownMenuTrigger asChild>
                <button
                  type="button"
                  aria-label="Account menu"
                  className="inline-flex h-8 w-8 items-center justify-center rounded-full border border-border bg-secondary text-[11px] font-semibold text-foreground transition-colors hover:border-border-strong focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring cursor-pointer"
                >
                  {initials}
                </button>
              </DropdownMenuTrigger>
              <DropdownMenuContent align="end" side="top">
                <div className="px-2.5 py-1.5 text-xs">
                  <p className="font-medium text-foreground truncate max-w-[200px]">{user?.email}</p>
                  <p className="text-muted-foreground text-[11px]">
                    {user?.role === "ADMIN" ? "ADMIN" : "USER"}
                  </p>
                </div>
                <DropdownMenuSeparator />
                <DropdownMenuItem
                  onClick={() => void handleLogout()}
                  disabled={loggingOut}
                  className="text-destructive focus:bg-destructive/10 focus:text-destructive"
                >
                  <LogOut className="h-4 w-4" />
                  Sign out
                </DropdownMenuItem>
              </DropdownMenuContent>
            </DropdownMenu>
          </div>
        </div>
      </div>
    </div>
  );
}

export function AppLayout() {
  const { user } = useAuth();
  const location = useLocation();
  const navigate = useNavigate();

  const [mobileOpen, setMobileOpen] = useState(false);
  const [uploadOpen, setUploadOpen] = useState(false);
  const [collapsed, setCollapsed] = useState<boolean>(() => {
    try {
      return window.localStorage.getItem(SIDEBAR_KEY) === "1";
    } catch {
      return false;
    }
  });

  const toggleCollapse = () => {
    setCollapsed((prev) => {
      const next = !prev;
      try {
        window.localStorage.setItem(SIDEBAR_KEY, next ? "1" : "0");
      } catch {
        // ignore storage errors
      }
      return next;
    });
  };

  // Global Ctrl+K / Cmd+K focuses file search (navigates to My Files if elsewhere).
  useEffect(() => {
    const onKeyDown = (e: KeyboardEvent) => {
      if ((e.metaKey || e.ctrlKey) && e.key.toLowerCase() === "k") {
        e.preventDefault();
        if (location.pathname !== "/") {
          navigate("/");
          window.setTimeout(() => {
            document.getElementById("vaultora-file-search")?.focus();
          }, 80);
        } else {
          document.getElementById("vaultora-file-search")?.focus();
        }
      }
    };
    window.addEventListener("keydown", onKeyDown);
    return () => window.removeEventListener("keydown", onKeyDown);
  }, [location.pathname, navigate]);

  const initials = user?.email ? user.email.slice(0, 2).toUpperCase() : "VT";
  const pageTitle = getPageTitle(location.pathname);

  return (
    <div className="flex min-h-screen bg-background">
      {/* Desktop collapsible sidebar */}
      <aside
        className={cn(
          "hidden lg:fixed lg:inset-y-0 lg:flex lg:flex-col lg:border-r lg:border-sidebar-border transition-[width] duration-200",
          collapsed ? "lg:w-[68px]" : "lg:w-[240px]"
        )}
      >
        <SidebarContent collapsed={collapsed} onToggleCollapse={toggleCollapse} />
      </aside>

      {/* Mobile navigation drawer */}
      <Sheet open={mobileOpen} onOpenChange={setMobileOpen}>
        <SheetContent side="left" className="p-0 w-[264px]">
          <SheetTitle className="sr-only">Navigation menu</SheetTitle>
          <SidebarContent onNavigate={() => setMobileOpen(false)} />
        </SheetContent>
      </Sheet>

      <div
        className={cn(
          "flex flex-1 flex-col min-w-0 transition-[padding] duration-200",
          collapsed ? "lg:pl-[68px]" : "lg:pl-[240px]"
        )}
      >
        {/* Top navigation bar */}
        <header className="sticky top-0 z-30 flex h-14 items-center justify-between gap-3 border-b border-border bg-background/95 px-4 backdrop-blur lg:px-7">
          <div className="flex items-center gap-2.5 min-w-0">
            <Button
              type="button"
              variant="ghost"
              size="icon-sm"
              className="lg:hidden shrink-0"
              onClick={() => setMobileOpen(true)}
              aria-label="Open navigation menu"
            >
              <Menu className="h-5 w-5" strokeWidth={1.75} />
            </Button>
            <span className="lg:hidden">
              <VaultoraLogo showWordmark={false} size="sm" />
            </span>
            <span className="truncate text-[13px] font-medium text-muted-foreground">
              {pageTitle}
            </span>
          </div>

          <div className="flex items-center gap-2 shrink-0">
            <button
              type="button"
              onClick={() => {
                if (location.pathname !== "/") {
                  navigate("/");
                  window.setTimeout(() => document.getElementById("vaultora-file-search")?.focus(), 80);
                } else {
                  document.getElementById("vaultora-file-search")?.focus();
                }
              }}
              aria-label="Search files"
              className="hidden sm:inline-flex h-8 items-center gap-2 rounded-lg border border-border bg-card px-2.5 text-xs text-muted-foreground transition-colors hover:border-border-strong hover:text-foreground cursor-pointer"
            >
              <Search className="h-3.5 w-3.5" strokeWidth={1.75} />
              <span className="hidden md:inline">Search</span>
              <kbd className="rounded border border-border bg-secondary px-1.5 py-0.5 font-mono text-[10px] text-muted-foreground">
                Ctrl K
              </kbd>
            </button>

            {location.pathname === "/" && (
              <Button size="sm" onClick={() => setUploadOpen(true)} className="h-8 gap-1.5">
                <Upload className="h-3.5 w-3.5" strokeWidth={2} />
                <span className="hidden sm:inline">Upload</span>
              </Button>
            )}

            <div className="lg:hidden">
              <ThemeToggle />
            </div>

            <span
              className="hidden sm:inline-flex lg:hidden h-7 w-7 items-center justify-center rounded-full border border-border bg-secondary text-[10px] font-semibold text-foreground"
              title={user?.email}
            >
              {initials}
            </span>
          </div>
        </header>

        <main className="flex-1 w-full px-4 py-5 sm:px-6 lg:px-7">
          <Outlet context={{ openUploadDialog: () => setUploadOpen(true) }} />
        </main>
      </div>

      <UploadDialog open={uploadOpen} onOpenChange={setUploadOpen} />
      <UploadQueuePanel />
    </div>
  );
}
