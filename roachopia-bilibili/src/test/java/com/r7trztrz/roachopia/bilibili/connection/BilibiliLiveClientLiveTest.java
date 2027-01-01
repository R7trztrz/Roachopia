package com.r7trztrz.roachopia.bilibili.connection;

import com.r7trztrz.roachopia.bilibili.BilibiliRuntime;
import com.r7trztrz.roachopia.core.live.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import static com.r7trztrz.roachopia.core.live.ConnectionState.*;
import static com.r7trztrz.roachopia.core.interaction.event.GiftKind.*;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Opt-in anonymous acceptance test through the platform-neutral client only.
 * Print public room metadata and aggregate counters, never individual events.
 *
 * @author Simon Tian
 */
@EnabledIfSystemProperty(named = "roachopia.test.clientRoom", matches = "[1-9][0-9]{0,18}")
class BilibiliLiveClientLiveTest {
    @Test
    void collectsDiagnosticsFromPublicClient() throws Exception {
        var request = new LiveConnectionRequest(System.getProperty("roachopia.test.clientRoom"),
                LiveConnectionRequest.Mode.ANONYMOUS);
        int seconds = Integer.getInteger("roachopia.test.observeSeconds", 10);
        assertTrue(seconds >= 0 && seconds <= 3600);
        var probe = new JoinProbe(true);
        try (var runtime = new BilibiliRuntime()) {
            LiveClient client = runtime.client();
            client.connect(request, probe).toCompletableFuture().get(60, SECONDS);
            runtime.authenticator().logout().toCompletableFuture().get(3, SECONDS);
            assertEquals(CONNECTED, client.state());
            assertFalse(runtime.client().loginDiagnostics().toCompletableFuture().get(3, SECONDS).authenticated());
            var initial = client.diagnostics().toCompletableFuture().get(5, SECONDS);
            long receivedAtJoin = initial.traffic().receivedMessages();
            for (int elapsed = 30; elapsed < seconds; elapsed += 30) {
                SECONDS.sleep(30);
                var point = client.diagnostics().toCompletableFuture().get(5, SECONDS);
                assertEquals(initial.sessionId(), point.sessionId());
                System.out.printf("LIVE_PROGRESS elapsed=%ds state=%s status=%s retries=%d %s%n",
                        elapsed, point.state(), point.roomStatus().orElse(LiveRoomStatus.UNKNOWN), point.totalRetries(), point.traffic());
            }
            if (seconds > 0) SECONDS.sleep((seconds - 1) % 30 + 1);
            var sample = client.diagnostics().toCompletableFuture().get(5, SECONDS);
            assertEquals(CONNECTED, sample.state());
            assertEquals(probe.resolvedRoom, sample.roomId().orElseThrow());
            assertEquals(probe.sessions.get(0), sample.sessionId().orElseThrow());
            assertTrue(sample.phase().isEmpty());
            var traffic = sample.traffic();
            assertEquals(initial.sessionId(), sample.sessionId());
            assertEquals(receivedAtJoin, initial.traffic().receivedMessages());
            assertTrue(traffic.receivedMessages() >= receivedAtJoin);
            assertTrue(traffic.decodedPackets() >= 1);
            if (seconds >= 35 && sample.totalRetries() == initial.totalRetries()) {
                assertTrue(traffic.heartbeatReplies() >= 2);
            }
            if (seconds >= 10) {
                assertTrue(traffic.heartbeatReplies() > 0);
                assertTrue(sample.sinceHeartbeatReply().isPresent());
            }
            System.out.printf("LIVE_SAMPLE room=%s status=%s connected=%ds retries=%d %s%n",
                    sample.roomId().orElseThrow(), sample.roomStatus().orElseThrow(),
                    sample.connectedFor().toSeconds(), sample.totalRetries(), traffic);
            var commands = sample.commands();
            long recognized = commands.recognized().values().stream().mapToLong(Long::longValue).sum();
            assertEquals(traffic.businessPackets(), recognized + commands.unknownCount() + commands.malformed());
            System.out.printf("LIVE_COMMANDS recognized=%s unknown=%d distinctTracked=%d malformed=%d%n",
                    commands.recognized(), commands.unknownCount(), commands.unknownNames().size(), commands.malformed());
            client.disconnect().toCompletableFuture().get(5, SECONDS);
            var end = client.diagnostics().toCompletableFuture().get(5, SECONDS);
            assertEquals(DISCONNECTED, end.state());
            assertEquals(sample.sessionId(), end.sessionId());
            assertTrue(end.traffic().receivedBytes() >= traffic.receivedBytes());
            // Compare after disconnect so that callbacks cannot race the final counts.
            assertEquals(0, end.reconciliation().pendingOrders());
            System.out.printf("LIVE_RECONCILIATION %s%n", end.reconciliation());
            var rooms = end.roomStatuses();
            assertTrue(rooms.synchronizations() > 0);
            assertEquals(probe.syncs, rooms.synchronizations());
            assertEquals(probe.transitions, rooms.transitions());
            assertEquals(probe.lastStatus, end.roomStatus().orElseThrow());
            assertEquals(rooms.liveNotifications() + rooms.preparingNotifications(),
                    rooms.transitions() + rooms.duplicates() + rooms.roomMismatches() + rooms.invalidMessages());
            System.out.printf("LIVE_ROOM_SUMMARY status=%s %s%n", probe.lastStatus, rooms);
            var chats = end.commands();
            assertEquals(chats.recognized().getOrDefault("DANMU_MSG", 0L).longValue(),
                    chats.danmakuEvents() + chats.invalidDanmaku());
            assertEquals(chats.danmakuEvents(), probe.chats);
            assertEquals(chats.anonymousDanmaku(), probe.anonymous);
            var boxes = end.blindBoxes();
            assertEquals(boxes.paid() + boxes.free() + boxes.unknown(), probe.boxes);
            System.out.printf("LIVE_BLIND_BOXES %s gold=%s%n", boxes, probe.boxGold);
            var gifts = end.gifts();
            assertEquals(gifts.paid() + gifts.free() + gifts.unknown(), probe.gifts);
            System.out.printf("LIVE_GIFTS %s duplicate=%d gold=%s%n",
                    gifts, end.reconciliation().duplicateGifts(), probe.gold);
            assertEquals(end.superChats().delivered(), probe.superChats);
            System.out.printf("LIVE_SUPER_CHATS %s gold=%s%n", end.superChats(), probe.superChatGold);
            var guards = end.guards();
            assertEquals(guards.delivered(), probe.guards);
            assertEquals(guards.deliveredGold(), probe.guardGold);
            assertEquals(guards.delivered(), guards.confirmed() + guards.fallbacks());
            assertEquals(guards.delivered(), guards.captains() + guards.admirals() + guards.governors());
            System.out.printf("LIVE_GUARDS %s%n", guards);
            var interactive = end.interactiveGifts();
            assertEquals(probe.interactive, interactive.delivered());
            assertEquals(interactive.notifications(), interactive.recognized() + interactive.invalidMessages()
                    + interactive.missingOrderIds() + interactive.identityConflicts() + interactive.amountConflicts()
                    + interactive.unsupportedCombos() + interactive.unsupportedBatches()
                    + interactive.multipleEffects() + interactive.blindDisplays());
            System.out.printf("LIVE_INTERACTIVE %s gold=%s%n", interactive, probe.interactiveGold);
            var revenue = end.revenue();
            assertEquals(probe.interactiveGold, revenue.delivered().get(INTERACTIVE));
            assertEquals(probe.gold, revenue.delivered().get(NORMAL));
            assertEquals(probe.boxGold, revenue.delivered().get(BLIND_BOX));
            assertEquals(probe.superChatGold, revenue.delivered().get(SUPER_CHAT));
            assertEquals(probe.guardGold, revenue.delivered().get(GUARD));
            assertEquals(probe.totalGold(), revenue.deliveredGold());
            var correctedInteractive = revenue.corrected().get(INTERACTIVE);
            var corrected = probe.gold.add(probe.boxGold).add(probe.superChatGold)
                    .add(guards.correctedGold()).add(correctedInteractive);
            assertEquals(corrected, revenue.correctedGold());
            System.out.printf("LIVE_REVENUE ordinary=%s blindBoxes=%s superChats=%s guards=%s interactive=%s "
                            + "deliveredGold=%s correctedGold=%s%n",
                    probe.gold, probe.boxGold, probe.superChatGold, guards.correctedGold(), correctedInteractive,
                    probe.totalGold(), corrected);
            assertFalse(probe.invalidDelivery);
            System.out.printf("LIVE_CHAT events=%d anonymous=%d identified=%d invalid=%d timeFallbacks=%d%n",
                    probe.chats, probe.anonymous, probe.chats - probe.anonymous,
                    chats.invalidDanmaku(), chats.timestampFallbacks());
            String next = System.getProperty("roachopia.test.switchRoom");
            if (next != null) {
                assertTrue(next.matches("[1-9][0-9]{0,18}"));
                var other = new LiveConnectionRequest(next, LiveConnectionRequest.Mode.ANONYMOUS);
                client.connect(other, new JoinProbe()).toCompletableFuture().get(60, SECONDS);
                var switched = client.diagnostics().toCompletableFuture().get(5, SECONDS);
                assertEquals(CONNECTED, switched.state());
                assertNotEquals(end.sessionId(), switched.sessionId());
                assertNotEquals(end.roomId(), switched.roomId());
                System.out.printf("LIVE_SWITCH room=%s status=%s%n",
                        switched.roomId().orElseThrow(), switched.roomStatus().orElseThrow());
                client.disconnect().toCompletableFuture().get(5, SECONDS);
                assertEquals(DISCONNECTED, client.state());
            }
        }
    }
}
