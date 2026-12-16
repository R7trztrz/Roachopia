package com.r7trztrz.roachopia.desktop;

import javafx.application.Application;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.stage.Stage;

/**
 * Owns the JavaFX lifecycle and the primary Roachopia window.
 *
 * @author Simon Tian
 */
public final class RoachopiaApplication extends Application {

    /** Starts the JavaFX runtime once, on the calling application's behalf. */
    public static void launchDesktop(String[] args) {
        Application.launch(RoachopiaApplication.class, args);
    }

    @Override
    public void start(Stage stage) {
        Label title = new Label("Roachopia");
        title.setFont(Font.font("Segoe UI", FontWeight.BOLD, 42));
        title.setTextFill(Color.web("#302721"));

        Label subtitle = new Label("小强乐园");
        subtitle.setFont(Font.font("Microsoft YaHei", 18));
        subtitle.setTextFill(Color.web("#25735e"));

        VBox content = new VBox(8, title, subtitle);
        content.setAlignment(Pos.CENTER);
        stage.setTitle("Roachopia");
        stage.setScene(new Scene(content, 640, 400, Color.web("#f8f6ef")));
        stage.show();
    }
}
