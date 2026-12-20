import { cn } from "@/lib/utils";

interface VaultoraLogoProps {
  className?: string;
  showWordmark?: boolean;
  size?: "sm" | "md" | "lg";
  /** Use "inverse" on Deep Burgundy / brand hero surfaces (sidebar, auth panel). */
  variant?: "default" | "inverse";
}

/**
 * Custom Vaultora geometric V monogram formed from two folded storage layers
 * with subtle negative-space depth and Manrope bold wordmark.
 */
export function VaultoraLogo({
  className,
  showWordmark = true,
  size = "md",
  variant = "default",
}: VaultoraLogoProps) {
  const iconSize = size === "sm" ? "h-6 w-6" : size === "lg" ? "h-8 w-8" : "h-7 w-7";
  const textSize = size === "sm" ? "text-[16px]" : size === "lg" ? "text-[22px]" : "text-[18px]";

  // Primary front fold & secondary rear fold colours tuned for light, dark, and inverse surfaces.
  const frontFoldClass = variant === "inverse" ? "text-brand-blush" : "text-primary";
  const rearFoldClass =
    variant === "inverse"
      ? "text-brand-rose"
      : "text-brand-rose dark:text-brand-wine";

  return (
    <span className={cn("inline-flex items-center gap-2 select-none", className)}>
      <svg
        xmlns="http://www.w3.org/2000/svg"
        viewBox="0 0 32 32"
        fill="none"
        aria-hidden="true"
        className={cn(iconSize, "shrink-0")}
      >
        {/* Secondary rear folded storage plane */}
        <path
          d="M20.4 6.5H27.4L19.6 25.5H15.6L20.4 6.5Z"
          fill="currentColor"
          className={rearFoldClass}
        />
        {/* Primary front folded storage plane */}
        <path
          d="M4.6 6.5H11.6L16.4 25.5H12.4L4.6 6.5Z"
          fill="currentColor"
          className={frontFoldClass}
        />
      </svg>
      {showWordmark && (
        <span
          className={cn(
            "font-display font-bold leading-none tracking-[-0.03em]",
            variant === "inverse" ? "text-sidebar-foreground" : "text-foreground",
            textSize
          )}
        >
          Vaultora
        </span>
      )}
    </span>
  );
}
