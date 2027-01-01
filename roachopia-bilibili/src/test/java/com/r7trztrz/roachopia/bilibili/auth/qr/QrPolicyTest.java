package com.r7trztrz.roachopia.bilibili.auth.qr;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.r7trztrz.roachopia.core.live.auth.LoginException;
import org.junit.jupiter.api.Test;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verify scan codes, unsuccessful queries and retry limits without sleeping.
 *
 * @author Simon Tian
 */
class QrPolicyTest {
    @Test
    void innerCodesAreStrict() {
        var root = JsonNodeFactory.instance.objectNode().put("code", 0);
        var data = root.putObject("data");
        int[] codes = {86101, 86090, 0, 86038, 99};
        for (int i = 0; i < codes.length; i++) {
            data.put("code", codes[i]);
            assertEquals(QrPollStatus.values()[i], QrPollDecoder.decode(root));
        }
        data.put("code", "0");
        assertThrows(LoginException.class, () -> QrPollDecoder.decode(root));
        data.remove("code");
        assertThrows(LoginException.class, () -> QrPollDecoder.decode(root));
    }

    @Test
    void retriesOnlyTransientFailures() {
        var policy = QrPollingPolicy.DEFAULT;
        assertEquals(Duration.ofSeconds(30), policy.verificationBudget());
        for (var reason : LoginException.Reason.values()) {
            for (int i = 1; i <= 4; i++) {
                var delay = policy.retry(reason, i);
                if (i < 4 && (reason == LoginException.Reason.TIMEOUT || reason == LoginException.Reason.NETWORK)) {
                    assertEquals(Duration.ofSeconds(1L << i), delay.orElseThrow());
                } else assertTrue(delay.isEmpty());
            }
        }
    }
}
