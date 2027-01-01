package com.r7trztrz.roachopia.core.live.auth;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.net.URI;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Exercises public login invariants without a provider, display or account.
 *
 * @author Simon Tian
 */
class LoginContractTest {
    private static final LoginIdentity ACCOUNT = new LoginIdentity(" 42 ", Optional.of(" Player "),
            Optional.of(URI.create("https://images.example.org/photo.png")), Optional.of(" 77 "));

    @Test
    void publicProfileMayOmitRoomAndAvatarAndDoesNotPrintAccountDetails() {
        assertEquals("42", ACCOUNT.userId());
        assertEquals("Player", ACCOUNT.nickname().orElseThrow());
        assertEquals("77", ACCOUNT.roomId().orElseThrow());
        var minimal = new LoginIdentity("user-1", Optional.of("Player"), Optional.empty(), Optional.empty());
        assertTrue(minimal.avatar().isEmpty());
        assertTrue(new LoginIdentity("42", Optional.of("  "), Optional.empty(), Optional.empty()).nickname().isEmpty());
        assertTrue(minimal.roomId().isEmpty());
        var snapshot = LoginSnapshot.loggedIn(ACCOUNT);
        assertEquals(ACCOUNT, snapshot.identity().orElseThrow());
        for (String value : new String[]{"42", "Player", "images.example.org", "77"}) {
            assertFalse(snapshot.toString().contains(value));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "0", "1 2", "a\nb"})
    void rejectsUnusableIdentifiers(String id) {
        assertThrows(IllegalArgumentException.class, () ->
                new LoginIdentity(id, Optional.of("Player"), Optional.empty(), Optional.empty()));
        assertThrows(IllegalArgumentException.class, () ->
                new LoginIdentity("user", Optional.of("Player"), Optional.empty(), Optional.of(id)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"http://example.org/a", "/a", "file:///a", "https://user@example.org/a",
            "https://example.org/a?token=test", "https://example.org/a#fragment"})
    void rejectsNonPublicAvatarForms(String address) {
        var failure = assertThrows(IllegalArgumentException.class, () ->
                new LoginIdentity("42", Optional.of("Player"), Optional.of(URI.create(address)), Optional.empty()));
        assertFalse(failure.getMessage().contains(address));
    }

    @ParameterizedTest
    @EnumSource(LoginState.class)
    void onlyVerifiedAccountsAndFailuresCarryTheirRespectiveDetails(LoginState state) {
        var network = LoginException.Reason.NETWORK;
        if (state == LoginState.LOGGED_IN || state == LoginState.FAILED) {
            assertThrows(IllegalArgumentException.class, () -> LoginSnapshot.of(state));
        } else {
            assertEquals(state, LoginSnapshot.of(state).state());
        }
        if (state != LoginState.LOGGED_IN) {
            assertThrows(IllegalArgumentException.class, () ->
                    new LoginSnapshot(state, Optional.of(ACCOUNT), Optional.empty()));
        }
        if (state != LoginState.FAILED) {
            assertThrows(IllegalArgumentException.class, () ->
                    new LoginSnapshot(state, Optional.empty(), Optional.of(network)));
        }
        assertThrows(IllegalArgumentException.class, () ->
                new LoginSnapshot(state, Optional.of(ACCOUNT), Optional.of(network)));
    }

    @Test
    void expirationIsDistinctFromNetworkFailure() {
        var expired = new LoginException(LoginException.Reason.QR_EXPIRED);
        assertEquals("QR_EXPIRED", expired.getMessage());
        assertThrows(IllegalStateException.class, () -> expired.initCause(new Exception("private")));
        assertThrows(IllegalArgumentException.class, () -> LoginSnapshot.failed(expired.reason()));
        var failed = LoginSnapshot.failed(LoginException.Reason.NETWORK);
        assertEquals(LoginException.Reason.NETWORK, failed.failure().orElseThrow());
    }

    @Test
    void qrMatrixCopiesInputAndChecksEachCoordinateBeforeIndexing() {
        boolean[] modules = new boolean[21 * 21];
        modules[21] = true;
        var qr = new LoginQrCode(21, modules);
        modules[21] = false;
        assertTrue(qr.isBlack(0, 1));
        assertFalse(qr.isBlack(1, 0));
        assertEquals(21, qr.size());
        assertEquals("LoginQrCode[redacted]", qr.toString());
        assertThrows(IndexOutOfBoundsException.class, () -> qr.isBlack(21, 0));
        assertThrows(IndexOutOfBoundsException.class, () -> qr.isBlack(-1, 1));
        assertThrows(IndexOutOfBoundsException.class, () -> qr.isBlack(0, 21));
        assertThrows(IndexOutOfBoundsException.class, () -> qr.isBlack(1, -1));
    }

    @Test
    void acceptsStandardModuleDimensionsOnly() {
        for (int n = 21; n <= 177; n += 4) {
            assertEquals(n, new LoginQrCode(n, new boolean[n * n]).size());
        }
        assertThrows(IllegalArgumentException.class, () -> new LoginQrCode(21, new boolean[440]));
        assertThrows(IllegalArgumentException.class, () -> new LoginQrCode(22, new boolean[484]));
        assertThrows(IllegalArgumentException.class, () -> new LoginQrCode(181, new boolean[181 * 181]));
        assertThrows(IllegalArgumentException.class, () -> new LoginQrCode(Integer.MAX_VALUE, new boolean[1]));
    }
}
