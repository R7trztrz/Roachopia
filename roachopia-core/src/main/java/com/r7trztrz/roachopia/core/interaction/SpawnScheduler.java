package com.r7trztrz.roachopia.core.interaction;

import com.r7trztrz.roachopia.core.interaction.InteractionSystem.SpawnRequest;
import com.r7trztrz.roachopia.core.world.GameWorld;

import java.util.ArrayDeque;
import java.util.Objects;

/**
 * Game-thread scheduler. Each batch occupies one slot in the rotation regardless
 * of its size. Only the visible game loop advances the delivery clock.
 *
 * @author Simon Tian
 */
public final class SpawnScheduler {
    private final ArrayDeque<SpawnRequest> batches = new ArrayDeque<>();
    private SpawnPolicy policy;
    private long pending;
    private double credit;

    public SpawnScheduler(SpawnPolicy policy) {
        this.policy = Objects.requireNonNull(policy);
    }

    public long pending() {
        return pending;
    }

    public int batchCount() {
        return batches.size();
    }

    /** Returns the number of individuals that did not fit. */
    public long submit(SpawnRequest request) {
        long accepted = Math.min(request.count(), policy.capacity() - pending);
        if (accepted > 0) {
            batches.addLast(new SpawnRequest(accepted, request.origin()));
            pending += accepted;
        }
        return request.count() - accepted;
    }

    /** Retains the front of the current rotation and reports any trimmed excess. */
    public long configure(SpawnPolicy next) {
        if (policy.instant() != next.instant() || policy.perSecond() != next.perSecond()) {
            credit = 0;
        }
        policy = next;
        long excess = Math.max(0, pending - policy.capacity());
        while (pending > policy.capacity()) {
            var tail = batches.removeLast();
            long removed = Math.min(tail.count(), pending - policy.capacity());
            pending -= removed;
            if (removed < tail.count()) {
                batches.addLast(new SpawnRequest(tail.count() - removed, tail.origin()));
            }
        }
        return excess;
    }

    public void clear() {
        batches.clear();
        pending = 0;
        credit = 0;
    }

    public void advance(GameWorld world, double seconds) {
        if (!Double.isFinite(seconds) || seconds < 0) {
            throw new IllegalArgumentException("Invalid elapsed time");
        }
        if (pending == 0 || !world.canSpawn()) {
            credit = 0;
            return;
        }
        long budget = pending;
        if (!policy.instant()) {
            credit += seconds * policy.perSecond();
            // Tolerate rounding at frame boundaries such as six 60 Hz frames.
            budget = (long) (credit + 1e-9);
            credit = Math.max(0, credit - budget);
        }
        while (budget-- > 0 && pending > 0 && world.canSpawn()) {
            var batch = batches.getFirst();
            if (world.spawnRoach(batch.origin()).isEmpty()) {
                credit = 0;
                return;
            }
            batches.removeFirst();
            pending--;
            if (batch.count() > 1) {
                batches.addLast(new SpawnRequest(batch.count() - 1, batch.origin()));
            }
        }
        if (pending == 0 || !world.canSpawn()) {
            credit = 0;
        }
    }
}
