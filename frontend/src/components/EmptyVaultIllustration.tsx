/**
 * Original geometric layered-storage SVG illustration for empty Vaultora states.
 * Drawn strictly with brand burgundy, wine, and dusty rose semantic tokens.
 */
export function EmptyVaultIllustration({ className = "h-32 w-48" }: { className?: string }) {
  return (
    <svg
      xmlns="http://www.w3.org/2000/svg"
      viewBox="0 0 240 144"
      fill="none"
      aria-hidden="true"
      className={className}
    >
      {/* Base archival plate */}
      <path
        d="M52 104L120 132L188 104L120 76L52 104Z"
        className="fill-muted stroke-border-strong"
        strokeWidth="1.25"
      />
      {/* Middle versioned plate */}
      <path
        d="M62 78L120 102L178 78L120 54L62 78Z"
        className="fill-card stroke-border-strong"
        strokeWidth="1.25"
      />
      {/* Active upper vault plate */}
      <path
        d="M72 52L120 72L168 52L120 32L72 52Z"
        className="fill-accent stroke-primary"
        strokeWidth="1.5"
      />
      {/* Structural dashed guides */}
      <path d="M72 52V104" className="stroke-border-strong" strokeWidth="1" strokeDasharray="3 4" />
      <path d="M168 52V104" className="stroke-border-strong" strokeWidth="1" strokeDasharray="3 4" />
      <path d="M120 72V132" className="stroke-primary/40" strokeWidth="1" />
      {/* Mini Vaultora V emblem */}
      <path
        d="M104 46L120 58L136 46"
        className="stroke-primary"
        strokeWidth="1.75"
        strokeLinecap="round"
        strokeLinejoin="round"
      />
      <circle cx="120" cy="32" r="2.2" className="fill-primary" />
    </svg>
  );
}
