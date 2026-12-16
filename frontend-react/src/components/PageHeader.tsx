import type { ReactNode } from "react";

type Props = {
  title: string;
  actions?: ReactNode;
};

export function PageHeader({ title, actions }: Props) {
  return (
    <div className="mb-5 flex min-h-9 items-center justify-between gap-4">
      <h1 className="text-lg font-semibold">{title}</h1>
      {actions}
    </div>
  );
}
