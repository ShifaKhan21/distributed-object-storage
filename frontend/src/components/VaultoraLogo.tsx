import { cn } from "@/lib/utils";

interface VaultoraLogoProps {
  className?: string;
  showWordmark?: boolean;
  size?: "sm" | "md" | "lg";
}

/**
 * Original minimal geometric Vaultora mark combining an abstract V, vault frame,
 * and layered inner storage chevron. Uses only Obsidian Zinc, Porcelain White, and Mint.
 */
export function VaultoraLogo({
  className,
  showWordmark = true,
  size = "md",
}: VaultoraLogoProps) {
  const iconSize = size === "sm" ? "h-6 w-6" : size === "lg" ? "h-8 w-8" : "h-7 w-7";
  const textSize = size === "sm" ? "text-sm" : size === "lg" ? "text-lg" : "text-[15px]";

  return (
    <span className={cn("inline-flex items-center gap-2.5 select-none", className)}>
      <svg
        xmlns="http://www.w3.org/2000/svg"
        viewBox="0 0 32 32"
        fill="none"
        aria-hidden="true"
        className={cn(iconSize, "shrink-0")}
      >
        <rect
          x="0.75"
          y="0.75"
          width="30.5"
          height="30.5"
          rx="7"
          className="fill-[#09090B] stroke-border-strong"
          strokeWidth="1.25"
        />
        <path
          d="M7.5 10.5L16 23.5L24.5 10.5"
          stroke="#5EEAD4"
          strokeWidth="2.2"
          strokeLinecap="square"
          strokeLinejoin="miter"
        />
        <path
          d="M11 8.5L16 16.2L21 8.5"
          stroke="#FAFAFA"
          strokeWidth="1.5"
          strokeLinecap="square"
          strokeLinejoin="miter"
        />
        <path d="M13 8.5H19" stroke="#52525B" strokeWidth="1.2" />
      </svg>
      {showWordmark && (
        <span className={cn("font-semibold tracking-[-0.02em] text-foreground", textSize)}>
          Vaultora
        </span>
      )}
    </span>
  );
}
