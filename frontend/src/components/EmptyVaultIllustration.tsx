/**
 * Original geometric layered-storage SVG illustration for empty Vaultora states.
 * Thin zinc outlines with restrained mint accents — zero clutter.
 */
export function EmptyVaultIllustration({ className = "h-28 w-44" }: { className?: string }) {
  return (
    <svg
      xmlns="http://www.w3.org/2000/svg"
      viewBox="0 0 220 130"
      fill="none"
      aria-hidden="true"
      className={className}
    >
      {/* Subtle architectural layers */}
      <path
        d="M52 94L110 118L168 94L110 70L52 94Z"
        className="stroke-border-strong fill-card"
        strokeWidth="1.25"
      />
      <path
        d="M52 72L110 96L168 72L110 48L52 72Z"
        className="stroke-border-strong fill-background"
        strokeWidth="1.25"
      />
      <path
        d="M52 50L110 74L168 50L110 26L52 50Z"
        className="stroke-primary/70 fill-accent"
        strokeWidth="1.5"
      />
      {/* Vertical corner guides */}
      <path d="M52 50V94" className="stroke-border" strokeWidth="1" strokeDasharray="3 3" />
      <path d="M168 50V94" className="stroke-border" strokeWidth="1" strokeDasharray="3 3" />
      <path d="M110 74V118" className="stroke-primary/35" strokeWidth="1" />
      {/* Center mint indicator */}
      <circle cx="110" cy="50" r="3" className="fill-primary" />
      <path
        d="M94 43.5L110 50L126 43.5"
        className="stroke-primary/40"
        strokeWidth="1.25"
        strokeLinecap="round"
      />
    </svg>
  );
}
