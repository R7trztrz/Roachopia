package com.r7trztrz.roachopia.bilibili.event;

import com.r7trztrz.roachopia.bilibili.event.reconciliation.OrderKey;
import com.r7trztrz.roachopia.bilibili.event.reconciliation.ReconciliationPolicy;
import com.r7trztrz.roachopia.core.interaction.event.GuardLevel;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Optional;
import java.util.function.LongSupplier;

/**
 * Only exact transaction identifiers enter settlement. Diagnostic coincidences never supply keys.
 *
 * @author Simon Tian
 */
final class GuardAssociation {
    private final Optional<Probe> probe;

    GuardAssociation(boolean development, ReconciliationPolicy policy, LongSupplier clock) {
        probe = development ? Optional.of(new Probe(policy, clock)) : Optional.empty();
    }

    Optional<OrderKey> identify(GuardPayload payload) {
        probe.ifPresent(value -> value.observe(payload));
        return payload.identifier().map(OrderKey::new);
    }

    long potentialMatches() {
        return probe.map(value -> value.matches).orElse(0L);
    }

    void close() {
        probe.ifPresent(value -> value.samples.clear());
    }

    /**
     * Transient development-only comparison. A pair is counted once within the original window.
     *
     * @author Simon Tian
     */
    private static final class Probe {
        private final LinkedHashMap<Signature, Sample> samples = new LinkedHashMap<>();
        private final int capacity;
        private final long ttl;
        private final LongSupplier clock;
        private long matches;

        Probe(ReconciliationPolicy policy, LongSupplier clock) {
            capacity = policy.pendingCapacity();
            ttl = policy.confirmationTimeout().toNanos();
            this.clock = clock;
        }

        void observe(GuardPayload payload) {
            long now = clock.getAsLong();
            var iterator = samples.values().iterator();
            while (iterator.hasNext() && now - iterator.next().start() >= ttl) iterator.remove();
            if (payload.startTime().isEmpty() || payload.user().isAnonymous()) return;
            var key = new Signature(payload.user().id().orElseThrow(), payload.level(), payload.startTime().orElseThrow());
            boolean purchase = payload.source() == GuardPayload.Source.PURCHASE;
            var previous = samples.get(key);
            if (previous == null) {
                if (samples.size() == capacity) samples.remove(samples.keySet().iterator().next());
                samples.put(key, new Sample(now, purchase, false));
            } else if (!previous.matched() && previous.purchase() != purchase) {
                samples.put(key, new Sample(previous.start(), purchase, true));
                matches++;
            }
        }
    }

    /**
     * No identity from this tuple is exported or used for payment.
     *
     * @author Simon Tian
     */
    private record Signature(String user, GuardLevel level, Instant start) {
        @Override public String toString() { return "Signature[redacted]"; }
    }

    /**
     * First observation and direction of the diagnostic comparison.
     *
     * @author Simon Tian
     */
    private record Sample(long start, boolean purchase, boolean matched) {}
}
