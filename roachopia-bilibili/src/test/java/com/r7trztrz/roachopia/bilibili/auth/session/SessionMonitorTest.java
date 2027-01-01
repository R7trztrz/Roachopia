package com.r7trztrz.roachopia.bilibili.auth.session;

import com.r7trztrz.roachopia.core.live.auth.*;
import org.junit.jupiter.api.*;

import java.time.*;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

import static com.r7trztrz.roachopia.core.live.auth.SessionValidationResult.*;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Accelerated clock tests run actual single-thread queues without ten-minute sleeps.
 *
 * @author Simon Tian
 */
@Timeout(12)
class SessionMonitorTest implements SessionMonitor.Observer {
    private final ScheduledThreadPoolExecutor serial = new ScheduledThreadPoolExecutor(1);
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final AtomicLong wallSeconds = new AtomicLong();
    private final AtomicLong ticks = new AtomicLong();
    private final BlockingQueue<SessionValidationResult> replies = new LinkedBlockingQueue<>();
    private final BlockingQueue<Duration> budgets = new LinkedBlockingQueue<>();
    private final BlockingQueue<SessionValidationResult> finished = new LinkedBlockingQueue<>();
    private final AtomicInteger starts = new AtomicInteger();
    private volatile boolean refresh;
    private final LoginIdentity account = new LoginIdentity("42", Optional.empty(), Optional.empty(), Optional.empty());
    private SessionMonitor monitor;

    @BeforeEach void setup() {
        serial.setRemoveOnCancelPolicy(true);
        Clock wall = new Clock() {
            @Override public ZoneId getZone() { return ZoneOffset.UTC; }
            @Override public Clock withZone(ZoneId zone) { return this; }
            @Override public Instant instant() { return Instant.ofEpochSecond(wallSeconds.get()); }
        };
        monitor = new SessionMonitor(UUID.randomUUID(), serial, worker, SessionValidationPolicy.real(Duration.ofMinutes(10)),
                Duration.ofMillis(30), timeout -> {
                    budgets.add(timeout);
                    var result = replies.take();
                    return result == VALID ? SessionMonitor.Reply.success(account) : SessionMonitor.Reply.failure(result);
                }, this, wall, ticks::get);
    }

    @Override public void checking() { starts.incrementAndGet(); }

    @Override public void completed(SessionMonitor.Reply reply, boolean refreshProfile) {
        refresh = refreshProfile;
        finished.add(reply.result());
    }

    private <T> T onSerial(Callable<T> op) throws Exception { return serial.submit(op).get(2, SECONDS); }
    private SessionDiagnostics stats() throws Exception { return onSerial(monitor::snapshot); }

    @Test void aMissedPulseCannotLeaveAnOverdueIdentityUsable() throws Exception {
        assertTrue(onSerial(monitor::current));
        wallSeconds.set(600);
        assertFalse(onSerial(monitor::current));
        replies.add(VALID);
        onSerial(() -> monitor.validate(false)).toCompletableFuture().get(2, SECONDS);
        assertTrue(onSerial(monitor::current));
        ticks.set(SECONDS.toNanos(601));
        assertFalse(onSerial(monitor::current));
    }

    private void advance(int seconds) throws Exception {
        wallSeconds.addAndGet(seconds);
        ticks.addAndGet(SECONDS.toNanos(seconds));
        serial.submit(monitor::pulse).get(2, SECONDS);
    }

    private void outcome(SessionValidationResult result) throws Exception {
        replies.add(result);
        assertEquals(result, finished.poll(2, SECONDS));
    }

    @AfterEach void stop() throws Exception {
        serial.submit(monitor::close).get(2, SECONDS);
        worker.shutdownNow();
        serial.shutdownNow();
    }

    @Test void sleepAndRepeatedManualRequestsShareOneRound() throws Exception {
        assertEquals(1, stats().successes());
        advance(599);
        assertEquals(0, starts.get());
        wallSeconds.addAndGet(3600);
        advance(0);
        assertEquals(Duration.ofSeconds(12), budgets.poll(2, SECONDS));
        var first = onSerial(() -> monitor.validate(false));
        var second = onSerial(() -> monitor.validate(true));
        assertEquals(SessionHealth.CHECKING, stats().health());
        outcome(VALID);
        assertEquals(VALID, first.toCompletableFuture().get(2, SECONDS));
        assertEquals(VALID, second.toCompletableFuture().get(2, SECONDS));
        assertTrue(refresh);
        assertEquals(1, starts.get());
        assertEquals(1, stats().automaticRequests());
        assertEquals(2, stats().mergedRequests());
        assertEquals(2, stats().manualRequests());
        assertEquals(Instant.ofEpochSecond(4799), stats().nextCheck().orElseThrow());
    }

    @Test void exponentialRetriesStopAtTheRoundDeadline() throws Exception {
        onSerial(() -> monitor.validate(false));
        for (int delay : new int[]{2, 4, 8}) {
            assertEquals(Duration.ofSeconds(12), budgets.poll(2, SECONDS));
            replies.add(NETWORK);
            long until = System.nanoTime() + SECONDS.toNanos(2);
            long expected = Integer.numberOfTrailingZeros(delay);
            while (stats().retries() < expected && System.nanoTime() < until) Thread.sleep(2);
            advance(delay);
        }
        assertEquals(Duration.ofSeconds(12), budgets.poll(2, SECONDS));
        advance(16);
        assertEquals(TIMEOUT, finished.poll(2, SECONDS));
        assertEquals(3, stats().retries());
        assertEquals(Duration.ofSeconds(30), stats().lastDuration());
        assertEquals(SessionHealth.DEGRADED, stats().health());
    }

    @Test void degradedRoundsBackOffThenResumeNormalInterval() throws Exception {
        int delay = 600;
        for (int next : new int[]{60, 120, 300, 600, 600}) {
            advance(delay);
            outcome(ACCESS_DENIED);
            assertEquals(SessionHealth.DEGRADED, stats().health());
            assertEquals(wallSeconds.get() + next, stats().nextCheck().orElseThrow().getEpochSecond());
            delay = next;
        }
        advance(delay);
        outcome(VALID);
        assertEquals(0, stats().consecutiveFailures());
        assertEquals(5, stats().failures());
        assertEquals(SessionHealth.HEALTHY, stats().health());
        assertEquals(wallSeconds.get() + 600, stats().nextCheck().orElseThrow().getEpochSecond());
    }

    @Test void eightHoursDoNotAccumulateTimersAndExpiryIsTerminal() throws Exception {
        for (int i = 0; i < 48; i++) {
            advance(600);
            outcome(VALID);
            assertTrue(serial.getQueue().size() <= 1);
        }
        assertEquals(Duration.ofHours(8), stats().uptime());
        assertEquals(49, stats().successes());
        advance(600);
        outcome(IDENTITY_MISMATCH);
        advance(3600);
        assertEquals(49, starts.get());
        assertTrue(stats().nextCheck().isEmpty());
        assertEquals(1, stats().expirations());
    }
}
