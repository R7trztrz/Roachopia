package com.r7trztrz.roachopia.tools.login;

import com.r7trztrz.roachopia.bilibili.auth.session.QrChallengeService.Request;
import com.r7trztrz.roachopia.core.live.auth.LoginException;
import com.r7trztrz.roachopia.core.live.auth.LoginQrCode;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.image.ImageView;
import javafx.scene.layout.*;
import javafx.scene.shape.SVGPath;

import java.time.Duration;
import java.util.ResourceBundle;
import java.util.UUID;
import java.util.concurrent.CompletionException;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * FX-thread view of a single request. Keep only the rendered image and ID while visible,
 * never the completed stage or the decoded payload.
 *
 * @author Simon Tian
 */
final class LoginPane extends VBox implements AutoCloseable {
    private static final ResourceBundle STRINGS = ResourceBundle.getBundle(
            "com.r7trztrz.roachopia.tools.login.messages");
    private static final long COOLDOWN = Duration.ofSeconds(2).toNanos();
    private final Supplier<Request> issue;
    private final Function<UUID, Duration> remaining;
    private final LongSupplier nanoTime;
    private final Timeline timer = new Timeline(new KeyFrame(javafx.util.Duration.millis(200), e -> tick()));
    private final ImageView image = new ImageView();
    private final Label placeholder = label("", "placeholder");
    private final Label status = label("", "status");
    private final Label time = label("", "time");
    private final Label dimensions = label("", "reading");
    private final Label elapsed = label("", "reading");
    private final Label scale = label("", "reading");
    private final Label lifetime = label("", "reading");
    private final Button refresh = new Button();
    private UUID id;
    private long started;
    private long finished;
    private boolean pending;
    private boolean closed;

    LoginPane(Supplier<Request> issue, Function<UUID, Duration> remaining, LongSupplier nanoTime) {
        this.issue = issue;
        this.remaining = remaining;
        this.nanoTime = nanoTime;
        getStylesheets().add(LoginPane.class.getResource("login.css").toExternalForm());
        setPrefWidth(422);
        setAlignment(Pos.TOP_CENTER);
        setSpacing(14);
        var mark = new SVGPath();
        mark.setContent("M3 1 H10 V8 H3 Z M14 1 H21 V8 H14 Z M3 12 H10 V19 H3 Z "
                + "M14 12 H17 V15 H14 Z M18 16 H21 V19 H18 Z");
        mark.getStyleClass().add("mark");
        var header = row(mark, label(text("brand"), "brand"), spacer(), label(text("badge"), "badge"));
        var frame = new StackPane(image, placeholder);
        frame.getStyleClass().add("frame");
        frame.setPrefSize(QrRenderer.SIZE, QrRenderer.SIZE);
        frame.setMaxSize(QrRenderer.SIZE, QrRenderer.SIZE);
        frame.setMinSize(QrRenderer.SIZE, QrRenderer.SIZE);
        image.setSmooth(false);
        image.setId("qr");
        placeholder.setWrapText(true);
        placeholder.setMaxWidth(218);
        placeholder.setAlignment(Pos.CENTER);
        status.setId("status");
        time.setId("countdown");
        time.visibleProperty().bind(time.textProperty().isNotEmpty());
        var info = row(status, spacer(), time);
        info.setMaxWidth(256);
        refresh.setId("refresh");
        refresh.setMaxWidth(256);
        refresh.setOnAction(event -> request());
        var card = new VBox(10, label(text("title"), "title"), label(text("notice"), "muted"),
                frame, info, refresh);
        card.setAlignment(Pos.CENTER);
        card.getStyleClass().add("card");
        var details = new TitledPane(text("details"), new VBox(6,
                row(label(text("size"), "muted"), spacer(), dimensions, label(text("level"), "muted")),
                row(label(text("scale"), "muted"), spacer(), scale),
                row(label(text("latency"), "muted"), spacer(), elapsed),
                row(label(text("remaining"), "muted"), spacer(), lifetime)));
        details.setId("details");
        details.setAnimated(false);
        details.setExpanded(false);
        // The skin updates its preferred height after the expanded property changes.
        details.expandedProperty().addListener((obs, before, after) -> Platform.runLater(() -> {
            if (closed || getScene() == null || getScene().getWindow() == null) return;
            applyCss();
            layout();
            getScene().getWindow().sizeToScene();
        }));
        getChildren().addAll(header, card, details, label(text("privacy"), "muted"));
        timer.setCycleCount(Timeline.INDEFINITE);
    }

    static String text(String key) {
        return STRINGS.getString(key);
    }

    private static Label label(String value, String style) {
        var label = new Label(value);
        label.getStyleClass().add(style);
        return label;
    }

    private static Region spacer() {
        var spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        return spacer;
    }

    private static HBox row(javafx.scene.Node... nodes) {
        var row = new HBox(8, nodes);
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }

    void start() {
        timer.play();
        request();
    }

    private void request() {
        if (closed || pending) return;
        pending = true;
        clear(text("loading"));
        dimensions.setText("—");
        scale.setText("—");
        elapsed.setText("—");
        status.setText(text("requesting"));
        refresh.setDisable(true);
        refresh.setText(text("loading"));
        started = nanoTime.getAsLong();
        var task = issue.get();
        UUID handle = task.loginId();
        id = handle;
        task.code().whenComplete((code, error) ->
                Platform.runLater(() -> complete(handle, code, error)));
    }

    private void complete(UUID handle, LoginQrCode code, Throwable error) {
        if (closed || !handle.equals(id)) return;
        pending = false;
        finished = nanoTime.getAsLong();
        elapsed.setText(text("ms").formatted(Duration.ofNanos(finished - started).toMillis()));
        if (error != null) {
            if (error instanceof CompletionException) error = error.getCause();
            String reason = error instanceof LoginException login ? login.reason().name() : "PROTOCOL";
            clear(text("error." + reason));
            status.setText(text("failed"));
        } else if (remaining.apply(id).isZero()) {
            expire();
        } else {
            dimensions.setText("%1$d × %1$d".formatted(code.size()));
            scale.setText(QrRenderer.scale(code.size()) + "×");
            placeholder.setText("");
            image.setImage(QrRenderer.render(code));
            status.setText(text("ready"));
        }
        tick();
    }

    void tick() {
        if (closed || pending) return;
        long wait = COOLDOWN - (nanoTime.getAsLong() - finished);
        refresh.setDisable(wait > 0);
        refresh.setText(wait > 0 ? text("cooldown").formatted(1 + (wait - 1) / 1_000_000_000) : text("refresh"));
        if (image.getImage() == null) return;
        var duration = remaining.apply(id);
        if (duration.isZero() || duration.isNegative()) {
            expire();
            return;
        }
        long seconds = duration.plusNanos(999_999_999).toSeconds();
        time.setText("%02d:%02d".formatted(seconds / 60, seconds % 60));
        lifetime.setText(text("seconds").formatted(seconds));
    }

    private void expire() {
        clear(text("expiredHint"));
        status.setText(text("expired"));
    }

    private void clear(String message) {
        image.setImage(null);
        placeholder.setText(message);
        time.setText("");
        lifetime.setText("—");
    }

    @Override
    public void close() {
        closed = true;
        timer.stop();
        id = null;
        refresh.setDisable(true);
        clear("");
    }
}
