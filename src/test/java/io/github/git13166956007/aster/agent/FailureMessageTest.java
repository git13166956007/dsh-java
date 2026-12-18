package io.github.git13166956007.aster.agent;

import java.net.ConnectException;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class FailureMessageTest {
    @Test
    void describesConnectionFailuresAndExceptionsWithoutMessages() {
        assertEquals("无法连接服务，请检查模型地址、网络或代理配置。",
                FailureMessage.describe(new ConnectException()));
        assertEquals("请求失败：IllegalStateException", FailureMessage.describe(new IllegalStateException()));
        assertEquals("provider returned 401", FailureMessage.describe(new IllegalStateException("provider returned 401")));
    }
}
