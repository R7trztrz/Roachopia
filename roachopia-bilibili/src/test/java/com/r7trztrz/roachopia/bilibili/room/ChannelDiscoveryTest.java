package com.r7trztrz.roachopia.bilibili.room;

import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.r7trztrz.roachopia.bilibili.http.BilibiliApiException;
import com.r7trztrz.roachopia.core.live.LiveConnectionException.Reason;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Exercises synthetic response data independently of HTTP and authentication.
 *
 * @author Simon Tian
 */
class ChannelDiscoveryTest {
    private final JsonMapper json = new JsonMapper();

    private ObjectNode data() {
        var data = json.createObjectNode().put("token", "fixture-secret");
        data.putArray("host_list");
        return data;
    }

    private void reject(ObjectNode data) {
        var error = assertThrows(BilibiliApiException.class, () -> ChannelDiscovery.parse(42, data));
        assertEquals(Reason.PROTOCOL, error.reason());
        assertEquals(200, error.httpStatus().orElseThrow());
        assertFalse(error.toString().contains("fixture-secret"));
    }

    @Test
    void filtersInvalidAndDuplicateEndpointsWithoutReordering() throws Exception {
        var data = data();
        var hosts = data.withArray("host_list");
        hosts.addNull();
        hosts.addObject().put("host", "bad.example").put("wss_port", 443);
        hosts.addObject().put("host", "a.bilibili.com").put("wss_port", 443);
        hosts.addObject().put("host", "b.bilibili.com").put("wss_port", 0);
        hosts.addObject().put("host", "A.bilibili.com").put("wss_port", 443);
        hosts.addObject().put("host", "a.bilibili.com").put("wss_port", 2245);
        hosts.addObject().put("host", "c.bilibili.com").put("wss_port", 443);
        var channel = ChannelDiscovery.parse(42, data);
        assertEquals(List.of(new ChannelEndpoint("a.bilibili.com", 443),
                new ChannelEndpoint("a.bilibili.com", 2245),
                new ChannelEndpoint("c.bilibili.com", 443)), channel.endpoints());
    }

    @Test
    void capAppliesToDistinctUsableHosts() throws Exception {
        var data = data();
        var hosts = data.withArray("host_list");
        for (int i = 0; i < 40; i++) {
            hosts.addObject().put("host", "bad.example").put("wss_port", 443);
            hosts.addObject().put("host", "h" + i + ".bilibili.com").put("wss_port", 443);
            hosts.addObject().put("host", "h" + i + ".bilibili.com").put("wss_port", 443);
        }
        var channel = ChannelDiscovery.parse(42, data);
        assertEquals(32, channel.endpoints().size());
        assertEquals("h31.bilibili.com", channel.endpointForAttempt(31).host());
        assertEquals("h0.bilibili.com", channel.endpointForAttempt(32).host());
    }

    @Test
    void requiresANonBlankTextTokenAndUsableHosts() {
        reject(data());
        reject(data().put("host_list", "bad"));
        var valid = data();
        valid.withArray("host_list").addObject().put("host", "a.bilibili.com").put("wss_port", 443);
        reject(valid.putNull("token"));
        reject(valid.put("token", 123));
        reject(valid.put("token", "  "));
        valid.remove("token");
        reject(valid);
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "true", "\"443\"", "443.5", "4294967739", "-1", "0", "65536"})
    void invalidPortNeverFallsBackToAnotherTransport(String port) throws Exception {
        var data = data();
        data.withArray("host_list").addObject().put("host", "a.bilibili.com")
                .put("port", 443).put("ws_port", 443).set("wss_port", json.readTree(port));
        reject(data);
    }
}
