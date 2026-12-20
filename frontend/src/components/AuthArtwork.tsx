/**
 * Original abstract layered-storage architectural artwork for split-screen auth pages.
 * Pure Obsidian Zinc + Porcelain White + Mint Emerald geometry (no fake claims or logos).
 */
export function AuthArtwork() {
  return (
    <div className="relative flex h-full flex-col justify-between overflow-hidden border-r border-border bg-card p-10 xl:p-12">
      {/* Subtle geometric grid backdrop */}
      <svg
        aria-hidden="true"
        className="pointer-events-none absolute inset-0 h-full w-full opacity-[0.28]"
      >
        <defs>
          <pattern id="vaultora-grid" width="36" height="36" patternUnits="userSpaceOnUse">
            <path d="M 36 0 L 0 0 0 36" fill="none" stroke="currentColor" strokeWidth="0.6" className="text-border-strong" />
          </pattern>
        </defs>
        <rect width="100%" height="100%" fill="url(#vaultora-grid)" />
      </svg>

      <div className="relative z-10 flex items-center gap-2 text-xs font-mono text-muted-foreground tracking-wide uppercase">
        <span className="h-1.5 w-1.5 rounded-full bg-primary" />
        Private Object Storage
      </div>

      {/* Central abstract layered vault geometry */}
      <div className="relative z-10 my-auto flex flex-col items-center py-8">
        <svg
          xmlns="http://www.w3.org/2000/svg"
          viewBox="0 0 360 280"
          fill="none"
          aria-hidden="true"
          className="w-full max-w-sm"
        >
          {/* Base plate */}
          <path
            d="M44 198L180 256L316 198L180 140L44 198Z"
            className="fill-background stroke-border-strong"
            strokeWidth="1.25"
          />
          {/* Middle version layer */}
          <path
            d="M58 156L180 208L302 156L180 104L58 156Z"
            className="fill-card stroke-border-strong"
            strokeWidth="1.25"
          />
          {/* Active verified layer */}
          <path
            d="M72 114L180 160L288 114L180 68L72 114Z"
            className="fill-accent stroke-primary"
            strokeWidth="1.6"
          />
          {/* Structural ribs */}
          <path d="M72 114V198" className="stroke-border-strong" strokeWidth="1" strokeDasharray="3 4" />
          <path d="M288 114V198" className="stroke-border-strong" strokeWidth="1" strokeDasharray="3 4" />
          <path d="M180 160V256" className="stroke-primary/40" strokeWidth="1.1" />
          {/* Internal geometric V emblem */}
          <path
            d="M142 98L180 132L218 98"
            className="stroke-primary"
            strokeWidth="2.2"
            strokeLinecap="square"
          />
          <path
            d="M158 92L180 112L202 92"
            className="stroke-foreground/75"
            strokeWidth="1.4"
            strokeLinecap="square"
          />
          {/* Checksum nodes */}
          <circle cx="180" cy="114" r="2.5" className="fill-primary" />
          <circle cx="72" cy="114" r="2" className="fill-primary/70" />
          <circle cx="288" cy="114" r="2" className="fill-primary/70" />
        </svg>

        <div className="mt-6 max-w-sm text-center space-y-2">
          <p className="text-lg font-medium tracking-[-0.02em] text-foreground">
            Deterministic storage, built for clarity.
          </p>
          <p className="text-sm text-muted-foreground leading-relaxed">
            Immutable object keys, SHA-256 verification, atomic quotas, and recoverable deletes in one clean workspace.
          </p>
        </div>
      </div>

      <div className="relative z-10 flex items-center justify-between text-[11px] font-mono text-muted-foreground">
        <span>SHA-256</span>
        <span>7-Day Retention</span>
        <span>Zero Client Secrets</span>
      </div>
    </div>
  );
}
