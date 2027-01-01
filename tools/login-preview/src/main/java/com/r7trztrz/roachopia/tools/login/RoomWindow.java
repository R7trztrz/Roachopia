package com.r7trztrz.roachopia.tools.login;

import com.r7trztrz.roachopia.bilibili.auth.room.RoomAccessPolicy;
import com.r7trztrz.roachopia.bilibili.auth.room.RoomOwnershipResult;
import com.r7trztrz.roachopia.core.live.LiveConnectionException;
import javafx.application.Platform;
import javafx.beans.value.ChangeListener;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.Stage;

import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletionException;

import static com.r7trztrz.roachopia.tools.login.LoginPane.text;

/**
 * Compare both local policies on one fresh lookup. No connection or credential
 * is exposed. A generation also fences completions already posted to JavaFX.
 *
 * @author Simon Tian
 */
final class RoomWindow extends Stage {
    private final LoginPane.Actions actions;
    private final UUID session;
    private final TextField plain = new TextField();
    private final PasswordField masked = new PasswordField();
    private final Button check = new Button(text("room.verify"));
    private final Label message = new Label(text("room.ready"));
    private final Label room = new Label();
    private final Label broadcast = new Label();
    private final Label production = new Label();
    private final Label development = new Label();
    private final Label counters = new Label();
    private RoomOwnershipResult result;
    private boolean busy;
    private boolean edited;
    private long revision;

    RoomWindow(LoginPane.Actions actions, UUID session, ProfileCard profile) {
        this.actions = actions;
        this.session = session;
        setTitle(text("roomCheck"));
        setResizable(false);
        var heading = new Label(text("roomCheck"));
        heading.getStyleClass().add("title");
        var notice = new Label(text("room.notice"));
        notice.setWrapText(true);
        notice.getStyleClass().add("muted");
        plain.setId("roomInput");
        masked.setId("roomMasked");
        plain.setPromptText(text("room.prompt"));
        masked.setPromptText(text("room.prompt"));
        check.setId("verifyRoom");
        check.setOnAction(e -> submit());
        var field = new StackPane(plain, masked);
        HBox.setHgrow(field, Priority.ALWAYS);
        var form = new HBox(8, field, check);
        form.setAlignment(Pos.CENTER);
        message.setId("relation");
        message.getStyleClass().add("status");
        room.setId("canonicalRoom");
        production.setId("production");
        development.setId("development");
        var grid = new GridPane();
        grid.setHgap(32);
        grid.setVgap(12);
        grid.addRow(0, new Label(text("room.canonical")), room);
        grid.addRow(1, new Label(text("room.broadcast")), broadcast);
        grid.addRow(2, new Label(text("room.production")), production);
        grid.addRow(3, new Label(text("room.development")), development);
        counters.getStyleClass().add("metrics");
        counters.setMinHeight(65);
        var card = new VBox(14, form, message, grid);
        card.getStyleClass().add("card");
        var root = new VBox(12, heading, notice, card, counters);
        root.setPrefWidth(434);
        root.getStylesheets().add(RoomWindow.class.getResource("login.css").toExternalForm());
        setScene(new Scene(root));
        ChangeListener<Boolean> privacy = (obs, before, hidden) -> mask(hidden);
        profile.privacy().addListener(privacy);
        mask(profile.privacy().get());
        suggest(profile.suggestion());
        for (var input : new TextField[]{plain, masked}) {
            input.setOnAction(e -> submit());
            input.textProperty().addListener((obs, old, value) -> {
                if (input != input()) return;
                edited = true;
                result = null;
                message.setText(text("room.ready"));
                render();
            });
        }
        setOnHidden(e -> {
            revision++;
            profile.privacy().removeListener(privacy);
            if (busy) actions.cancelRoom();
            busy = false;
            result = null;
            plain.clear();
            masked.clear();
        });
        diagnostics();
    }

    void suggest(String value) {
        if (edited || busy || result != null) return;
        input().setText(value);
        edited = false;
    }

    private TextField input() { return masked.isVisible() ? masked : plain; }

    private void mask(boolean hidden) {
        var value = input().getText();
        var destination = hidden ? masked : plain;
        // Move text before changing the active field to avoid invalidating a completed lookup.
        destination.setText(value);
        masked.setVisible(hidden);
        plain.setVisible(!hidden);
        (hidden ? plain : masked).clear();
        render();
    }

    private void submit() {
        long request = ++revision;
        result = null;
        if (busy) {
            actions.cancelRoom();
            busy = false;
            message.setText(text("room.cancelled"));
            render();
            diagnostics();
            return;
        }
        busy = true;
        message.setText(text("room.checking"));
        render();
        actions.verifyRoom(input().getText()).whenComplete((value, error) -> Platform.runLater(() -> {
            if (!isShowing() || revision != request) return;
            busy = false;
            if (error != null) message.setText(failure(error));
            else if (session.equals(value.sessionId())) {
                result = value;
                message.setText(text("room." + result.ownership()));
            } else message.setText(text("room.cancelled"));
            render();
            diagnostics();
        }));
    }

    private static String failure(Throwable error) {
        while (error instanceof CompletionException && error.getCause() != null) error = error.getCause();
        if (error instanceof CancellationException) return text("room.cancelled");
        if (error instanceof IllegalArgumentException) return text("room.invalid");
        if (error instanceof LiveConnectionException failure) return text("room.error." + failure.reason());
        return text("room.error.PROTOCOL");
    }

    private void render() {
        plain.setDisable(busy);
        masked.setDisable(busy);
        check.setText(text(busy ? "cancel" : "room.verify"));
        room.setText(result == null ? "—" : masked.isVisible() ? "••••••" : Long.toString(result.roomId()));
        broadcast.setText(result == null ? "—" : text("broadcast." + result.status()));
        production.setText(access(RoomAccessPolicy.PRODUCTION));
        development.setText(access(RoomAccessPolicy.DEVELOPMENT));
    }

    private String access(RoomAccessPolicy policy) {
        if (result == null) return "—";
        return text(policy.rejection(result.ownership()).isEmpty() ? "room.allow" : "room.deny");
    }

    void diagnostics() {
        long request = revision;
        actions.roomDiagnostics().thenAccept(data -> Platform.runLater(() -> {
            if (isShowing() && revision == request) counters.setText(text("room.counters").formatted(
                    data.attempts(), data.lastDuration().toMillis(), data.owned(), data.others(), data.unknown(),
                    data.failures(), data.cancellations(), data.lateResults()));
        }));
    }
}
