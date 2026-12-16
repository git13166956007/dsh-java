import { Alert, AlertDescription } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import { cn } from "@/lib/utils";
import type { ToolUIPart } from "ai";
import { createContext, useContext, useMemo, type ComponentProps, type ReactNode } from "react";

type ToolUIPartApproval =
  | { id: string; approved?: never; reason?: never }
  | { id: string; approved: boolean; reason?: string }
  | { id: string; approved: true; reason?: string }
  | { id: string; approved: false; reason?: string }
  | undefined;

interface ConfirmationContextValue {
  approval: ToolUIPartApproval;
  state: ToolUIPart["state"];
}

const ConfirmationContext = createContext<ConfirmationContextValue | null>(null);

function useConfirmation() {
  const context = useContext(ConfirmationContext);
  if (!context) throw new Error("Confirmation components must be used within Confirmation");
  return context;
}

export type ConfirmationProps = ComponentProps<typeof Alert> & {
  approval?: ToolUIPartApproval;
  state: ToolUIPart["state"];
};

export function Confirmation({ className, approval, state, ...props }: ConfirmationProps) {
  const contextValue = useMemo(() => ({ approval, state }), [approval, state]);
  if (!approval || state === "input-streaming" || state === "input-available") return null;
  return (
    <ConfirmationContext.Provider value={contextValue}>
      <Alert className={cn("flex flex-col gap-2", className)} {...props} />
    </ConfirmationContext.Provider>
  );
}

export type ConfirmationTitleProps = ComponentProps<typeof AlertDescription>;

export function ConfirmationTitle({ className, ...props }: ConfirmationTitleProps) {
  return <AlertDescription className={cn("inline", className)} {...props} />;
}

export function ConfirmationRequest({ children }: { children?: ReactNode }) {
  const { state } = useConfirmation();
  return state === "approval-requested" ? children : null;
}

export function ConfirmationAccepted({ children }: { children?: ReactNode }) {
  const { approval, state } = useConfirmation();
  if (
    !approval?.approved
    || (state !== "approval-responded"
      && state !== "output-denied"
      && state !== "output-available")
  ) return null;
  return children;
}

export function ConfirmationRejected({ children }: { children?: ReactNode }) {
  const { approval, state } = useConfirmation();
  if (
    approval?.approved !== false
    || (state !== "approval-responded"
      && state !== "output-denied"
      && state !== "output-available")
  ) return null;
  return children;
}

export function ConfirmationActions({ className, ...props }: ComponentProps<"div">) {
  const { state } = useConfirmation();
  if (state !== "approval-requested") return null;
  return <div className={cn("flex items-center justify-end gap-2 self-end", className)} {...props} />;
}

export function ConfirmationAction(props: ComponentProps<typeof Button>) {
  return <Button className="h-8 px-3 text-sm" type="button" {...props} />;
}
