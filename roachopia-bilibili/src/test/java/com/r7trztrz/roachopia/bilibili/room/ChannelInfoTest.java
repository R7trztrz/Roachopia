package com.r7trztrz.roachopia.bilibili.room;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.net.URI;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Checks destination constraints, snapshot ownership and attempt selection.
 *
 * @author Simon Tian
 */
class ChannelInfoTest {
    private final ChannelEndpoint a = new ChannelEndpoint("A.bilibili.com", 443);
    private final ChannelEndpoint b = new ChannelEndpoint("b.chat.bilibili.com", 2245);

    @Test
    void skipsPreviousEndpointAfterReorderingButAllowsSingleHost() {
        var refreshed = new ChannelInfo(42, List.of(b, a), "fixture");
        assertEquals(b, refreshed.endpointForAttempt(1, a));
        assertEquals(a, refreshed.endpointForAttempt(1, b));
        assertEquals(a, new ChannelInfo(42, List.of(a), "fixture").endpointForAttempt(1, a));
    }

    @Test
    void normalizesHostAndFixesSchemeAndPath() {
        assertEquals(URI.create("wss://a.bilibili.com:443/sub"), a.uri());
        assertEquals(new ChannelEndpoint("a.BILIBILI.COM", 443), a);
        assertEquals("b.chat.bilibili.com", b.uri().getHost());
        assertDoesNotThrow(() -> new ChannelEndpoint("a-1.bilibili.com", 1));
        assertDoesNotThrow(() -> new ChannelEndpoint("z.bilibili.com", 65535));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "bilibili.com", "notbilibili.com", "live.bilibili.com.example",
            "a..bilibili.com", ".bilibili.com", "-a.bilibili.com", "a-.bilibili.com",
            "a.bilibili.com:443", "a.bilibili.com/sub", "user@a.bilibili.com", "127.0.0.1",
            "wss://a.bilibili.com", " a.bilibili.com", "a_b.bilibili.com"})
    void rejectsMalformedHosts(String host) {
        assertThrows(IllegalArgumentException.class, () -> new ChannelEndpoint(host, 443));
    }

    @Test
    void limitsDnsNamesAndPorts() {
        assertThrows(IllegalArgumentException.class, () -> new ChannelEndpoint("a".repeat(64) + ".bilibili.com", 443));
        assertThrows(IllegalArgumentException.class, () -> new ChannelEndpoint("ab.".repeat(81) + "bilibili.com", 443));
        for (int port : new int[]{-1, 0, 65536}) {
            assertThrows(IllegalArgumentException.class, () -> new ChannelEndpoint(a.host(), port));
        }
    }

    @Test
    void snapshotRetainsOrderAndDoesNotExposeTokenInDiagnostics() {
        var hosts = new ArrayList<>(List.of(a, b));
        var info = new ChannelInfo(42, hosts, "fixture-secret");
        hosts.clear();
        assertEquals(42, info.roomId());
        assertEquals(List.of(a, b), info.endpoints());
        assertThrows(UnsupportedOperationException.class, () -> info.endpoints().clear());
        assertEquals(a, info.endpointForAttempt(0));
        assertEquals(b, info.endpointForAttempt(1));
        assertEquals(a, info.endpointForAttempt(2));
        assertEquals(b, info.endpointForAttempt(Integer.MAX_VALUE));
        assertThrows(IllegalArgumentException.class, () -> info.endpointForAttempt(-1));
        assertFalse(info.toString().contains(info.token()));
    }

    @Test
    void refusesInconsistentSnapshots() {
        assertThrows(IllegalArgumentException.class, () -> new ChannelInfo(0, List.of(a), "test"));
        assertThrows(IllegalArgumentException.class, () -> new ChannelInfo(42, List.of(), "test"));
        assertThrows(IllegalArgumentException.class, () -> new ChannelInfo(42, List.of(a), " "));
        assertThrows(IllegalArgumentException.class, () -> new ChannelInfo(42, Collections.nCopies(33, a), "test"));
    }
}
