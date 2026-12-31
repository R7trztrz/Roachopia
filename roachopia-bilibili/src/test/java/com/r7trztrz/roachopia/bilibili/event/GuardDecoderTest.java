package com.r7trztrz.roachopia.bilibili.event;

import com.r7trztrz.roachopia.bilibili.protocol.*;
import com.r7trztrz.roachopia.core.interaction.event.GuardLevel;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.time.Instant;
import java.util.concurrent.Executors;

import static com.r7trztrz.roachopia.bilibili.event.GuardPayload.Source.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Synthetic membership notifications exercise the wire decoder without creating real orders.
 *
 * @author Simon Tian
 */
class GuardDecoderTest {
    private BilibiliCommand decode(String name, String data) throws IOException {
        String json = "{\"cmd\":\"" + name + "\",\"data\":" + data + "}";
        var wire = PacketEncoder.encode(PacketOperation.MESSAGE, PacketVersion.NORMAL, json.getBytes(UTF_8));
        var command = CommandDecoder.decode(PacketDecoder.decode(wire).get(0), Instant.EPOCH);
        assertEquals(BilibiliCommand.Type.GUARD, command.type());
        assertFalse(command.toString().contains("private"));
        return command;
    }

    @Test
    void purchaseKeepsListedPriceWithoutInventingAnId() throws Exception {
        var command = decode("GUARD_BUY", """
                {"uid":11,"guard_level":3,"start_time":2000,"num":12,"price":198000,"username":"private"}
                """);
        var purchase = assertInstanceOf(GuardPayload.class, command.payload());
        assertEquals(PURCHASE, purchase.source());
        assertEquals(GuardLevel.CAPTAIN, purchase.level());
        assertEquals(198000, purchase.listedUnitPrice().orElseThrow());
        assertEquals(2376000, purchase.totalValue());
        assertEquals(2000, purchase.startTime().orElseThrow().getEpochSecond());
        assertTrue(purchase.identifier().isEmpty());
        assertEquals("uid:11", purchase.user().id().orElseThrow());
    }

    @Test
    void v1UsesUnitPriceAndSupportsAnonymousReceipts() throws Exception {
        var command = decode("USER_TOAST_MSG", """
                {"guard_level":2,"price":138000,"num":2,"username":"private","payflow_id":77}
                """);
        var receipt = assertInstanceOf(GuardPayload.class, command.payload());
        assertEquals(RECEIPT_V1, receipt.source());
        assertEquals(GuardLevel.ADMIRAL, receipt.level());
        assertTrue(receipt.user().isAnonymous());
        assertEquals("77", receipt.identifier().orElseThrow());
        assertTrue(receipt.listedUnitPrice().isEmpty());
        assertEquals(276000, receipt.totalValue());
    }

    @Test
    void v2UsesTheWholeOrderPriceOnce() throws Exception {
        var command = decode("USER_TOAST_MSG_V2", """
                {"sender_uinfo":{"uid":10,"base":{"name":"private"}},"guard_info":{"guard_level":1},
                 "pay_info":{"num":12,"price":2016000,"payflow_id":"private-flow","unit":"month"}}
                """);
        var receipt = assertInstanceOf(GuardPayload.class, command.payload());
        assertEquals(RECEIPT_V2, receipt.source());
        assertEquals(GuardLevel.GOVERNOR, receipt.level());
        assertEquals("private-flow", receipt.identifier().orElseThrow());
        assertEquals("month", receipt.unit().orElseThrow());
        assertEquals(12, receipt.quantity());
        assertEquals(2016000, receipt.totalValue());
        assertTrue(receipt.listedUnitPrice().isEmpty());
        assertEquals("uid:10", receipt.user().id().orElseThrow());
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"price\":0", "\"price\":-1", "\"price\":\"100\"", "\"price\":1.2",
            "\"price\":1,\"num\":null", "\"price\":1,\"num\":0", "\"price\":1,\"num\":-1",
            "\"price\":9223372036854775807,\"num\":2", "\"price\":9223372036854775808", "\"uid\":1"})
    void invalidAmountsNeverBecomePayable(String fields) throws Exception {
        for (var name : new String[]{"GUARD_BUY", "USER_TOAST_MSG"}) {
            assertSame(CommandPayload.Empty.INSTANCE, decode(name, "{\"guard_level\":1," + fields + "}").payload());
        }
    }

    @Test
    void rejectsZeroReceiptsAndUnknownLevels() throws Exception {
        assertSame(CommandPayload.Empty.INSTANCE, decode("USER_TOAST_MSG_V2", """
                {"guard_info":{"guard_level":3},"pay_info":{"price":0,"payflow_id":"private"}}
                """).payload());
        assertSame(CommandPayload.Empty.INSTANCE, decode("GUARD_BUY", "{\"guard_level\":4,\"price\":1}").payload());
    }

    @Test
    void aPurchaseWaitsForItsReceipt() throws Exception {
        var command = decode("GUARD_BUY", """
                {"guard_level":3,"price":198000,"order_id":"private-order"}
                """);
        var purchase = assertInstanceOf(GuardPayload.class, command.payload());
        assertEquals(1, purchase.quantity());
        assertEquals("private-order", purchase.identifier().orElseThrow());
        var serial = Executors.newSingleThreadScheduledExecutor();
        try (var dispatcher = new CommandDispatcher(serial)) {
            var events = new java.util.ArrayList<com.r7trztrz.roachopia.core.interaction.event.LiveEvent>();
            CommandFixture.join(dispatcher, events::add).accept(command);
            assertTrue(events.isEmpty());
            assertEquals(1, dispatcher.reconciliation().pendingOrders());
            assertEquals(1L, dispatcher.snapshot().recognized().get("GUARD_BUY"));
        } finally {
            serial.shutdownNow();
        }
    }
}
