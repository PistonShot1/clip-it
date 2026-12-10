/*
 * One page container for the header, every landing section, the legal pages
 * and the footer, so their left edges line up at every breakpoint.
 */
export const containerClass = "mx-auto w-full max-w-6xl px-6 sm:px-8 xl:max-w-7xl";

/** Lead-in for a section: eyebrow, heading and a line or two under it. */
export const sectionLeadClass = "max-w-2xl";

export function Section({
  id,
  children,
  className = "",
  bordered = true,
}: {
  id?: string;
  children: React.ReactNode;
  className?: string;
  bordered?: boolean;
}) {
  const rule = bordered ? "border-t border-line dark:border-line-dark" : "";
  return (
    <section id={id} className={`${containerClass} ${rule} scroll-mt-6 py-20 ${className}`}>
      {children}
    </section>
  );
}

export function Eyebrow({ children }: { children: React.ReactNode }) {
  return <p className="text-xs font-semibold uppercase tracking-wider text-brand dark:text-brand-400">{children}</p>;
}
