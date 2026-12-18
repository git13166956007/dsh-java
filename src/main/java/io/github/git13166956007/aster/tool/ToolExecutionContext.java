package io.github.git13166956007.aster.tool;

/** The active Agent execution context available to tool handlers on the current thread. */
public final class ToolExecutionContext {
    private static final ThreadLocal<Context> CURRENT = new ThreadLocal<Context>();

    private ToolExecutionContext() {
    }

    public static void set(Context context) {
        CURRENT.set(context);
    }

    public static Context current() {
        return CURRENT.get();
    }

    public static void clear() {
        CURRENT.remove();
    }

    public static String scopeId() {
        Context context = CURRENT.get();
        if (context == null) return "default";
        if (context.conversationId() != null && !context.conversationId().isBlank()) {
            return context.conversationId();
        }
        if (context.runId() != null && !context.runId().isBlank()) return "run:" + context.runId();
        return "default";
    }

    public record Context(String runId, String conversationId, String agentId, String mode) {
    }
}
