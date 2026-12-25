package com.r7trztrz.roachopia.tools.preview;

import com.r7trztrz.roachopia.desktop.asset.RoachAssets;
import javafx.application.Application;
import javafx.scene.Scene;
import javafx.stage.Stage;

import java.io.IOException;
import java.util.Objects;

/**
 * Opens the developer workspace without launching the game overlay or loading player data.
 *
 * @author Simon Tian
 */
public final class PreviewApplication extends Application {
    @Override
    public void start(Stage stage) throws IOException {
        var workspace = new PreviewWorkspace(new RoachAssets());
        stage.setOnHidden(event -> workspace.pause());
        stage.focusedProperty().addListener((observable, before, focused) -> {
            if (!focused) {
                workspace.cancelInput();
            }
        });
        Scene scene = new Scene(workspace, 1200, 800);
        var css = Objects.requireNonNull(getClass().getResource("preview.css"), "Missing preview.css");
        scene.getStylesheets().add(css.toExternalForm());
        stage.setTitle("Roachopia · 动画预览");
        stage.setMinWidth(900);
        stage.setMinHeight(660);
        stage.setScene(scene);
        stage.show();
    }
}
