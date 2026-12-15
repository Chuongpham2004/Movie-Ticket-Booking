import type { ReactNode } from 'react';

/** A framed title over rows of cinema seats, as on a theatre's seating chart. */
export function SectionTitle({ children }: { children: ReactNode }) {
  return (
    <div className="section-title">
      <div className="section-title-box">{children}</div>
    </div>
  );
}
