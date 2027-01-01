package com.r7trztrz.roachopia.tools.login;

import com.r7trztrz.roachopia.bilibili.auth.session.QrChallengeService;
import javafx.application.Application;
import javafx.scene.Scene;
import javafx.stage.Stage;

/**
 * Developer-only QR preview. Closing the window relinquishes the challenge and its worker.
 *
 * @author Simon Tian
 */
public final class LoginPreview extends Application {
    private QrChallengeService service;
    private LoginPane pane;

    @Override
    public void start(Stage stage) {
        service = new QrChallengeService();
        pane = new LoginPane(service::issue, service::remaining, System::nanoTime);
        stage.setTitle(LoginPane.text("window"));
        stage.setScene(new Scene(pane));
        stage.setResizable(false);
        stage.setOnHidden(event -> stop());
        stage.show();
        pane.start();
    }

    @Override
    public void stop() {
        if (pane != null) pane.close();
        if (service != null) service.close();
    }
}
