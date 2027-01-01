package com.r7trztrz.roachopia.tools.login;

import com.r7trztrz.roachopia.bilibili.BilibiliRuntime;
import com.r7trztrz.roachopia.bilibili.room.RoomReference;
import com.r7trztrz.roachopia.core.live.*;
import com.r7trztrz.roachopia.core.live.LiveConnectionRequest.Mode;
import com.r7trztrz.roachopia.core.live.auth.LoginException;
import com.r7trztrz.roachopia.core.live.auth.LoginListener;
import javafx.application.Platform;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;

import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletionException;
import java.util.function.Consumer;

import static com.r7trztrz.roachopia.tools.login.LoginPane.text;
import static com.r7trztrz.roachopia.core.live.LiveConnectionRequest.Mode.*;

/**
 * Explicit user actions only. A pending scan leaves the current feed in place
 * until the transport announces the start of a new logical room.
 *
 * @author Simon Tian
 */
final class ConnectionBar extends HBox {
    private final BilibiliRuntime runtime;
    private final LoginListener listener;
    private final Runnable showLogin;
    private final Consumer<LiveFeed> replaceFeed;
    private final RoomPreferences preferences;
    private final TextField room = new TextField();
    private final SplitMenuButton connect = new SplitMenuButton();
    private final Button change = new Button();
    private final Button own = new Button(text("switch.own"));
    private final Button disconnect = new Button(text("live.disconnect"));
    private final Button retry = new Button(text("live.retry"));
    private final Button relogin = new Button(text("switch.relogin"));
    private final Button guest = new Button(text("live.guest"));
    private final Label error;
    private Mode mode = ANONYMOUS;
    private boolean pending, closed, offerOwn, expired;
    private Mode preparing;
    private LiveConnectionException.Reason reported;
    private long operation;

    ConnectionBar(BilibiliRuntime runtime, LoginListener listener, Runnable showLogin,
                  Consumer<LiveFeed> replaceFeed, Label error) {
        super(8);
        this.runtime = runtime;
        this.listener = listener;
        this.showLogin = showLogin;
        this.replaceFeed = replaceFeed;
        this.error = error;
        var base = System.getProperty("roachopia.preview.directory");
        preferences = base == null ? null : new RoomPreferences(Path.of(base), Boolean.getBoolean("roachopia.dev"));
        setAlignment(Pos.CENTER_LEFT);
        room.setId("liveRoom");
        room.setPromptText(text("room.prompt"));
        HBox.setHgrow(room, Priority.ALWAYS);
        connect.setId("liveConnect");
        relogin.setId("liveRelogin");
        guest.setId("liveGuest");
        retry.setId("liveRetry");
        disconnect.setId("liveDisconnect");
        var choices = new ToggleGroup();
        for (var option : Mode.values()) {
            var item = new RadioMenuItem(text(option == ANONYMOUS ? "live.guest" : "live.login"));
            item.setToggleGroup(choices);
            item.setOnAction(e -> select(option));
            connect.getItems().add(item);
        }
        select(ANONYMOUS);
        if (preferences != null) preferences.read().ifPresent(last -> {
            room.setText(last.roomId());
            select(last.mode());
        });
        room.setOnAction(e -> { if (!pending && connect.isVisible()) connect.fire(); });
        connect.setOnAction(e -> start(room.getText(), mode));
        change.setId("liveSwitch");
        change.setOnAction(e -> start(room.getText(), mode == ANONYMOUS ? AUTHENTICATED : ANONYMOUS));
        own.setOnAction(e -> start("", AUTHENTICATED));
        disconnect.setOnAction(e -> stop());
        retry.setOnAction(e -> runtime.client().retryNow());
        relogin.setOnAction(e -> start(room.getText(), AUTHENTICATED));
        guest.setOnAction(e -> start(room.getText(), ANONYMOUS));
        getChildren().addAll(room, connect, change, own, relogin, guest, retry, disconnect);
        for (var button : getChildren()) button.managedProperty().bind(button.visibleProperty());
        update(runtime.client().state(), false, null);
    }

    private void select(Mode value) {
        mode = value;
        ((RadioMenuItem) connect.getItems().get(mode.ordinal())).setSelected(true);
        connect.setText(text(mode == ANONYMOUS ? "switch.guest" : "switch.login"));
        room.setPromptText(text(mode == ANONYMOUS ? "room.prompt" : "switch.optional"));
    }

    private void start(String raw, Mode target) {
        if (pending || closed) return;
        String number;
        try {
            number = raw.isBlank() && target == AUTHENTICATED ? "" : RoomReference.normalize(raw);
        } catch (IllegalArgumentException invalid) {
            error.setText(text("room.invalid"));
            return;
        }
        long ticket = ++operation;
        pending = true;
        preparing = target;
        offerOwn = expired = false;
        error.setText("");
        update(runtime.client().state(), false, null);
        if (target == AUTHENTICATED && runtime.authenticator().snapshot().identity().isEmpty()) showLogin.run();
        var feed = new LiveFeed(next -> Platform.runLater(() -> {
            if (closed || ticket != operation) return;
            preparing = null;
            reported = null;
            replaceFeed.accept(next);
            select(target);
            room.setText(number);
            update(runtime.client().state(), false, null);
        }));
        runtime.connections().connect(number, target, listener, feed).whenComplete((request, failure) ->
                Platform.runLater(() -> {
                    if (closed || ticket != operation) return;
                    pending = false;
                    preparing = null;
                    getScene().getWindow().requestFocus();
                    if (failure == null) {
                        room.setText(request.roomId());
                        select(request.mode());
                        if (preferences != null) {
                            try { preferences.save(request); }
                            catch (IOException unavailable) { error.setText(text("switch.saveFailed")); }
                        }
                    } else {
                        failed(failure, number);
                    }
                    update(runtime.client().state(), false, feed.failure);
                }));
    }

    private void failed(Throwable failure, String number) {
        while (failure instanceof CompletionException && failure.getCause() != null) failure = failure.getCause();
        if (failure instanceof LiveConnectionException errorCode) {
            offerOwn = errorCode.reason() == LiveConnectionException.Reason.ROOM_NOT_OWNED;
            error.setText(text("room.error." + errorCode.reason()));
        } else if (failure instanceof CancellationException) {
            error.setText(text("switch.cancelled"));
        } else if (failure instanceof LoginException login) {
            error.setText(text("error." + login.reason()));
        } else if (number.isEmpty() && failure instanceof IllegalArgumentException) {
            error.setText(text("switch.missing"));
            if (runtime.client().state() == ConnectionState.CONNECTED) {
                var input = new TextInputDialog();
                input.initOwner(getScene().getWindow());
                input.setTitle(text("switch.own"));
                input.setHeaderText(text("switch.missing"));
                input.showAndWait().filter(value -> !value.isBlank())
                        .ifPresent(value -> Platform.runLater(() -> start(value, AUTHENTICATED)));
            }
        } else error.setText(text("live.failed"));
    }

    void update(ConnectionState state, boolean waiting, LiveConnectionException.Reason failure) {
        boolean idle = state == ConnectionState.DISCONNECTED || state == ConnectionState.FAILED;
        boolean connected = state == ConnectionState.CONNECTED;
        if (!pending && state == ConnectionState.FAILED && failure != null && failure != reported) {
            reported = failure;
            expired = failure == LiveConnectionException.Reason.LOGIN_EXPIRED;
            offerOwn = failure == LiveConnectionException.Reason.ROOM_NOT_OWNED;
            error.setText(text("room.error." + failure));
        }
        room.setDisable(!idle || pending);
        connect.setVisible(idle && !expired);
        connect.setDisable(pending);
        change.setVisible(connected && !pending);
        change.setText(text(mode == ANONYMOUS ? "switch.upgrade" : "switch.downgrade"));
        own.setVisible(!pending && offerOwn && runtime.authenticator().snapshot().identity().isPresent());
        guest.setVisible(expired && !pending);
        relogin.setVisible(expired && !pending);
        retry.setVisible(waiting);
        disconnect.setVisible(!idle || pending);
        disconnect.setDisable(state == ConnectionState.DISCONNECTING);
    }

    /** Keep the current room visible while the requested replacement is being prepared. */
    String preparationStatus() {
        if (preparing == null) return "";
        if (preparing == ANONYMOUS) return text("switch.signingOut");
        return text(runtime.authenticator().snapshot().identity().isPresent()
                ? "switch.verifyingRoom" : "switch.awaitingScan");
    }

    private void stop() {
        long ticket = ++operation;
        pending = true;
        offerOwn = expired = false;
        preparing = null;
        disconnect.setDisable(true);
        runtime.connections().disconnect().whenComplete((ignored, failure) -> Platform.runLater(() -> {
            if (closed || ticket != operation) return;
            pending = false;
            error.setText(failure == null ? "" : text("live.failed"));
            update(runtime.client().state(), false, null);
        }));
    }

    void close() {
        closed = true;
        operation++;
        runtime.connections().disconnect();
    }
}
