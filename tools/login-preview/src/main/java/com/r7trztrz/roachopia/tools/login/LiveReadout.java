package com.r7trztrz.roachopia.tools.login;

import com.r7trztrz.roachopia.bilibili.connection.LoginConnectionDiagnostics;
import com.r7trztrz.roachopia.core.interaction.event.*;
import com.r7trztrz.roachopia.core.live.LiveDiagnostics;

import java.math.BigInteger;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

import static com.r7trztrz.roachopia.tools.login.LoginPane.text;

/**
 * Format only normalized public events and aggregate diagnostics for the in-memory developer view.
 *
 * @author Simon Tian
 */
final class LiveReadout {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault());

    private LiveReadout() {}

    static String event(LiveEvent event) {
        var metadata = event.metadata();
        var user = metadata.user();
        var prefix = TIME.format(metadata.receivedAt()) + "    " + user.name().map(name -> name + " ").orElse("")
                + user.id().map(uid -> uid.startsWith("uid:") ? "UID " + uid.substring(4) : uid).orElse(text("live.anonymous")) + "    ";
        if (event instanceof DanmakuEvent message) return prefix + text("live.chat") + "    " + message.content();
        var gift = (GiftEvent) event;
        var value = gift.paymentType() == GiftPaymentType.UNKNOWN ? text("live.unknown")
                : text("live.amount").formatted(gift.interactionValue());
        return prefix + text("kind." + gift.kind()) + "    " + gift.giftName() + " ×" + gift.quantity()
                + "    " + value + gift.superChat().flatMap(SuperChatInfo::message).map(s -> "    " + s).orElse("");
    }

    static String revenue(LiveDiagnostics.Revenue data) {
        var result = new StringBuilder(text("live.total").formatted(data.deliveredGold(), data.correctedGold()));
        for (var kind : GiftKind.values()) {
            result.append("    ").append(text("kind." + kind)).append(" ")
                    .append(data.delivered().getOrDefault(kind, BigInteger.ZERO)).append("/")
                    .append(data.corrected().getOrDefault(kind, BigInteger.ZERO));
        }
        return result.toString();
    }

    static String summary(LiveDiagnostics data, LoginConnectionDiagnostics auth, LiveFeed.Counts counts) {
        return text("live.summary").formatted(data.roomId().orElse("—"),
                data.roomStatus().map(s -> text("broadcast." + s)).orElse("—"),
                auth.ownership().map(s -> text("room." + s)).orElse("—"),
                data.connectedFor().toSeconds(), data.traffic().heartbeatsSent(), data.traffic().heartbeatReplies(),
                data.totalRetries(), counts.messages(), counts.identified(), counts.messages() - counts.identified(),
                counts.gifts(), counts.pending(), counts.dropped());
    }
}
