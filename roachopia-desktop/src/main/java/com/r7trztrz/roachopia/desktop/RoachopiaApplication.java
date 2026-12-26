package com.r7trztrz.roachopia.desktop;

import com.r7trztrz.roachopia.desktop.config.ToolCatalogLoader;
import com.r7trztrz.roachopia.desktop.overlay.OverlayWindow;
import com.r7trztrz.roachopia.desktop.persistence.PlayerSession;
import com.r7trztrz.roachopia.desktop.persistence.SaveMigration;
import com.r7trztrz.roachopia.desktop.settings.GameDirectory;
import com.r7trztrz.roachopia.desktop.settings.InteractionSettingsWindow;
import com.r7trztrz.roachopia.desktop.settings.SettingsStore;
import javafx.animation.AnimationTimer;
import javafx.application.Application;
import javafx.beans.binding.Bindings;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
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

    private static final System.Logger LOG = System.getLogger(RoachopiaApplication.class.getName());
    private PlayerSession progress;
    private AnimationTimer autosave;
    private OverlayWindow overlay;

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
        stage.setTitle("Roachopia");
        stage.setScene(scene);
        stage.setOnHidden(event -> stop());
        stage.show();

        var notice = new Label();
        notice.setId("save-status");
        notice.setTextFill(Color.web("#984328"));
        content.getChildren().add(notice);
        boolean loadingSave = false;
        try {
            var catalog = ToolCatalogLoader.load();
            loadingSave = true;
            var opened = PlayerSession.open(settings.gameRoot(), settings.developer(), catalog,
                    () -> confirmRecovery(stage, settings.developer()), error -> {
                        if (error != null) {
                            LOG.log(System.Logger.Level.ERROR, "Autosave failed", error);
                        }
                        notice.setText(error == null ? "" : "进度保存失败，正在重试。请检查存档目录权限和磁盘空间。");
                    });
            if (opened.isEmpty()) {
                notice.setText("已取消新建存档，原文件已保留。");
                return;
            }
            progress = opened.get();
            loadingSave = false;
            overlay = new OverlayWindow(settings, catalog, progress);
            content.getChildren().add(createControls(stage, overlay, settings));
            overlay.installWindowShortcuts(scene);
            if (progress.recovered()) {
                notice.setText("已从备份恢复上一次有效进度。");
            }
            autosave = new AnimationTimer() {
                @Override
                public void handle(long now) {
                    progress.tick(now);
                }
            };
            autosave.start();
        } catch (PlayerSession.BusyException busy) {
            notice.setText("该存档正在使用中，请先关闭同一模式下的另一个游戏窗口。");
        } catch (SaveMigration.UnsupportedVersionException unsupported) {
            notice.setText("当前程序不支持此存档版本，文件已保留。请使用兼容的游戏版本。");
        } catch (IOException error) {
            LOG.log(System.Logger.Level.ERROR, "Failed to start the game", error);
            notice.setText(loadingSave ? "无法读写玩家存档，请检查存档目录权限和磁盘空间。"
                    : "无法加载游戏资源，请检查素材、行为和工具配置。");
        } catch (UnsupportedOperationException unavailable) {
            notice.setText("当前环境不支持透明窗口，无法显示覆盖层。");
        } finally {
            if (autosave == null) {
                stop();
            }
        }
    }

    private boolean confirmRecovery(Stage owner, boolean developer) {
        var create = new ButtonType("保留原文件并新建");
        var prompt = new Alert(Alert.AlertType.CONFIRMATION,
                "无法从主档或备份恢复进度。新建存档会生成新的玩家身份，原始文件会另行保留。", ButtonType.CANCEL, create);
        prompt.initOwner(owner);
        prompt.setTitle("Roachopia");
        prompt.setHeaderText(developer ? "开发存档无法恢复" : "正式存档无法恢复");
        return prompt.showAndWait().orElse(ButtonType.CANCEL) == create;
    }

    /** Both primary-window closure and JavaFX shutdown can reach this method. */
    @Override
    public void stop() {
        if (autosave != null) {
            autosave.stop();
            autosave = null;
        }
        try {
            if (overlay != null) {
                overlay.close();
                overlay = null;
            }
        } finally {
            if (progress != null) {
                try {
                    progress.close();
                } catch (IOException error) {
                    LOG.log(System.Logger.Level.ERROR, "Could not flush player progress", error);
                    new Alert(Alert.AlertType.ERROR, "退出时保存失败，最近的变更可能丢失。请检查存档目录。").showAndWait();
                } finally {
                    progress = null;
                }
            }
        }
    }

    private VBox createControls(Stage owner, OverlayWindow overlay, SettingsStore settings) {
        Button show = new Button("显示覆盖层");
        Button hide = new Button("隐藏覆盖层");
        show.setOnAction(event -> overlay.show());
        hide.setOnAction(event -> overlay.hide());
        show.disableProperty().bind(overlay.showingProperty());
        hide.disableProperty().bind(overlay.showingProperty().not());

        Button spawn = new Button("投放蟑螂");
        spawn.setOnAction(event -> overlay.spawnRoach());
        var count = overlay.populationProperty();
        var maximum = overlay.maxRoachesProperty();
        var full = count.greaterThanOrEqualTo(maximum);
        spawn.disableProperty().bind(overlay.showingProperty().not().or(full));

        Label population = new Label();
        population.setId("population");
        population.textProperty().bind(Bindings.createStringBinding(
                () -> "当前数量  " + count.get() + " / " + maximum.get(), count, maximum));
        population.setTextFill(Color.web("#25735e"));
        var queue = overlay.arrivals();
        var pending = new Label();
        pending.setId("pending-spawns");
        pending.textProperty().bind(Bindings.createStringBinding(
                () -> "待投放  " + queue.pendingProperty().get(), queue.pendingProperty()));
        var clearQueue = new Button("清空队列");
        clearQueue.setId("clear-queue");
        clearQueue.disableProperty().bind(queue.pendingProperty().isEqualTo(0));
        clearQueue.setOnAction(event -> queue.clear());
        HBox arrivals = new HBox(16, spawn, population, pending, clearQueue);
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
        Button resetShop = new Button("复位商店");
        resetShop.setOnAction(event -> overlay.resetShop());
        HBox actions = new HBox(10, show, hide, resetToolbar, resetShop);
        if (settings.developer()) {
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
        var interaction = new Button("直播互动设置");
        interaction.setId("open-interaction-settings");
        interaction.setOnAction(event -> new InteractionSettingsWindow(
                owner, settings, overlay::applyInteractionSettings).show());
        HBox pacing = new HBox(12, limit, fps, interaction);
        pacing.setAlignment(Pos.CENTER);
        VBox controls = new VBox(16, actions, arrivals, pacing, status);
        controls.setAlignment(Pos.CENTER);
        controls.setStyle("-fx-padding: 24 0 0 0; -fx-font-size: 14px;");
        return controls;
    }
}
