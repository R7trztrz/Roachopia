package com.r7trztrz.roachopia.tools.login;

import com.r7trztrz.roachopia.bilibili.auth.session.LoginCoordinator;
import com.r7trztrz.roachopia.core.live.auth.*;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.stage.Stage;

import java.time.Duration;
import java.util.UUID;

/**
 * The FX thread only consumes typed, attempt-scoped data from the login coordinator.
 *
 * @author Simon Tian
 */
public final class LoginPreview extends Application implements LoginPane.Actions, LoginListener {
    private LoginCoordinator login;
    private LoginPane pane;

    @Override
    public void start(Stage stage) {
        login = new LoginCoordinator();
        pane = new LoginPane(this, System::nanoTime);
        stage.setTitle(LoginPane.text("window"));
        stage.setScene(new Scene(pane));
        stage.setResizable(false);
        stage.setOnHidden(event -> stop());
        stage.show();
        pane.start();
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

    @Override public void diagnostics(UUID id) {
        login.diagnostics().thenAccept(data -> Platform.runLater(() -> {
            byte[] bytes = pane.needsAvatar() ? login.avatar(id).orElse(null) : null;
            pane.diagnostics(id, data, bytes);
        }));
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
        if (pane != null) pane.close();
        if (login != null) login.close();
    }
}
