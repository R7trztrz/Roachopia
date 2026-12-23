package com.r7trztrz.roachopia.desktop;

import com.r7trztrz.roachopia.desktop.overlay.OverlayWindow;
import com.r7trztrz.roachopia.desktop.settings.GameDirectory;
import com.r7trztrz.roachopia.desktop.settings.SettingsStore;
import javafx.application.Application;
import javafx.beans.binding.Bindings;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ChoiceBox;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.stage.Stage;

import java.io.IOException;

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
        start(stage, new SettingsStore(GameDirectory.root(), Boolean.getBoolean("roachopia.dev")));
    }

    void start(Stage stage, SettingsStore settings) {
        Label title = new Label("Roachopia");
        title.setFont(Font.font("Segoe UI", FontWeight.BOLD, 42));
        title.setTextFill(Color.web("#302721"));

        Label subtitle = new Label("小强乐园");
        subtitle.setFont(Font.font("Microsoft YaHei", 18));
        subtitle.setTextFill(Color.web("#25735e"));

        VBox content = new VBox(8, title, subtitle);
        content.setAlignment(Pos.CENTER);

        Scene scene = new Scene(content, 640, 400, Color.web("#f8f6ef"));
        try {
            OverlayWindow overlay = new OverlayWindow(settings);
            content.getChildren().add(createControls(overlay, settings.developer()));
            overlay.installDeveloperShortcuts(scene);
            // Closing the primary stage must also dismiss the independent overlay.
            stage.setOnHidden(event -> overlay.close());
        } catch (IOException error) {
            System.getLogger(RoachopiaApplication.class.getName())
                    .log(System.Logger.Level.ERROR, "Failed to load game resources", error);
            content.getChildren().add(new Label("无法加载游戏资源，请检查素材、行为和工具配置。"));
        } catch (UnsupportedOperationException unavailable) {
            content.getChildren().add(new Label("当前环境不支持透明窗口，无法显示覆盖层。"));
        }

        stage.setTitle("Roachopia");
        stage.setScene(scene);
        stage.show();
    }

    private VBox createControls(OverlayWindow overlay, boolean developer) {
        Button show = new Button("显示覆盖层");
        Button hide = new Button("隐藏覆盖层");
        show.setOnAction(event -> overlay.show());
        hide.setOnAction(event -> overlay.hide());
        show.disableProperty().bind(overlay.showingProperty());
        hide.disableProperty().bind(overlay.showingProperty().not());

        Button spawn = new Button("投放蟑螂");
        spawn.setOnAction(event -> overlay.spawnRoach());
        var count = overlay.populationProperty();
        var full = count.greaterThanOrEqualTo(overlay.maxRoaches());
        spawn.disableProperty().bind(overlay.showingProperty().not().or(full));

        Label population = new Label();
        population.setId("population");
        population.textProperty().bind(count.asString("当前数量  %d / " + overlay.maxRoaches()));
        population.setTextFill(Color.web("#25735e"));
        HBox arrivals = new HBox(16, spawn, population);
        arrivals.setAlignment(Pos.CENTER);

        Label status = new Label();
        status.textProperty().bind(Bindings.when(overlay.showingProperty())
                .then(Bindings.when(full)
                        .then("已达到投放上限")
                        .otherwise("点击右上角 × 隐藏覆盖层"))
                .otherwise(Bindings.when(count.isEqualTo(0))
                        .then("显示覆盖层后，第一只小强会从屏幕边缘爬入")
                        .otherwise("已暂停 · 再次显示覆盖层后继续爬行")));
        status.setTextFill(Color.web("#61594f"));

        Button resetToolbar = new Button("复位工具栏");
        resetToolbar.setOnAction(event -> overlay.resetToolbar());
        HBox actions = new HBox(12, show, hide, resetToolbar);
        if (developer) {
            Button debug = new Button("开发工具 (F4)");
            debug.setOnAction(event -> overlay.toggleDeveloperWindow());
            actions.getChildren().add(debug);
        }
        actions.setAlignment(Pos.CENTER);
        ChoiceBox<Integer> fps = new ChoiceBox<>();
        fps.setId("frame-rate");
        fps.getItems().addAll(30, 60);
        fps.setValue(60);
        fps.setOnAction(event -> overlay.setFrameRate(fps.getValue()));
        Label limit = new Label("帧率上限 (FPS)");
        limit.setLabelFor(fps);
        HBox pacing = new HBox(12, limit, fps);
        pacing.setAlignment(Pos.CENTER);
        VBox controls = new VBox(16, actions, arrivals, pacing, status);
        controls.setAlignment(Pos.CENTER);
        controls.setStyle("-fx-padding: 24 0 0 0; -fx-font-size: 14px;");
        return controls;
    }
}
