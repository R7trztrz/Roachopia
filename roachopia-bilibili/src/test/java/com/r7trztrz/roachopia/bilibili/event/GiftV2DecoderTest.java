package com.r7trztrz.roachopia.bilibili.event;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.google.protobuf.CodedOutputStream;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Exercises independent item boundaries and whole-envelope limits.
 *
 * @author Simon Tian
 */
class GiftV2DecoderTest {
    static byte[] batch(byte[]... entries) throws IOException {
        var out = new ByteArrayOutputStream();
        var wire = CodedOutputStream.newInstance(out);
        wire.writeUInt64(1, 42);
        wire.writeString(77, "ignored");
        for (var entry : entries) wire.writeByteArray(10, entry);
        wire.flush();
        return out.toByteArray();
    }

    private CommandPayload decode(byte[] bytes) {
        var data = JsonNodeFactory.instance.objectNode();
        data.putObject("data").put("pb", Base64.getEncoder().encodeToString(bytes));
        return GiftV2Decoder.decode(data);
    }

    @Test
    void isolatesBrokenItemsButRejectsBrokenOuterFrames() throws Exception {
        byte[] good = {24, 1};
        byte[] bytes = batch(good, new byte[]{18, 9}, good);
        var result = assertInstanceOf(GiftBatch.class, decode(bytes));
        assertFalse(result.user().isAnonymous());
        assertEquals(1, result.invalidItems());
        assertEquals(2, result.items().get(1).index());
        assertSame(CommandPayload.Empty.INSTANCE, decode(java.util.Arrays.copyOf(bytes, bytes.length - 1)));
    }

    @Test
    void isolatesUnsignedOverflowAndSkipsBlindRewards() throws Exception {
        var out = new ByteArrayOutputStream();
        var wire = CodedOutputStream.newInstance(out);
        wire.writeUInt64(3, 1);
        wire.writeUInt64(5, -1L);
        wire.flush();
        var result = assertInstanceOf(GiftBatch.class, decode(batch(out.toByteArray())));
        assertEquals(1, result.invalidItems());
        out.reset();
        wire.writeByteArray(9, new byte[0]);
        wire.writeByteArray(10, new byte[]{24, 1});
        wire.flush();
        assertTrue(assertInstanceOf(GiftBatch.class, decode(out.toByteArray())).blind());
    }

    @Test
    void keepsBoxMarkerEvenWhenMetadataIsDamaged() throws Exception {
        var out = new ByteArrayOutputStream();
        var wire = CodedOutputStream.newInstance(out);
        wire.writeString(3, "Box");
        wire.writeUInt64(6, 5000);
        wire.flush();
        byte[] descriptor = out.toByteArray();
        for (byte[] metadata : new byte[][]{descriptor, {26, 8}}) {
            out.reset();
            wire.writeByteArray(10, new byte[]{24, 1});
            wire.writeByteArray(9, metadata);
            wire.flush();
            var result = assertInstanceOf(GiftBatch.class, decode(out.toByteArray()));
            var box = result.blindBox().orElseThrow();
            assertEquals(1, result.items().size());
            assertTrue(box.giftId().isEmpty());
            if (metadata == descriptor) {
                assertEquals("Box", box.giftName().orElseThrow());
                assertEquals(5000, box.unitPrice().orElseThrow());
            } else {
                assertTrue(box.unitPrice().isEmpty());
            }
        }
    }

    @Test
    void boundsCountDepthAndSize() throws Exception {
        byte[][] entries = new byte[257][];
        java.util.Arrays.fill(entries, new byte[]{24, 1});
        assertInstanceOf(GiftBatch.class, decode(batch(java.util.Arrays.copyOf(entries, 256))));
        assertSame(CommandPayload.Empty.INSTANCE, decode(batch(entries)));
        assertSame(CommandPayload.Empty.INSTANCE, decode(batch(new byte[1 << 20])));
        var nested = new ByteArrayOutputStream();
        for (int i = 0; i < 17; i++) nested.write(99);
        for (int i = 0; i < 17; i++) nested.write(100);
        nested.write(batch(entries[0]));
        assertSame(CommandPayload.Empty.INSTANCE, decode(nested.toByteArray()));
    }
}
