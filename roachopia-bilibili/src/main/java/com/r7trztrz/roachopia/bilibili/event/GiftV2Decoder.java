package com.r7trztrz.roachopia.bilibili.event;

import com.fasterxml.jackson.databind.JsonNode;
import com.google.protobuf.CodedInputStream;
import com.r7trztrz.roachopia.core.interaction.event.BlindBoxInfo;
import com.r7trztrz.roachopia.core.interaction.event.LiveUser;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Optional;
import java.util.OptionalLong;

/**
 * Reads bounded SEND_GIFT_V2 wire data without retaining the raw envelope.
 *
 * @author Simon Tian
 */
final class GiftV2Decoder {
    private static final int MAX_BYTES = 1 << 20;
    private static final int MAX_BASE64 = 4 * ((MAX_BYTES + 2) / 3);
    private static final int MAX_ITEMS = 256;
    private static final int MAX_DEPTH = 16;

    // Tags include the wire type. Outer and entry fields use separate namespaces.
    private static final int USER = 8, BLIND = 74, ENTRY = 82;
    private static final int ID = 8, NAME = 18, QUANTITY = 24, PRICE = 40,
            TOTAL = 56, CURRENCY = 66, TRANSACTION = 74;

    private static final int BOX_NAME = 26, BOX_PRICE = 48;

    private GiftV2Decoder() {}

    static CommandPayload decode(JsonNode data) {
        String encoded = data.path("pb").textValue();
        if (encoded == null) encoded = data.path("data").path("pb").textValue();
        if (encoded == null || encoded.length() > MAX_BASE64) return CommandPayload.Empty.INSTANCE;
        try {
            byte[] bytes = Base64.getDecoder().decode(encoded);
            if (bytes.length <= MAX_BYTES) return batch(bytes);
        } catch (IOException | IllegalArgumentException invalid) {
            // An invalid outer boundary invalidates even previously readable entries.
        }
        return CommandPayload.Empty.INSTANCE;
    }

    private static GiftBatch batch(byte[] bytes) throws IOException {
        var input = CodedInputStream.newInstance(bytes);
        input.setRecursionLimit(MAX_DEPTH);
        long uid = 0;
        Optional<BlindBoxInfo> blind = Optional.empty();
        int count = 0;
        var items = new ArrayList<GiftItem>();
        for (int tag; (tag = input.readTag()) != 0;) {
            switch (tag) {
                case USER -> uid = input.readUInt64();
                case BLIND -> blind = Optional.of(box(input.readByteArray()));
                case ENTRY -> {
                    if (count == MAX_ITEMS) throw new IOException("Too many gift entries");
                    int index = count++;
                    byte[] entry = input.readByteArray();
                    try {
                        items.add(item(index, entry));
                    } catch (IOException | IllegalArgumentException invalid) {
                        // The parent has already advanced past this length-delimited entry.
                    }
                }
                default -> skip(input, tag);
            }
        }
        if (count == 0) throw new IOException("Missing gift entries");
        var user = uid > 0 ? LiveUser.identified("uid:" + uid, null) : LiveUser.anonymous();
        return new GiftBatch(user, Optional.empty(), blind, items, count - items.size());
    }

    private static BlindBoxInfo box(byte[] bytes) {
        var input = CodedInputStream.newInstance(bytes);
        input.setRecursionLimit(MAX_DEPTH - 1);
        String name = null;
        long price = -1;
        try {
            for (int tag; (tag = input.readTag()) != 0;) {
                switch (tag) {
                    case BOX_NAME -> name = input.readStringRequireUtf8();
                    case BOX_PRICE -> price = input.readUInt64();
                    default -> skip(input, tag);
                }
            }
        } catch (IOException malformed) {
            // The outer length is valid. Keep the box marker even without metadata.
            return BlindBoxInfo.EMPTY;
        }
        // No verified original box ID field in the V2 samples.
        return new BlindBoxInfo(Optional.empty(), Optional.ofNullable(name),
                price >= 0 ? OptionalLong.of(price) : OptionalLong.empty());
    }

    private static GiftItem item(int index, byte[] bytes) throws IOException {
        var input = CodedInputStream.newInstance(bytes);
        input.setRecursionLimit(MAX_DEPTH - 1);
        long id = 0, quantity = 0;
        String name = null, currency = null, transaction = null;
        OptionalLong price = OptionalLong.empty(), total = OptionalLong.empty();
        for (int tag; (tag = input.readTag()) != 0;) {
            switch (tag) {
                case ID -> id = input.readUInt64();
                case NAME -> name = input.readStringRequireUtf8();
                case QUANTITY -> quantity = input.readUInt64();
                case PRICE -> price = OptionalLong.of(input.readUInt64());
                case TOTAL -> total = OptionalLong.of(input.readUInt64());
                case CURRENCY -> currency = input.readStringRequireUtf8();
                case TRANSACTION -> transaction = input.readStringRequireUtf8();
                default -> skip(input, tag);
            }
        }
        return new GiftItem(index, id, name, quantity, price, total, currency, Optional.ofNullable(transaction));
    }

    private static void skip(CodedInputStream input, int tag) throws IOException {
        if (!input.skipField(tag)) throw new IOException("Unexpected end group");
    }
}
