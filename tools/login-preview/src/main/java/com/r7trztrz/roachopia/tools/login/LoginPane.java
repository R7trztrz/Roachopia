package com.r7trztrz.roachopia.tools.login;

import com.r7trztrz.roachopia.bilibili.auth.room.RoomOwnershipResult;
import com.r7trztrz.roachopia.bilibili.auth.room.RoomVerificationDiagnostics;
import com.r7trztrz.roachopia.bilibili.auth.session.LoginDiagnostics;
import com.r7trztrz.roachopia.core.live.auth.*;

import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.image.ImageView;
import javafx.scene.layout.*;
import javafx.scene.shape.SVGPath;
import javafx.stage.Stage;

import java.time.Duration;
import java.util.ResourceBundle;
import java.util.UUID;
import java.util.concurrent.CompletionStage;
import java.util.function.LongSupplier;

import static com.r7trztrz.roachopia.core.live.auth.LoginState.*;

/**
 * FX-thread view. Discard the displayed QR when leaving the scan state and reject
 * delayed results from previous attempts, even if they arrive after a refresh.
 *
 * @author Simon Tian
 */
final class LoginPane extends VBox implements AutoCloseable {
    private static final ResourceBundle STRINGS = ResourceBundle.getBundle(
            "com.r7trztrz.roachopia.tools.login.messages");
    private static final long COOLDOWN = Duration.ofSeconds(2).toNanos();
    /**
     * Presenter operations, also implemented by the offline view fixture.
     *
     * @author Simon Tian
     */
    interface Actions {
        void request(boolean replace);
        void openLive();
        void stop(boolean logout);
        Duration remaining(UUID id);
        void diagnostics(UUID id);
        void validate(boolean refreshProfile);
        void interval(int seconds);
        CompletionStage<RoomOwnershipResult> verifyRoom(String input);
        CompletionStage<RoomVerificationDiagnostics> roomDiagnostics();
        void cancelRoom();
    }

    private final Actions actions;
    private final Button cancel = new Button(text("cancel"));
    private final Label hint = label("", "muted");
    private final Label metrics = label("", "metrics");
    private final Label check = label("✓", "check");
    private final ProfileCard profile = new ProfileCard();
    private final Label title = label(text("title"), "title");
    private LoginState state = LOGGED_OUT;
    private boolean disabled;
    private int ticks;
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
    private final Button validate = new Button(text("validate"));
    private final Button reload = new Button(text("reload"));
    private final Label sessionReport = label("", "metrics");
    private final ComboBox<Integer> interval = new ComboBox<>();
    private Stage lab;
    private RoomWindow rooms;
    private UUID id;
    private long finished;
    private boolean closed;

    LoginPane(Actions actions, LongSupplier nanoTime) {
        this.actions = actions;
        this.nanoTime = nanoTime;
        getStylesheets().add(LoginPane.class.getResource("login.css").toExternalForm());
        setPrefWidth(422);
        setAlignment(Pos.TOP_CENTER);
        setSpacing(14);
        var mark = new SVGPath();
        mark.setContent("M3 1 H10 V8 H3 Z M14 1 H21 V8 H14 Z M3 12 H10 V19 H3 Z "
                + "M14 12 H17 V15 H14 Z M18 16 H21 V19 H18 Z");
        mark.getStyleClass().add("mark");
        var simulator = new Button(text("lab"));
        simulator.getStyleClass().add("lab-link");
        simulator.setOnAction(event -> {
            if (lab != null && lab.isShowing()) {
                lab.toFront();
                return;
            }
            lab = new Stage();
            new SessionLab().show(lab, getScene().getWindow());
        });
        var verify = new Button(text("roomCheck"));
        verify.setId("roomCheck");
        verify.getStyleClass().add("lab-link");
        verify.visibleProperty().bind(validate.visibleProperty());
        verify.managedProperty().bind(verify.visibleProperty());
        verify.setOnAction(event -> {
            if (rooms != null && rooms.isShowing()) {
                rooms.toFront();
                return;
            }
            rooms = new RoomWindow(actions, id, profile);
            rooms.initOwner(getScene().getWindow());
            rooms.show();
        });
        var header = row(mark, label(text("brand"), "brand"), spacer(), verify, simulator);
        check.setVisible(false);
        check.setTranslateY(-45);
        var frame = new StackPane(image, placeholder, check, profile);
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
        refresh.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(refresh, Priority.ALWAYS);
        refresh.setOnAction(event -> {
            if (state == LOGGED_IN) stop(true);
            else request();
        });
        cancel.setId("cancel");
        cancel.getStyleClass().add("secondary");
        cancel.managedProperty().bind(cancel.visibleProperty());
        cancel.setOnAction(event -> stop(false));
        validate.setId("validate");
        validate.setOnAction(event -> actions.validate(false));
        validate.managedProperty().bind(validate.visibleProperty());
        validate.setVisible(false);
        refresh.getStyleClass().add("main-action");
        var buttons = row(validate, refresh, cancel);
        buttons.setMaxWidth(256);
        var card = new VBox(10, title, hint, frame, info, buttons);
        card.setAlignment(Pos.CENTER);
        card.getStyleClass().add("card");
        interval.getItems().addAll(60, 120, 300, 600);
        interval.setValue(600);
        interval.setId("realInterval");
        interval.setOnAction(e -> actions.interval(interval.getValue()));
        reload.getStyleClass().add("secondary");
        reload.setId("reload");
        reload.setOnAction(e -> actions.validate(true));
        var settings = row(label(text("interval"), "muted"), interval, spacer(), reload);
        settings.visibleProperty().bind(validate.visibleProperty());
        settings.managedProperty().bind(settings.visibleProperty());
        sessionReport.visibleProperty().bind(sessionReport.textProperty().isNotEmpty());
        sessionReport.managedProperty().bind(sessionReport.visibleProperty());
        var rows = new VBox(6, settings, sessionReport,
                row(label(text("size"), "muted"), spacer(), dimensions, label(text("level"), "muted")),
                row(label(text("scale"), "muted"), spacer(), scale),
                row(label(text("latency"), "muted"), spacer(), elapsed),
                row(label(text("remaining"), "muted"), spacer(), lifetime), metrics);
        var scroll = new ScrollPane(rows);
        scroll.setFitToWidth(true);
        scroll.setPrefViewportHeight(118);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        var details = new TitledPane(text("details"), scroll);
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
        var live = new Button(text("live.title"));
        live.setId("openLive");
        live.setOnAction(event -> actions.openLive());
        live.getStyleClass().add("lab-link");
        getChildren().addAll(header, card, details, row(live, spacer(), label(text("privacy"), "muted")));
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

    private boolean waiting() {
        return state == WAITING_FOR_SCAN || state == WAITING_FOR_CONFIRMATION;
    }

    private void request() {
        if (closed || disabled) return;
        boolean replace = waiting();
        disabled = true;
        // Keep the ID until the dispatcher acknowledges replacement. A verification
        // that has already committed may win the race against a refresh click.
        image.setImage(null);
        refresh.setDisable(true);
        actions.request(replace);
    }

    private void closeRooms() {
        if (rooms != null) rooms.close();
        rooms = null;
    }

    private void stop(boolean logout) {
        closeRooms();
        disabled = true;
        image.setImage(null);
        profile.clear();
        refresh.setDisable(true);
        cancel.setDisable(true);
        validate.setDisable(true);
        reload.setDisable(true);
        actions.stop(logout);
    }

    void changed(UUID task, LoginSnapshot snapshot) {
        if (closed) return;
        var next = snapshot.state();
        if (next == GENERATING_QR) {
            id = task;
            dimensions.setText("—");
            elapsed.setText("—");
            scale.setText("—");
            metrics.setText("");
        } else if (!task.equals(id) || disabled && next != LOGGED_OUT && next != LOGGED_IN
                && next != FAILED && next != QR_EXPIRED) return;
        if (state == GENERATING_QR) finished = nanoTime.getAsLong();
        if (next != LOGGED_IN) closeRooms();
        state = next;
        disabled = false;
        image.setImage(null);
        time.setText("");
        lifetime.setText("—");
        check.setVisible(state == WAITING_FOR_CONFIRMATION);
        sessionReport.setText("");
        validate.setVisible(state == LOGGED_IN);
        validate.setDisable(false);
        reload.setDisable(false);
        refresh.getStyleClass().remove("secondary");
        if (state == LOGGED_IN) refresh.getStyleClass().add("secondary");
        title.setText(text(state == LOGGED_IN ? "success" : "title"));
        status.setText(text("state." + state));
        hint.setText(text("hint." + state));
        placeholder.setText(state == FAILED ? text("error." + snapshot.failure().orElseThrow())
                : text("message." + state));
        cancel.setVisible(waiting() || state == GENERATING_QR || state == VERIFYING);
        cancel.setDisable(false);
        if (state == LOGGED_IN) profile.show(snapshot.identity().orElseThrow());
        else profile.clear();
        tick();
        actions.diagnostics(task);
    }

    void updateAccount(UUID task, LoginIdentity account) {
        if (!closed && !disabled && task.equals(id) && state == LOGGED_IN) {
            profile.show(account);
            if (rooms != null && rooms.isShowing()) rooms.suggest(profile.suggestion());
        }
    }

    void showCode(UUID task, LoginQrCode code) {
        if (closed || disabled || !task.equals(id) || state != WAITING_FOR_SCAN
                || actions.remaining(id).isZero()) return;
        dimensions.setText("%1$d × %1$d".formatted(code.size()));
        scale.setText(QrRenderer.scale(code.size()) + "×");
        image.setImage(QrRenderer.render(code));
    }

    void tick() {
        if (closed || disabled || id == null) return;
        if (++ticks % 3 == 0 && (waiting() || state == VERIFYING || state == LOGGED_IN || state == GENERATING_QR)) {
            actions.diagnostics(id);
            if (rooms != null && rooms.isShowing()) rooms.diagnostics();
        }
        long wait = COOLDOWN - (nanoTime.getAsLong() - finished);
        boolean cooldown = (waiting() || state == FAILED) && wait > 0;
        refresh.setDisable(cooldown || state == GENERATING_QR || state == VERIFYING);
        refresh.setText(cooldown ? text("cooldown").formatted(1 + (wait - 1) / 1_000_000_000)
                : text("action." + state));
        if (!waiting()) return;
        var duration = actions.remaining(id);
        if (duration.isZero() || duration.isNegative()) {
            image.setImage(null);
            check.setVisible(false);
            time.setText("");
            lifetime.setText("—");
            placeholder.setText(text("lastPoll"));
            return;
        }
        long seconds = duration.plusNanos(999_999_999).toSeconds();
        time.setText("%02d:%02d".formatted(seconds / 60, seconds % 60));
        lifetime.setText(text("seconds").formatted(seconds));
    }

    boolean needsAvatar(long version) {
        return state == LOGGED_IN && !disabled && version > profile.pictureVersion();
    }

    void session(SessionDiagnostics data) {
        if (closed || disabled || !data.loginId().equals(id)) return;
        if (state == SESSION_EXPIRED && data.health() == SessionHealth.EXPIRED) {
            data.lastFailure().ifPresent(cause -> hint.setText(text("result." + cause)));
        } else if (state == LOGGED_IN && data.health() != SessionHealth.EXPIRED) {
            status.setText(text("health." + data.health()));
            time.setText(SessionReadout.countdown(data));
            hint.setText(data.health() == SessionHealth.DEGRADED
                    ? text("result." + data.lastFailure().orElseThrow())
                    : text("lastCheck").formatted(SessionReadout.local(data.lastSuccess())));
            validate.setDisable(data.health() == SessionHealth.CHECKING);
            reload.setDisable(validate.isDisabled());
        } else return;
        sessionReport.setText(SessionReadout.report(data));
    }

    private static String ms(long value) {
        return value < 0 ? "—" : text("ms").formatted(value);
    }

    void diagnostics(UUID task, LoginDiagnostics data, long version, byte[] bytes) {
        if (closed || disabled || !task.equals(id)) return;
        if (state == LOGGED_IN) profile.update(data.lookingUpRoom(), version, bytes);
        elapsed.setText(ms(data.issueMillis()));
        if (state != LOGGED_IN && state != SESSION_EXPIRED) hint.setText(data.retryNumber() > 0 ? text("retry").formatted(data.retrySeconds(), data.retryNumber())
                : text("hint." + state));
        metrics.setText(text("metrics").formatted(ms(data.scanMillis()), ms(data.confirmationMillis()),
                ms(data.verificationMillis()), data.pollRequests(), data.waitingForScan(),
                data.waitingForConfirmation(), data.confirmed(), data.expired(), data.stateTransitions(),
                data.stateRegressions(), data.retries(), data.unknownStatuses(), data.discardedResults(),
                text(data.loadingAvatar() ? "querying" : profile.hasPicture() ? "loaded" : "defaultAvatar")));
    }

    @Override
    public void close() {
        closed = true;
        timer.stop();
        closeRooms();
        if (lab != null) lab.close();
        id = null;
        image.setImage(null);
        profile.clear();
    }
}
