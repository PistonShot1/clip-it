/* Native <details> accordion: no JS, keyboard-accessible. */

export type FaqItem = { q: string; a: React.ReactNode };

export function FaqList({ items, className = "" }: { items: FaqItem[]; className?: string }) {
  return (
    <div className={`${className} divide-y divide-line overflow-hidden rounded-xl border border-line bg-card dark:divide-line-dark dark:border-line-dark dark:bg-card-dark`}>
      {items.map((item, i) => (
        <details key={item.q} className="group" open={i === 0}>
          <summary className="flex cursor-pointer list-none items-center justify-between gap-4 px-5 py-4 text-left text-[15px] font-semibold marker:content-none [&::-webkit-details-marker]:hidden">
            <span>{item.q}</span>
            <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" className="h-4 w-4 shrink-0 text-mute transition-transform group-open:rotate-180" aria-hidden>
              <path d="M6 9l6 6 6-6" />
            </svg>
          </summary>
          <div className="px-5 pb-5 text-sm leading-relaxed text-mute dark:text-mute-dark">{item.a}</div>
        </details>
      ))}
    </div>
  );
}
