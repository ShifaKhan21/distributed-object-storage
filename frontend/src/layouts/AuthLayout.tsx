import type { ReactNode } from "react";
import { AuthArtwork } from "@/components/AuthArtwork";
import { ThemeToggle } from "@/components/ThemeToggle";
import { VaultoraLogo } from "@/components/VaultoraLogo";

export function AuthLayout({
  title,
  subtitle,
  children,
}: {
  title: string;
  subtitle: string;
  children: ReactNode;
}) {
  return (
    <div className="grid min-h-screen bg-background lg:grid-cols-[minmax(0,1.08fr)_minmax(0,1fr)]">
      {/* Desktop architectural artwork panel */}
      <div className="hidden lg:block">
        <AuthArtwork />
      </div>

      {/* Focused authentication column */}
      <div className="flex flex-col">
        <header className="flex items-center justify-between px-6 py-4 lg:px-10">
          <VaultoraLogo />
          <ThemeToggle />
        </header>

        <main className="flex flex-1 items-center justify-center px-5 py-8 sm:px-8">
          <div className="w-full max-w-[380px] space-y-6">
            <div className="space-y-1.5">
              <h1 className="text-[26px] font-semibold tracking-[-0.025em] leading-tight text-foreground">
                {title}
              </h1>
              <p className="text-sm text-muted-foreground">{subtitle}</p>
            </div>

            <div className="rounded-xl border border-border bg-card p-6 shadow-xs">
              {children}
            </div>
          </div>
        </main>

        <footer className="px-6 py-4 text-center text-xs text-muted-foreground lg:px-10">
          Vaultora · Server-side sessions &amp; SHA-256 integrity verification
        </footer>
      </div>
    </div>
  );
}
