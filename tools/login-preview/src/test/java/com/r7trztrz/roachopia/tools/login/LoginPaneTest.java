package com.r7trztrz.roachopia.tools.login;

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
    private UUID id;
    private long now;
    private LoginPane pane;
    private Stage stage;
    private ImageView image;
    private Button button;
    private double original;

    @Override public void request(boolean replace) {
        id = UUID.randomUUID();
        pane.changed(id, LoginSnapshot.of(GENERATING_QR));
    }

    @Override public void stop(boolean logout) { pane.changed(id, LoginSnapshot.of(LOGGED_OUT)); }
    @Override public void diagnostics(UUID id) {}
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
                var privacy = (CheckBox) pane.lookup("#private");
                privacy.fire();
                assertEquals(LoginPane.text("fallback"), label("#nickname"));
                assertTrue(label("#uid").contains("42"));
                pane.updateAccount(id, new LoginIdentity("42", Optional.of("fixture"),
                        Optional.empty(), Optional.of("3574161")));
                assertTrue(label("#room").contains("3574161"));
                privacy.fire();
                assertFalse(label("#room").contains("3574161"));
                assertFalse(label("#nickname").contains("fixture"));
                button.fire();
                assertEquals("", label("#uid"));
                pane.close();
                pane.showCode(id, fixture);
                assertNull(image.getImage());
            });
        } finally {
            fx(() -> {
                if (pane != null) pane.close();
                if (stage != null) stage.hide();
            });
            Platform.exit();
        }
    }
}
