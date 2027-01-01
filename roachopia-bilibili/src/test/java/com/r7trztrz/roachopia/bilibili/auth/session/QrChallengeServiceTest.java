package com.r7trztrz.roachopia.bilibili.auth.session;

import com.r7trztrz.roachopia.bilibili.http.BilibiliHttpClient;
import com.r7trztrz.roachopia.core.live.auth.LoginException;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpRequest;
import java.time.Duration;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static com.r7trztrz.roachopia.bilibili.auth.session.QrChallengeDecoderTest.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Exercise generation, replacement and cleanup without requesting a real login challenge.
 *
 * @author Simon Tian
 */
@Timeout(12)
class QrChallengeServiceTest {
    @Test
    void usesTheGenerateRouteAndCleansUpWithoutOwningTheSharedTimer() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var status = new AtomicInteger(200);
        server.createContext("/fixture", exchange -> {
            try (exchange) {
                byte[] body = response(URL, KEY).toString().getBytes(UTF_8);
                exchange.sendResponseHeaders(status.get(), body.length);
                exchange.getResponseBody().write(body);
            }
        });
        server.start();
        var timer = new ScheduledThreadPoolExecutor(1);
        timer.setRemoveOnCancelPolicy(true);
        var http = new BilibiliHttpClient();
        var local = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/fixture");
        var login = new LoginHttpClient((request, timeout, sink) -> {
            if (!request.uri().equals(LoginEndpoint.GENERATE.uri) || request.headers().firstValue("Cookie").isPresent()) {
                throw new IllegalArgumentException("Unexpected request");
            }
            return http.loginGet(HttpRequest.newBuilder(local).build(), timeout, sink);
        });
        var clock = new AtomicLong();
        try (var service = new QrChallengeService(login, clock::get, timer)) {
            var first = service.issue();
            var code = first.code().toCompletableFuture().get(5, SECONDS);
            assertEquals(URL, QrCodeEncoderTest.decode(code));
            assertFalse(first.toString().contains(KEY));
            assertEquals(Duration.ofSeconds(180), service.remaining(first.loginId()));
            clock.set(SECONDS.toNanos(180));
            assertTrue(service.remaining(first.loginId()).isZero());
            status.set(429);
            var failure = assertThrows(ExecutionException.class,
                    () -> service.issue().code().toCompletableFuture().get(3, SECONDS));
            var error = assertInstanceOf(LoginException.class, failure.getCause());
            assertEquals(LoginException.Reason.RATE_LIMITED, error.reason());
            assertNull(error.getCause());
            assertEquals(2, login.diagnostics().requests());
            assertTrue(timer.getQueue().isEmpty());
        } finally {
            server.stop(0);
            boolean released = timer.isShutdown();
            timer.shutdownNow();
            assertFalse(released);
        }
    }

    @Test
    void timerReleasesTheExpiredAttemptWithoutAnotherHttpRequest() throws Exception {
        var login = new LoginHttpClient((request, timeout, sink) -> response(URL, KEY));
        var clock = new AtomicLong();
        var timer = new ScheduledThreadPoolExecutor(1);
        timer.setRemoveOnCancelPolicy(true);
        try (var service = new QrChallengeService(login, clock::get, timer)) {
            var task = service.issue();
            task.code().toCompletableFuture().get(3, SECONDS);
            // Run the real deadline task with a simulated clock instead of sleeping three minutes.
            var expiry = timer.getQueue().element();
            assertTrue(timer.remove(expiry));
            clock.set(SECONDS.toNanos(180));
            expiry.run();
            clock.set(0);
            assertTrue(service.remaining(task.loginId()).isZero());
            assertTrue(timer.getQueue().isEmpty());
            assertEquals(1, login.diagnostics().requests());
        } finally {
            timer.shutdownNow();
        }
    }

    @Test
    void replacingBothRunningAndQueuedWorkRejectsLateResults() throws Exception {
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var calls = new AtomicInteger();
        var login = new LoginHttpClient((request, timeout, sink) -> {
            if (calls.incrementAndGet() == 1) {
                entered.countDown();
                try {
                    release.await(4, SECONDS);
                } catch (InterruptedException ignored) {
                    // Simulate delayed completion despite cancellation.
                    release.await(4, SECONDS);
                }
                return response(URL.replace(KEY, KEY + "old"), KEY + "old");
            }
            return response(URL, KEY);
        });
        try (var service = new QrChallengeService(login, System::nanoTime, null)) {
            var old = service.issue();
            assertTrue(entered.await(3, SECONDS));
            var queued = service.issue();
            var latest = service.issue();
            assertNotEquals(old.loginId(), latest.loginId());
            assertCancelled(old);
            assertCancelled(queued);
            release.countDown();
            var code = latest.code().toCompletableFuture().get(4, SECONDS);
            assertEquals(URL, QrCodeEncoderTest.decode(code));
            assertEquals(2, calls.get());
            service.cancel(old.loginId());
            assertFalse(service.remaining(latest.loginId()).isZero());
            service.cancel(latest.loginId());
            assertTrue(service.remaining(latest.loginId()).isZero());
        } finally {
            release.countDown();
        }
    }

    @Test
    void closingInterruptsWorkAndRejectsFutureRequests() throws Exception {
        var entered = new CountDownLatch(1);
        var stopped = new CountDownLatch(1);
        var login = new LoginHttpClient((request, timeout, sink) -> {
            entered.countDown();
            try {
                new CountDownLatch(1).await(5, SECONDS);
            } finally {
                stopped.countDown();
            }
            return response(URL, KEY);
        });
        try (var service = new QrChallengeService(login, System::nanoTime, null)) {
            var task = service.issue();
            assertTrue(entered.await(3, SECONDS));
            service.close();
            service.close();
            assertTrue(stopped.await(2, SECONDS));
            assertCancelled(task);
            assertThrows(IllegalStateException.class, service::issue);
        }
    }

    @Test
    void unexpectedProviderErrorsAreSanitizedAndTheNextRequestCanSucceed() throws Exception {
        var calls = new AtomicInteger();
        var login = new LoginHttpClient((request, timeout, sink) -> {
            if (calls.incrementAndGet() == 1) throw new IllegalArgumentException(URL);
            return response(URL, KEY);
        });
        try (var service = new QrChallengeService(login, System::nanoTime, null)) {
            var error = assertThrows(ExecutionException.class,
                    () -> service.issue().code().toCompletableFuture().get(3, SECONDS));
            assertInstanceOf(LoginException.class, error.getCause());
            assertNull(error.getCause().getCause());
            assertFalse(error.toString().contains(KEY));
            assertNotNull(service.issue().code().toCompletableFuture().get(3, SECONDS));
        }
    }

    private static void assertCancelled(QrChallengeService.Request task) {
        var failure = assertThrows(ExecutionException.class,
                () -> task.code().toCompletableFuture().get(2, SECONDS));
        assertInstanceOf(CancellationException.class, failure.getCause());
    }
}
