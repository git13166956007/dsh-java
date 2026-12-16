import type { ReactNode } from "react";

export function ResourceGrid({ children }: { children: ReactNode }) {
  return (
    <div className="grid gap-4 [grid-template-columns:repeat(auto-fill,minmax(320px,1fr))]">
      {children}
    </div>
  );
}
