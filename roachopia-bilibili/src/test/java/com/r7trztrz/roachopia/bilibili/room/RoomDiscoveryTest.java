package com.r7trztrz.roachopia.bilibili.room;

import com.fasterxml.jackson.databind.json.JsonMapper;
import com.r7trztrz.roachopia.bilibili.http.BilibiliApiException;
import com.r7trztrz.roachopia.core.live.LiveConnectionException.Reason;
import com.r7trztrz.roachopia.core.live.LiveRoomStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.OptionalLong;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies local validation and the room payload independently of network access.
 *
 * @author Simon Tian
 */
class RoomDiscoveryTest {
    private final JsonMapper json = new JsonMapper();

    @Test
    void acceptsTrimmedPositiveRoomIdsIncludingLongValues() {
        assertEquals(76, RoomDiscovery.parseRoomId(" 76 "));
        assertEquals(Long.MAX_VALUE, RoomDiscovery.parseRoomId(Long.toString(Long.MAX_VALUE)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "0", "01", "-1", "+1", "1.5", "1?x=2", "https://live.bilibili.com/1",
            "9223372036854775808"})
    void refusesInvalidInputBeforeNetworking(String input) {
        assertThrows(IllegalArgumentException.class, () -> RoomDiscovery.parseRoomId(input));
    }

    @ParameterizedTest
    @CsvSource({"0,OFFLINE", "1,LIVE", "2,REPLAY", "99,UNKNOWN"})
    void resolvesAliasAndPreservesUnknownFutureStatus(int status, LiveRoomStatus expected) throws Exception {
        var data = json.createObjectNode().put("room_id", 4_000_000_000L).put("short_id", 76)
                .put("live_status", status).put("uid", 5_000_000_000L).put("other", true);
        var result = RoomDiscovery.parse(76, data);
        assertEquals(new RoomInfo(76, 4_000_000_000L, expected, OptionalLong.of(5_000_000_000L)), result);
        assertFalse(result.toString().contains("5000000000"));
    }

    @Test
    void unavailableOwnerNeverCreatesAnIdentity() throws Exception {
        var data = json.createObjectNode().put("room_id", 42).put("live_status", 0);
        assertTrue(RoomDiscovery.parse(42, data).ownerUid().isEmpty());
        assertTrue(RoomDiscovery.parse(42, data.putNull("uid")).ownerUid().isEmpty());
        assertTrue(RoomDiscovery.parse(42, data.put("uid", 0)).ownerUid().isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "{}", "{\"room_id\":1}", "{\"live_status\":0}",
            "{\"room_id\":0,\"live_status\":0}", "{\"room_id\":\"42\",\"live_status\":1}",
            "{\"room_id\":1,\"live_status\":false}", "{\"room_id\":1,\"live_status\":1.5}",
            "{\"room_id\":9223372036854775808,\"live_status\":1}",
            "{\"room_id\":1,\"live_status\":1,\"uid\":-5}", "{\"room_id\":1,\"live_status\":1,\"uid\":\"2\"}"})
    void rejectsMalformedPayloads(String payload) throws Exception {
        var data = json.readTree(payload);
        var error = assertThrows(BilibiliApiException.class, () -> RoomDiscovery.parse(42, data));
        assertEquals(Reason.PROTOCOL, error.reason());
        assertTrue(error.platformCode().isEmpty());
    }

    @Test
    void snapshotRequiresPositiveIdentifiers() {
        assertThrows(IllegalArgumentException.class,
                () -> new RoomInfo(0, 1, LiveRoomStatus.LIVE, OptionalLong.empty()));
        assertThrows(IllegalArgumentException.class,
                () -> new RoomInfo(1, -1, LiveRoomStatus.LIVE, OptionalLong.empty()));
        assertThrows(IllegalArgumentException.class,
                () -> new RoomInfo(1, 1, LiveRoomStatus.LIVE, OptionalLong.of(0)));
    }
}
