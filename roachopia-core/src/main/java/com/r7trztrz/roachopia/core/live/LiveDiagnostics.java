package com.r7trztrz.roachopia.core.live;

import com.r7trztrz.roachopia.core.interaction.event.LivePlatform;
import com.r7trztrz.roachopia.core.interaction.event.GiftKind;

import java.math.BigInteger;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Immutable point-in-time view of one logical connection. Traffic survives
 * retries and disconnect until another explicit connect. Times describe only
 * the currently acknowledged transport. Never include credentials or payloads.
 *
 * @author Simon Tian
 */
public record LiveDiagnostics(
        LivePlatform platform,
        Optional<UUID> sessionId,
        ConnectionState state,
        Optional<ConnectionPhase> phase,
        Optional<String> roomId,
        Optional<LiveRoomStatus> roomStatus,
        Duration connectedFor,
        Optional<Duration> sinceHeartbeatReply,
        Traffic traffic,
        Commands commands,
        RoomStatuses roomStatuses,
        Gifts gifts,
        BlindBoxes blindBoxes,
        SuperChats superChats,
        Guards guards,
        InteractiveGifts interactiveGifts,
        Revenue revenue,
        Reconciliation reconciliation,
        long totalRetries,
        int consecutiveRetries,
        Optional<ReconnectInfo> pendingRetry,
        Optional<LiveConnectionException.Reason> lastFailure,
        boolean retriesExhausted
) {
    /**
     * Join synchronizations are independent of the four mutually exclusive notification outcomes.
     *
     * @author Simon Tian
     */
    public record RoomStatuses(long liveNotifications, long preparingNotifications, long transitions,
                               long duplicates, long roomMismatches, long invalidMessages, long synchronizations) {}

    /**
     * Display classifications count notifications, including replays. Guard displays overlap
     * those classifications. Delivered counts reflect callbacks, not corrected categories.
     * Reclassified counts pending takeovers, lateReclassifications counts post-delivery moves.
     *
     * @author Simon Tian
     */
    public record InteractiveGifts(long notifications, long recognized, long delivered, long invalidMessages,
                                   long missingOrderIds, long identityConflicts, long amountConflicts,
                                   long unsupportedCombos, long unsupportedBatches, long multipleEffects,
                                   long blindDisplays, long guardDisplays, long reclassified,
                                   long lateReclassifications) {}

    /**
     * Session values in gold seeds. Corrections never change delivered game events.
     *
     * @author Simon Tian
     */
    public record Revenue(Map<GiftKind, BigInteger> delivered, Map<GiftKind, BigInteger> corrected) {
        public Revenue {
            delivered = Map.copyOf(delivered);
            corrected = Map.copyOf(corrected);
        }

        public BigInteger deliveredGold() {
            return delivered.values().stream().reduce(BigInteger.ZERO, BigInteger::add);
        }

        public BigInteger correctedGold() {
            return corrected.values().stream().reduce(BigInteger.ZERO, BigInteger::add);
        }
    }

    /**
     * Gift notifications span both kinds. Ordinary item counts include replays, while paid, free
     * and unknown count deliveries. No viewer or transaction data is retained.
     *
     * @author Simon Tian
     */
    public record Gifts(long v1Notifications, long v2Notifications, long items, long paid, long free,
                        long unknown, long missingIds, long invalidItems, long v2DecodeFailures,
                        long amountConflicts, long timestampFallbacks, long blindBatches) {}

    /**
     * Box inputs include replays. Payment counts include only delivered rewards.
     * Missing metadata counts batches with no usable original box fields.
     *
     * @author Simon Tian
     */
    public record BlindBoxes(long batches, long items, long paid, long free, long unknown,
                             long missingRewardPrices, long missingBoxMetadata, long invalidItems) {}

    /**
     * Language and deletion counts include all notifications. Sender, text and
     * timestamp fallback counters describe delivered paid events only.
     *
     * @author Simon Tian
     */
    public record SuperChats(long standardMessages, long japaneseMessages, long deleteNotifications,
                             long delivered, long anonymous, long missingIds, long missingMessages,
                             long invalidMessages, long timestampFallbacks) {}

    /**
     * Membership notification and order totals. Only development mode observes
     * potential matches. A late price change never changes deliveredGold.
     *
     * @author Simon Tian
     */
    public record Guards(long purchaseNotifications, long v1Receipts, long v2Receipts, long delivered,
                         long captains, long admirals, long governors, long confirmed, long fallbacks,
                         long missingOrderIds, long invalidMessages, long ambiguousNotifications,
                         long lateCorrections, long potentialMatches, long displayEchoes,
                         BigInteger deliveredGold, BigInteger correctedGold) {}

    /**
     * Session totals and the current pending count. No order or viewer identifiers.
     *
     * @author Simon Tian
     */
    public record Reconciliation(long duplicateDanmaku, long duplicateGifts, long missingMessageIds,
                                 int pendingOrders, long confirmedOrders, long timedOutOrders,
                                 long earlySettlements, long discardedOrders, long lateReceipts,
                                 long capacityEvictions, long expiredEntries, long amountOverflows) {}

    /**
     * Business command counts, separate from binary packet failures. The unknown
     * total includes names omitted by the adapter's safety and capacity limits.
     *
     * @author Simon Tian
     */
    public record Commands(Map<String, Long> recognized, Map<String, Long> unknownNames,
                           long unknownCount, long malformed, long danmakuEvents,
                           long anonymousDanmaku, long invalidDanmaku, long timestampFallbacks) {
        public Commands {
            recognized = Map.copyOf(recognized);
            unknownNames = Map.copyOf(unknownNames);
        }
    }

    /**
     * Wire bytes include incomplete fragments. Message counts are complete
     * messages only. Peaks are per message, including nested expansions.
     *
     * @author Simon Tian
     */
    public record Traffic(
            long receivedMessages, long receivedBytes, long peakMessageBytes, long peakExpandedBytes,
            long decodedPackets, long businessPackets, long unknownPackets, long decodeFailures,
            long heartbeatsSent, long heartbeatReplies
    ) {
        public static final Traffic EMPTY = new Traffic(0, 0, 0, 0, 0, 0, 0, 0, 0, 0);

        /** Combine disjoint attempts. Peak values are never additive. */
        public Traffic plus(Traffic next) {
            return new Traffic(receivedMessages + next.receivedMessages, receivedBytes + next.receivedBytes,
                    Math.max(peakMessageBytes, next.peakMessageBytes),
                    Math.max(peakExpandedBytes, next.peakExpandedBytes),
                    decodedPackets + next.decodedPackets, businessPackets + next.businessPackets,
                    unknownPackets + next.unknownPackets, decodeFailures + next.decodeFailures,
                    heartbeatsSent + next.heartbeatsSent, heartbeatReplies + next.heartbeatReplies);
        }
    }
}
