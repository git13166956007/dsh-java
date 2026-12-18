import { cjk } from "@streamdown/cjk";
import { code } from "@streamdown/code";
import { math } from "@streamdown/math";
import { mermaid } from "@streamdown/mermaid";
import { Streamdown } from "streamdown";
import { cn } from "@/lib/utils";
import type { MessageResponseProps } from "./message";

const plugins = { cjk, code, math, mermaid };

export default function MessageResponseRenderer({ className, ...props }: MessageResponseProps) {
  return <Streamdown className={cn("size-full [&>*:first-child]:mt-0 [&>*:last-child]:mb-0", className)} plugins={plugins} {...props} />;
}
