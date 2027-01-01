package com.r7trztrz.roachopia.tools.login;

import com.r7trztrz.roachopia.bilibili.auth.session.SessionMonitor;
import com.r7trztrz.roachopia.bilibili.auth.session.SessionValidationPolicy;
import com.r7trztrz.roachopia.core.live.auth.*;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.Stage;
import javafx.stage.Window;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.*;

import static com.r7trztrz.roachopia.core.live.auth.SessionValidationResult.*;
import static com.r7trztrz.roachopia.tools.login.LoginPane.text;

/**
 * Isolated fixture. No real login, HTTP client or account references enter this window.
 * It exercises the same timing and failure policy as a real session.
 *
 * @author Simon Tian
 */
final class SessionLab implements AutoCloseable, SessionMonitor.Observer {
    private final ScheduledThreadPoolExecutor serial = new ScheduledThreadPoolExecutor(1);
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Timeline timer = new Timeline(new KeyFrame(javafx.util.Duration.millis(300), e -> update()));
    private final Label health = new Label();
    private final Label report = new Label();
    private final Button check = new Button(text("validate"));
    private final ComboBox<Integer> seconds = new ComboBox<>();
    private final ComboBox<String> scenario = new ComboBox<>();
    private final SessionValidationResult[] cases = {VALID, NETWORK, TIMEOUT, SIGNED_OUT, IDENTITY_MISMATCH,
            ACCESS_DENIED, RATE_LIMITED, PROTOCOL, CREDENTIALS_MISSING};
    private volatile SessionValidationResult outcome = VALID;
    private SessionMonitor monitor;
    private boolean closed;

    void show(Stage stage, Window owner) {
        if (owner != null) stage.initOwner(owner);
        serial.setRemoveOnCancelPolicy(true);
        serial.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
        var title = new Label(text("lab"));
        title.getStyleClass().add("title");
        var notice = new Label(text("lab.notice"));
        notice.getStyleClass().add("muted");
        health.getStyleClass().add("badge");
        health.setId("labHealth");
        report.getStyleClass().add("metrics");
        for (var value : cases) scenario.getItems().add(text("result." + value));
        scenario.setId("scenario");
        scenario.getSelectionModel().selectFirst();
        scenario.setOnAction(e -> {
            int selected = scenario.getSelectionModel().getSelectedIndex();
            if (selected >= 0) outcome = cases[selected];
        });
        seconds.getItems().addAll(5, 10, 30, 60, 600);
        seconds.getSelectionModel().selectFirst();
        seconds.setOnAction(e -> {
            var delay = Duration.ofSeconds(seconds.getValue());
            serial.execute(() -> monitor.interval(new SessionValidationPolicy(delay)));
        });
        var options = new HBox(10, scenario, new Label(text("interval")), seconds);
        options.setAlignment(Pos.CENTER);
        var restart = new Button(text("lab.reset"));
        restart.setId("reset");
        restart.getStyleClass().add("secondary");
        restart.setOnAction(e -> reset());
        check.setId("labCheck");
        check.setOnAction(e -> serial.execute(() -> monitor.validate(false)));
        var buttons = new HBox(10, check, restart);
        buttons.setAlignment(Pos.CENTER);
        var card = new VBox(14, health, options, buttons, report);
        card.setAlignment(Pos.CENTER);
        card.getStyleClass().add("card");
        var root = new VBox(14, title, notice, card);
        root.setAlignment(Pos.CENTER);
        root.setPrefWidth(414);
        root.getStylesheets().add(SessionLab.class.getResource("login.css").toExternalForm());
        stage.setScene(new Scene(root));
        stage.setTitle(text("lab"));
        stage.setOnHidden(event -> close());
        stage.setResizable(false);
        report.setMinHeight(216);
        reset();
        timer.setCycleCount(Timeline.INDEFINITE);
        timer.play();
        stage.show();
    }

    private void reset() {
        var interval = Duration.ofSeconds(seconds.getValue());
        scenario.getSelectionModel().selectFirst();
        outcome = VALID;
        serial.execute(() -> {
            if (monitor != null) monitor.close();
            monitor = new SessionMonitor(UUID.randomUUID(), serial, worker, new SessionValidationPolicy(interval),
                    Duration.ZERO, timeout -> {
                        var result = outcome;
                        return result == VALID ? SessionMonitor.Reply.success(new LoginIdentity("simulation",
                                Optional.empty(), Optional.empty(), Optional.empty())) : SessionMonitor.Reply.failure(result);
                    }, this);
            render();
        });
    }

    @Override public void checking() { render(); }
    @Override public void completed(SessionMonitor.Reply reply, boolean profile) { render(); }

    private void update() {
        if (!closed) serial.execute(this::render);
    }

    private void render() {
        var data = monitor.snapshot();
        Platform.runLater(() -> {
            if (closed) return;
            health.setText(text("health." + data.health()) + "   " + SessionReadout.countdown(data));
            check.setDisable(data.health() == SessionHealth.EXPIRED);
            report.setText(SessionReadout.report(data));
        });
    }

    @Override public void close() {
        if (closed) return;
        closed = true;
        timer.stop();
        serial.execute(() -> {
            if (monitor != null) monitor.close();
            worker.shutdownNow();
            serial.shutdown();
        });
    }
}
