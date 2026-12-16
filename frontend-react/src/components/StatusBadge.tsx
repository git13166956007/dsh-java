import { Badge } from "@/components/ui/badge";
import { cn } from "@/lib/utils";

const tones: Record<string, string> = {
  COMPLETED: "bg-emerald-50 text-emerald-700",
  ENABLED: "bg-emerald-50 text-emerald-700",
  ACTIVE: "bg-emerald-50 text-emerald-700",
  RUNNING: "bg-blue-50 text-blue-700",
  CONNECTED: "bg-emerald-50 text-emerald-700",
  CONNECTING: "bg-amber-50 text-amber-700",
  WAITING_APPROVAL: "bg-amber-50 text-amber-700",
  FAILED: "bg-red-50 text-red-700",
  CANCELLED: "bg-red-50 text-red-700",
  DISABLED: "bg-neutral-100 text-neutral-600",
};

export function StatusBadge({ status }: { status?: string }) {
  const value = status || "UNKNOWN";
  return (
    <Badge variant="secondary" className={cn("rounded-full", tones[value])}>
      {value}
    </Badge>
  );
}
