package io.github.git13166956007.aster.agent;

import java.net.ConnectException;

/** User-visible failure text, including exceptions that have no detail message. */
public final class FailureMessage {
    private FailureMessage() { }

    public static String describe(Exception exception) {
        if (exception instanceof ConnectException) {
            return "无法连接服务，请检查模型地址、网络或代理配置。";
        }
        String message = exception.getMessage();
        return message == null || message.isBlank()
                ? "请求失败：" + exception.getClass().getSimpleName() : message;
    }
}
