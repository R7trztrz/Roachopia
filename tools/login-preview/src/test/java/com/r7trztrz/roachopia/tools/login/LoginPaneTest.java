package com.r7trztrz.roachopia.tools.login;

import com.r7trztrz.roachopia.bilibili.auth.session.QrChallengeService.Request;
import com.r7trztrz.roachopia.core.live.auth.LoginException;
import com.r7trztrz.roachopia.core.live.auth.LoginQrCode;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TitledPane;
import javafx.scene.image.ImageView;
import javafx.stage.Stage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.FutureTask;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Exercise the real preview view with controlled completions, a simulated clock and no network.
 *
 * @author Simon Tian
 */
@EnabledIfSystemProperty(named = "roachopia.uiTests", matches = "true")
class LoginPaneTest {
    private final AtomicReference<CompletableFuture<LoginQrCode>> pending = new AtomicReference<>();
    private final AtomicLong clock = new AtomicLong();
    private LoginPane pane;
    private Stage stage;
    private ImageView image;
    private Button button;
    private double collapsedHeight;

    private static void fx(Runnable check) throws Exception {
        var task = new FutureTask<>(check, null);
        Platform.runLater(task);
        task.get(8, SECONDS);
    }

    @Test
    void exercisesRefreshExpiryAndClosingDuringARequest() throws Exception {
        var fixture = QrRendererTest.fixture();
        Platform.startup(() -> Platform.setImplicitExit(false));
        try {
            fx(() -> {
                stage = new Stage();
                pane = new LoginPane(() -> {
                    var next = new CompletableFuture<LoginQrCode>();
                    pending.set(next);
                    return new Request(UUID.randomUUID(), next);
                }, id -> Duration.ofSeconds(180).minusNanos(clock.get()), clock::get);
                stage.setScene(new Scene(pane));
                stage.setResizable(false);
                stage.show();
                pane.start();
                image = (ImageView) pane.lookup("#qr");
                button = (Button) pane.lookup("#refresh");
                assertTrue(button.isDisabled());
                assertNull(image.getImage());
            });
            pending.get().complete(fixture);
            fx(() -> {
                assertNotNull(image.getImage());
                assertEquals("03:00", ((Label) pane.lookup("#countdown")).getText());
                assertTrue(button.isDisabled());
                collapsedHeight = pane.getHeight();
                ((TitledPane) pane.lookup("#details")).setExpanded(true);
            });
            fx(() -> {
                pane.applyCss();
                pane.layout();
                assertEquals(256, image.getBoundsInLocal().getWidth());
                assertTrue(pane.getHeight() > collapsedHeight, () -> "Collapsed " + collapsedHeight
                        + ", expanded " + pane.getHeight() + ", preferred " + pane.prefHeight(pane.getWidth()));
                assertTrue(pane.getHeight() >= pane.prefHeight(pane.getWidth()) - 1);
                ((TitledPane) pane.lookup("#details")).setExpanded(false);
            });
            fx(() -> {
                assertEquals(collapsedHeight, pane.getHeight(), 1);
                clock.set(SECONDS.toNanos(2));
                pane.tick();
                assertFalse(button.isDisabled());
                clock.set(SECONDS.toNanos(180));
                pane.tick();
                assertNull(image.getImage());
                assertEquals(LoginPane.text("expired"), ((Label) pane.lookup("#status")).getText());
                var old = pending.get();
                button.fire();
                assertNotSame(old, pending.get());
                assertTrue(button.isDisabled());
            });
            pending.get().completeExceptionally(new LoginException(LoginException.Reason.NETWORK));
            fx(() -> {
                assertEquals(LoginPane.text("failed"), ((Label) pane.lookup("#status")).getText());
                clock.addAndGet(SECONDS.toNanos(2));
                pane.tick();
                button.fire();
                pane.close();
            });
            pending.get().complete(fixture);
            fx(() -> assertNull(image.getImage()));
        } finally {
            fx(() -> {
                if (pane != null) pane.close();
                if (stage != null) stage.hide();
            });
            Platform.exit();
        }
    }
}
