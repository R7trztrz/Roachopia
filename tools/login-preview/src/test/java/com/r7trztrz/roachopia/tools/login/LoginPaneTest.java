package com.r7trztrz.roachopia.tools.login;

import com.r7trztrz.roachopia.bilibili.BilibiliRuntime;
import com.r7trztrz.roachopia.core.live.ConnectionState;
import com.r7trztrz.roachopia.core.live.LiveConnectionException;
import com.r7trztrz.roachopia.bilibili.auth.room.*;
import com.r7trztrz.roachopia.core.live.LiveRoomStatus;
import com.r7trztrz.roachopia.core.live.auth.*;

import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.image.ImageView;
import javafx.stage.Stage;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.FutureTask;

import static com.r7trztrz.roachopia.core.live.auth.LoginState.*;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Run the real view with a simulated monotonic clock and synthetic profile and QR data.
 *
 * @author Simon Tian
 */
@EnabledIfSystemProperty(named = "roachopia.uiTests", matches = "true")
class LoginPaneTest implements LoginPane.Actions {
    private Stage rooms;
    private LiveWindow live;
    private BilibiliRuntime runtime;
    private int cancelled;
    private CompletableFuture<RoomOwnershipResult> query;
    @Override public CompletableFuture<RoomOwnershipResult> verifyRoom(String input) {
        assertEquals("3574161", input);
        query = new CompletableFuture<>();
        return query;
    }
    @Override public CompletableFuture<RoomVerificationDiagnostics> roomDiagnostics() {
        return CompletableFuture.completedFuture(new RoomVerificationDiagnostics(0, 0, 0, 0, 0, 0, 0, Duration.ZERO));
    }
    @Override public void cancelRoom() { cancelled++; }
    private boolean refreshed;
    private Stage simulation;
    private UUID id;
    private long now;
    private LoginPane pane;
    private Stage stage;
    private ImageView image;
    private Button button;
    private double original;

    @Override public void openLive() {}

    @Override public void request(boolean replace) {
        id = UUID.randomUUID();
        pane.changed(id, LoginSnapshot.of(GENERATING_QR));
    }

    @Override public void stop(boolean logout) { pane.changed(id, LoginSnapshot.of(LOGGED_OUT)); }
    @Override public void diagnostics(UUID id) {}
    @Override public void validate(boolean refresh) { refreshed = refresh; }
    @Override public void interval(int seconds) { assertTrue(seconds >= 60); }
    @Override public Duration remaining(UUID id) { return Duration.ofSeconds(180).minusNanos(now); }

    private static void fx(Runnable check) throws Exception {
        var task = new FutureTask<>(check, null);
        Platform.runLater(task);
        task.get(8, SECONDS);
    }

    private String label(String selector) {
        return ((Label) pane.lookup(selector)).getText();
    }

    @Test
    void exercisesRefreshExpiryScanPrivacyAndLogout() throws Exception {
        var fixture = QrRendererTest.fixture();
        Platform.startup(() -> Platform.setImplicitExit(false));
        try {
            fx(() -> {
                stage = new Stage();
                pane = new LoginPane(this, () -> now);
                stage.setScene(new Scene(pane));
                stage.setResizable(false);
                stage.show();
                pane.start();
                image = (ImageView) pane.lookup("#qr");
                button = (Button) pane.lookup("#refresh");
                assertTrue(button.isDisabled());
                assertNull(image.getImage());
                pane.changed(id, LoginSnapshot.of(WAITING_FOR_SCAN));
                pane.showCode(id, fixture);
                assertNotNull(image.getImage());
                assertEquals("03:00", label("#countdown"));
                assertTrue(button.isDisabled());
                original = pane.getHeight();
                ((TitledPane) pane.lookup("#details")).setExpanded(true);
            });
            fx(() -> {
                pane.applyCss();
                pane.layout();
                assertEquals(256, image.getBoundsInLocal().getWidth());
                assertTrue(pane.getHeight() > original);
                ((TitledPane) pane.lookup("#details")).setExpanded(false);
            });
            fx(() -> {
                assertEquals(original, pane.getHeight(), 1);
                now = SECONDS.toNanos(2);
                pane.tick();
                assertFalse(button.isDisabled());
                pane.changed(id, LoginSnapshot.of(WAITING_FOR_CONFIRMATION));
                assertNull(image.getImage());
                pane.changed(id, LoginSnapshot.of(WAITING_FOR_SCAN));
                pane.showCode(id, fixture);
                assertNotNull(image.getImage());
                now = SECONDS.toNanos(180);
                pane.tick();
                assertNull(image.getImage());
                pane.changed(id, LoginSnapshot.of(QR_EXPIRED));
                assertEquals(LoginPane.text("state.QR_EXPIRED"), label("#status"));
                UUID previous = id;
                button.fire();
                assertNotEquals(previous, id);
                pane.changed(previous, LoginSnapshot.of(WAITING_FOR_SCAN));
                pane.showCode(previous, fixture);
                assertNull(image.getImage());
                pane.changed(id, LoginSnapshot.failed(LoginException.Reason.NETWORK));
                assertEquals(LoginPane.text("state.FAILED"), label("#status"));
                now = 0;
                request(false);
                pane.changed(id, LoginSnapshot.of(VERIFYING));
                ((Button) pane.lookup("#cancel")).fire();
                assertEquals(LoginPane.text("state.LOGGED_OUT"), label("#status"));
                button.fire();
                var account = new LoginIdentity("42", Optional.empty(), Optional.empty(), Optional.empty());
                pane.changed(id, LoginSnapshot.loggedIn(account));
                assertFalse(label("#uid").contains("42"));
                var check = (Button) pane.lookup("#validate");
                assertTrue(check.isVisible());
                check.fire();
                assertFalse(refreshed);
                ((Button) pane.lookup("#reload")).fire();
                assertTrue(refreshed);
                var stamp = java.time.Instant.now();
                pane.session(new SessionDiagnostics(id, SessionHealth.CHECKING, stamp, Duration.ZERO, stamp,
                        Optional.empty(), Duration.ZERO, 1, 0, 0, 1, 0, 0, 0, Optional.empty(), 0, Duration.ofMinutes(10)));
                assertTrue(check.isDisabled());
                pane.session(new SessionDiagnostics(id, SessionHealth.DEGRADED, stamp, Duration.ZERO, stamp,
                        Optional.of(stamp.plusSeconds(60)), Duration.ZERO, 1, 0, 0, 1, 1, 1, 0,
                        Optional.of(SessionValidationResult.NETWORK), 0, Duration.ofMinutes(10)));
                assertFalse(check.isDisabled());
                assertEquals(LoginPane.text("health.DEGRADED"), label("#status"));
                var privacy = (CheckBox) pane.lookup("#private");
                privacy.fire();
                assertEquals(LoginPane.text("fallback"), label("#nickname"));
                assertTrue(label("#uid").contains("42"));
                pane.updateAccount(id, new LoginIdentity("42", Optional.of("fixture"),
                        Optional.empty(), Optional.of("3574161")));
                assertTrue(label("#room").contains("3574161"));
                ((Button) pane.lookup("#roomCheck")).fire();
                rooms = (Stage) javafx.stage.Window.getWindows().stream()
                        .filter(w -> w.getScene().lookup("#verifyRoom") != null).findFirst().orElseThrow();
                var form = rooms.getScene();
                assertEquals("3574161", ((TextField) form.lookup("#roomInput")).getText());
                ((Button) form.lookup("#verifyRoom")).fire();
                query.complete(new RoomOwnershipResult(id, 3574161, LiveRoomStatus.LIVE, RoomOwnership.UNKNOWN));
            });
            fx(() -> {
                var form = rooms.getScene();
                assertEquals(LoginPane.text("room.deny"), ((Label) form.lookup("#production")).getText());
                assertEquals(LoginPane.text("room.allow"), ((Label) form.lookup("#development")).getText());
                assertEquals("3574161", ((Label) form.lookup("#canonicalRoom")).getText());
                ((CheckBox) pane.lookup("#private")).fire();
                assertFalse(((Label) form.lookup("#canonicalRoom")).getText().contains("3574161"));
                assertEquals("", ((TextField) form.lookup("#roomInput")).getText());
                assertTrue(form.lookup("#roomMasked").isVisible());
                ((Button) form.lookup("#verifyRoom")).fire();
                assertFalse(label("#room").contains("3574161"));
                assertFalse(label("#nickname").contains("fixture"));
                button.fire();
                assertEquals("", label("#uid"));
                assertFalse(rooms.isShowing());
                assertEquals(1, cancelled);
                query.complete(new RoomOwnershipResult(id, 3574161, LiveRoomStatus.LIVE, RoomOwnership.OWNED));
                simulation = new Stage();
                new SessionLab().show(simulation, stage);
                pane.close();
                pane.showCode(id, fixture);
                assertNull(image.getImage());
            });
            fx(() -> {
                var root = simulation.getScene().getRoot();
                var scenarios = (javafx.scene.control.ComboBox<?>) root.lookup("#scenario");
                assertTrue(scenarios.getItems().size() >= 5);
                scenarios.getSelectionModel().select(3);
                ((Button) root.lookup("#labCheck")).fire();
            });
            long timeout = System.nanoTime() + SECONDS.toNanos(4);
            var done = new java.util.concurrent.atomic.AtomicBoolean();
            while (!done.get() && System.nanoTime() < timeout) {
                fx(() -> done.set(simulation.getScene().lookup("#labCheck").isDisabled()));
                if (!done.get()) Thread.sleep(20);
            }
            assertTrue(done.get());
            fx(() -> {
                runtime = new BilibiliRuntime();
                live = new LiveWindow(runtime, new LoginPreview(), () -> {});
                live.show();
                var scene = live.getScene();
                var room = (TextField) scene.lookup("#liveRoom");
                var join = (SplitMenuButton) scene.lookup("#liveConnect");
                room.setText("invalid");
                join.fire();
                assertEquals(LoginPane.text("room.invalid"), ((Label) scene.lookup("#liveError")).getText());
                room.setText("3574161");
                join.getItems().get(1).fire();
                assertEquals(LoginPane.text("switch.login"), join.getText());
                assertEquals(ConnectionState.DISCONNECTED, runtime.client().state());
                var controls = (ConnectionBar) join.getParent();
                controls.update(ConnectionState.CONNECTED, false, null);
                assertTrue(scene.lookup("#liveSwitch").isVisible());
                assertTrue(scene.lookup("#liveDisconnect").isVisible());
                controls.update(ConnectionState.RECONNECTING, true, null);
                assertTrue(scene.lookup("#liveRetry").isVisible());
                assertFalse(scene.lookup("#liveSwitch").isVisible());
                controls.update(ConnectionState.FAILED, false, LiveConnectionException.Reason.LOGIN_EXPIRED);
                assertTrue(scene.lookup("#liveRelogin").isVisible());
                assertTrue(scene.lookup("#liveGuest").isVisible());
                assertFalse(scene.lookup("#liveRetry").isVisible());
                assertFalse(join.isVisible());
                assertTrue(scene.lookup("#liveEvents").getBoundsInLocal().getHeight() > 100);
            });
        } finally {
            fx(() -> {
                if (live != null) live.close();
                if (runtime != null) runtime.close();
                if (simulation != null) simulation.hide();
                if (pane != null) pane.close();
                if (stage != null) stage.hide();
            });
            Platform.exit();
        }
    }
}
