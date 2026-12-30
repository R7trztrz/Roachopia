package com.r7trztrz.roachopia.bilibili.event;

import com.r7trztrz.roachopia.bilibili.event.reconciliation.ReconciliationPolicy;
import com.r7trztrz.roachopia.core.interaction.event.GuardLevel;
import com.r7trztrz.roachopia.core.interaction.event.LiveUser;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.concurrent.atomic.AtomicLong;

import static com.r7trztrz.roachopia.bilibili.event.GuardPayload.Source.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Checks that diagnostic comparisons never manufacture payment identities.
 *
 * @author Simon Tian
 */
class GuardAssociationTest {
    private GuardPayload sample(GuardPayload.Source source, String id) {
        return new GuardPayload(source, Optional.ofNullable(id), LiveUser.identified("uid:42", null),
                GuardLevel.CAPTAIN, Optional.of(Instant.EPOCH), 1, Optional.empty(), OptionalLong.empty(), 100);
    }

    @Test
    void matchesAreReadOnlyAndNeverRefreshTheDeadline() {
        var now = new AtomicLong();
        var policy = ReconciliationPolicy.DEFAULT;
        for (boolean development : new boolean[]{false, true}) {
            var association = new GuardAssociation(development, policy, now::get);
            assertTrue(association.identify(sample(PURCHASE, null)).isEmpty());
            var key = association.identify(sample(RECEIPT_V2, "pf")).orElseThrow();
            assertEquals(key, association.identify(sample(RECEIPT_V1, "pf")).orElseThrow());
            assertNotEquals(key, association.identify(sample(PURCHASE, "other")).orElseThrow());
            assertEquals(development ? 1 : 0, association.potentialMatches());
            now.addAndGet(policy.confirmationTimeout().toNanos());
            assertEquals(key, association.identify(sample(PURCHASE, "pf")).orElseThrow());
            now.addAndGet(policy.confirmationTimeout().toNanos());
            association.identify(sample(RECEIPT_V1, "pf"));
            assertEquals(development ? 1 : 0, association.potentialMatches());
            association.close();
        }
    }
}
