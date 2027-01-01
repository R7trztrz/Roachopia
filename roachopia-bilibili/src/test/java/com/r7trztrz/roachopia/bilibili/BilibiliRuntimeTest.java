package com.r7trztrz.roachopia.bilibili;

import org.junit.jupiter.api.Test;

import java.util.concurrent.ScheduledThreadPoolExecutor;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Closing one borrower must not tear down the dispatcher used by another.
 *
 * @author Simon Tian
 */
class BilibiliRuntimeTest {
    @Test void independentLifetimesAndCallbackShutdown() throws Exception {
        var dispatcher = new ScheduledThreadPoolExecutor(1);
        try (var runtime = new BilibiliRuntime(dispatcher)) {
            runtime.client().disconnect().toCompletableFuture().get(2, SECONDS);
            runtime.client().close();
            runtime.authenticator().logout().toCompletableFuture().get(2, SECONDS);
            assertFalse(dispatcher.isShutdown());
            dispatcher.submit(runtime::close).get(2, SECONDS);
            assertTrue(dispatcher.awaitTermination(3, SECONDS));
        }
    }

    @Test void closingLoginLeavesClientUsable() throws Exception {
        try (var runtime = new BilibiliRuntime()) {
            runtime.authenticator().close();
            assertNotNull(runtime.client().diagnostics().toCompletableFuture().get(2, SECONDS));
        }
    }
}
