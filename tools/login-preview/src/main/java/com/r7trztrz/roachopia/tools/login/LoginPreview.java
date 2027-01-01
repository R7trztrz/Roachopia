package com.r7trztrz.roachopia.tools.login;

import com.r7trztrz.roachopia.bilibili.BilibiliRuntime;
import com.r7trztrz.roachopia.bilibili.auth.room.RoomOwnershipResult;
import com.r7trztrz.roachopia.bilibili.auth.room.RoomVerificationDiagnostics;
import com.r7trztrz.roachopia.bilibili.auth.session.LoginCoordinator;
import com.r7trztrz.roachopia.core.live.auth.*;

import javafx.application.Application;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.stage.Stage;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CompletionStage;

/**
 * The FX thread only consumes typed, attempt-scoped data from the login coordinator.
 *
 * @author Simon Tian
 */
public final class LoginPreview extends Application implements LoginPane.Actions, LoginListener {
    private BilibiliRuntime runtime;
    private LoginCoordinator login;
    private LoginPane pane;
    private LiveWindow live;

    @Override
    public void start(Stage stage) {
        if (Boolean.getBoolean("roachopia.preview.simulation")) {
            new SessionLab().show(stage, null);
            return;
        }
        runtime = new BilibiliRuntime();
        login = runtime.authenticator();
        pane = new LoginPane(this, System::nanoTime);
        stage.setTitle(LoginPane.text("window"));
        stage.setScene(new Scene(pane));
        stage.setResizable(false);
        stage.setOnHidden(event -> stop());
        stage.show();
        pane.start();
    }

    @Override public void openLive() {
        if (live != null && live.isShowing()) {
            live.toFront();
            return;
        }
        live = new LiveWindow(runtime, this, () -> {
            var stage = (Stage) pane.getScene().getWindow();
            stage.setIconified(false);
            stage.toFront();
            stage.requestFocus();
        });
        live.show();
    }

    @Override public void request(boolean replace) {
        if (replace) login.refresh(this);
        else login.login(this);
    }

    @Override public void stop(boolean logout) {
        if (logout) login.logout();
        else login.cancel();
    }

    @Override public Duration remaining(UUID id) { return login.remaining(id); }

    @Override public void validate(boolean refreshProfile) {
        if (refreshProfile) login.refreshProfile();
        else login.validateNow();
    }

    @Override public void interval(int seconds) {
        login.validationInterval(Duration.ofSeconds(seconds));
    }

    @Override public CompletionStage<RoomOwnershipResult> verifyRoom(String input) {
        return login.verifyRoom(input);
    }

    @Override public CompletionStage<RoomVerificationDiagnostics> roomDiagnostics() {
        return login.roomDiagnostics();
    }

    @Override public void cancelRoom() { login.cancelRoomVerification(); }

    @Override public void diagnostics(UUID id) {
        login.diagnostics().thenAccept(data -> Platform.runLater(() -> {
            long version = login.avatarVersion(id);
            byte[] bytes = pane.needsAvatar(version) ? login.avatar(id).orElse(null) : null;
            pane.diagnostics(id, data, version, bytes);
        }));
        if (login.snapshot().state() == LoginState.LOGGED_IN || login.snapshot().state() == LoginState.SESSION_EXPIRED) {
            login.sessionDiagnostics().thenAccept(value -> value.ifPresent(data ->
                    Platform.runLater(() -> pane.session(data))));
        }
    }

    @Override public void onSessionHealthChanged(UUID id, SessionHealth health) {
        diagnostics(id);
    }

    @Override public void onQrCode(UUID id, LoginQrCode code) {
        Platform.runLater(() -> pane.showCode(id, code));
    }

    @Override public void onStateChanged(UUID id, LoginSnapshot snapshot) {
        Platform.runLater(() -> pane.changed(id, snapshot));
    }

    @Override public void onIdentityUpdated(UUID id, LoginIdentity account) {
        Platform.runLater(() -> pane.updateAccount(id, account));
    }

    @Override public void stop() {
        if (live != null) live.close();
        if (pane != null) pane.close();
        if (runtime != null) runtime.close();
    }
}
