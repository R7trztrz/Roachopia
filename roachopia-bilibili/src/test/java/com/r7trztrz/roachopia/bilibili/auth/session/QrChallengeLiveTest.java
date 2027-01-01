package com.r7trztrz.roachopia.bilibili.auth.session;

import com.r7trztrz.roachopia.bilibili.http.BilibiliHttpClient;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.util.concurrent.atomic.AtomicReference;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Explicit one-shot check of issuance only. Compare in memory without printing either URL,
 * requesting a scan, polling the platform or storing a QR image.
 *
 * @author Simon Tian
 */
@EnabledIfSystemProperty(named = "roachopia.test.issueQr", matches = "true")
class QrChallengeLiveTest {
    @Test
    @Timeout(30)
    void roundTripsIssuedMatrix() throws Exception {
        var expected = new AtomicReference<String>();
        var http = new BilibiliHttpClient();
        var login = new LoginHttpClient((request, timeout, sink) -> {
            assertTrue(LoginEndpoint.GENERATE.uri.equals(request.uri()));
            var response = http.loginGet(request, timeout, sink);
            expected.set(response.path("data").path("url").textValue());
            return response;
        });
        try (var service = new QrChallengeService(login, System::nanoTime, null)) {
            var request = service.issue();
            var matrix = request.code().toCompletableFuture().get(20, SECONDS);
            assertTrue(QrCodeEncoderTest.decode(matrix).equals(expected.getAndSet(null)), "QR round-trip failed");
            assertTrue(service.remaining(request.loginId()).toMillis() > 0);
            service.cancel(request.loginId());
            assertTrue(service.remaining(request.loginId()).isZero());
            assertEquals(1, login.diagnostics().requests());
            System.out.printf("LIVE_QR modules=%d level=M roundTrip=true cancelled=true%n", matrix.size());
        } finally {
            expected.set(null);
        }
    }
}
