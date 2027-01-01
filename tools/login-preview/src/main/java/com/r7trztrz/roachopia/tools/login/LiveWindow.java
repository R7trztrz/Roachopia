package com.r7trztrz.roachopia.tools.login;

import com.r7trztrz.roachopia.bilibili.BilibiliRuntime;
import com.r7trztrz.roachopia.core.live.*;
import com.r7trztrz.roachopia.core.live.auth.LoginListener;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.Stage;
import javafx.util.Duration;

import static com.r7trztrz.roachopia.tools.login.LoginPane.text;

/**
 * A single live-room diagnostic view. Only bounded batches cross onto the FX thread.
 *
 * @author Simon Tian
 */
final class LiveWindow extends Stage {
    private final BilibiliRuntime runtime;
    private final ConnectionBar bar;
    private final Label state = new Label();
    private final Label account = new Label();
    private final Label summary = new Label();
    private final Label totals = new Label();
    private final Label diagnostics = new Label();
    private final Label error = new Label();
    private final Label progress = new Label();
    private final ListView<String> events = new ListView<>();
    private final ToggleButton pause = new ToggleButton(text("live.pause"));
    private final CheckBox scroll = new CheckBox(text("live.scroll"));
    private final Timeline timer = new Timeline(new KeyFrame(Duration.millis(200), e -> tick()));
    private LiveFeed feed = new LiveFeed();
    private boolean polling;
    private int ticks;

    LiveWindow(BilibiliRuntime runtime, LoginListener listener, Runnable showLogin) {
        this.runtime = runtime;
        setTitle(text("live.title"));
        var title = new Label(text("live.title"));
        title.getStyleClass().add("title");
        state.getStyleClass().add("badge");
        var policy = new Label(text(Boolean.getBoolean("roachopia.dev") ? "room.development" : "room.production"));
        var spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        bar = new ConnectionBar(runtime, listener, showLogin, this::replaceFeed, error);
        error.setId("liveError");
        error.getStyleClass().add("live-error");
        error.visibleProperty().bind(error.textProperty().isNotEmpty());
        error.managedProperty().bind(error.visibleProperty());
        progress.getStyleClass().add("reading");
        progress.visibleProperty().bind(progress.textProperty().isNotEmpty());
        progress.managedProperty().bind(progress.visibleProperty());
        var card = new VBox(9, bar, progress, error, summary, totals, diagnostics);
        card.getStyleClass().add("card");
        summary.setWrapText(true);
        totals.setWrapText(true);
        totals.getStyleClass().add("reading");
        diagnostics.setWrapText(true);
        diagnostics.getStyleClass().add("muted");
        scroll.setSelected(true);
        pause.setOnAction(e -> pause.setText(text(pause.isSelected() ? "live.resume" : "live.pause")));
        var clear = new Button(text("live.clear"));
        clear.setOnAction(e -> { feed.clear(); events.getItems().clear(); });
        var gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        var notice = new Label(text("live.notice"));
        notice.getStyleClass().add("muted");
        events.setPlaceholder(new Label(text("live.empty")));
        events.setId("liveEvents");
        events.setMinHeight(100);
        events.setCellFactory(list -> new ListCell<>() {
            @Override protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty ? null : item);
                setWrapText(true);
                setPrefWidth(Math.max(100, list.getWidth() - 24));
            }
        });
        VBox.setVgrow(events, Priority.ALWAYS);
        var root = new VBox(12, row(title, policy, spacer, account, state), card,
                row(notice, gap, scroll, pause, clear), events);
        root.getStylesheets().add(LiveWindow.class.getResource("login.css").toExternalForm());
        setScene(new Scene(root, 940, 590));
        setMinWidth(800);
        setMinHeight(490);
        timer.setCycleCount(Timeline.INDEFINITE);
        setOnShown(e -> { tick(); timer.play(); });
        setOnHidden(e -> {
            timer.stop();
            feed.close();
            events.getItems().clear();
            bar.close();
        });
    }

    private static HBox row(javafx.scene.Node... children) {
        var row = new HBox(10, children);
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }

    private void replaceFeed(LiveFeed active) {
        feed.close();
        feed = active;
        events.getItems().clear();
        summary.setText("");
        totals.setText("");
        diagnostics.setText("");
        ticks = 0;
    }

    private void tick() {
        progress.setText(bar.preparationStatus());
        var active = feed;
        if (!pause.isSelected()) {
            var items = events.getItems();
            var batch = active.drain();
            if (!batch.isEmpty()) {
                items.addAll(batch.stream().map(LiveReadout::event).toList());
                if (items.size() > LiveFeed.HISTORY) items.remove(0, items.size() - LiveFeed.HISTORY);
                if (scroll.isSelected()) events.scrollTo(items.size() - 1);
            }
        }
        if (ticks++ % 5 != 0 || polling) return;
        var client = runtime.client();
        var login = runtime.authenticator();
        var profile = login.snapshot();
        polling = true;
        client.diagnostics().thenCombine(client.loginDiagnostics(), (data, auth) -> (Runnable) () -> {
            bar.update(data.state(), data.pendingRetry().isPresent(), active.failure);
            state.setText(text("connection." + data.state()));
            data.phase().ifPresent(p -> state.setText(text("phase." + p)));
            summary.setText(text(auth.authenticated() ? "live.login" : "live.guest") + "    " + LiveReadout.summary(data, auth, active.counts()));
            totals.setText(LiveReadout.revenue(data.revenue()));
            diagnostics.setText(auth.authenticated() ? text("live.diagnostics").formatted(auth.attempts(),
                    auth.joined(), auth.identityChecks(), auth.ownershipDenials(), auth.sessionStops(),
                    auth.rejectedJoins(), auth.tokenRefreshes(), auth.connectedFor().toSeconds()) : "");
            diagnostics.setManaged(auth.authenticated());
        }).thenCombine(login.sessionDiagnostics(), (render, health) -> (Runnable) () -> {
            render.run();
            account.setText(profile.identity().map(id -> "UID " + id.userId() + "    ").orElse("")
                    + health.map(h -> text("health." + h.health())).orElseGet(() -> text("state." + profile.state())));
        }).whenComplete((render, failure) -> Platform.runLater(() -> {
            polling = false;
            if (!isShowing() || active != feed) return;
            if (failure == null) render.run();
            else error.setText(text("live.failed"));
        }));
    }
}
