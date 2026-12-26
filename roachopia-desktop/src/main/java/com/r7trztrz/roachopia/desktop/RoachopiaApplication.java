package com.r7trztrz.roachopia.desktop;

import com.r7trztrz.roachopia.desktop.config.ToolCatalogLoader;
import com.r7trztrz.roachopia.desktop.i18n.I18n;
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
        Label title = new Label(I18n.DESKTOP.text("title"));
        title.setFont(Font.font("Segoe UI", FontWeight.BOLD, 42));
        title.setTextFill(Color.web("#302721"));

        Label subtitle = new Label(I18n.DESKTOP.text("subtitle"));
        subtitle.setFont(Font.font("Microsoft YaHei", 18));
        subtitle.setTextFill(Color.web("#25735e"));

        VBox content = new VBox(8, title, subtitle);
        content.setAlignment(Pos.CENTER);

        Scene scene = new Scene(content, 640, 400, Color.web("#f8f6ef"));
        stage.setTitle(I18n.DESKTOP.text("title"));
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
                        notice.setText(error == null ? "" : I18n.DESKTOP.text("save.retry"));
                    });
            if (opened.isEmpty()) {
                notice.setText(I18n.DESKTOP.text("save.cancel"));
                return;
            }
            progress = opened.get();
            loadingSave = false;
            overlay = new OverlayWindow(settings, catalog, progress);
            content.getChildren().add(createControls(stage, overlay, settings));
            overlay.installWindowShortcuts(scene);
            if (progress.recovered()) {
                notice.setText(I18n.DESKTOP.text("save.restored"));
            }
            autosave = new AnimationTimer() {
                @Override
                public void handle(long now) {
                    progress.tick(now);
                }
            };
            autosave.start();
        } catch (PlayerSession.BusyException busy) {
            notice.setText(I18n.DESKTOP.text("save.locked"));
        } catch (SaveMigration.UnsupportedVersionException unsupported) {
            notice.setText(I18n.DESKTOP.text("save.version"));
        } catch (IOException error) {
            LOG.log(System.Logger.Level.ERROR, "Failed to start the game", error);
            notice.setText(loadingSave ? I18n.DESKTOP.text("save.io")
                    : I18n.DESKTOP.text("assets.error"));
        } catch (UnsupportedOperationException unavailable) {
            notice.setText(I18n.DESKTOP.text("overlay.unsupported"));
        } finally {
            if (autosave == null) {
                stop();
            }
        }
    }

    private boolean confirmRecovery(Stage owner, boolean developer) {
        var create = new ButtonType(I18n.DESKTOP.text("save.create"));
        var prompt = new Alert(Alert.AlertType.CONFIRMATION,
                I18n.DESKTOP.text("save.question"), ButtonType.CANCEL, create);
        prompt.initOwner(owner);
        prompt.setTitle(I18n.DESKTOP.text("title"));
        prompt.setHeaderText(developer ? I18n.DESKTOP.text("save.dev") : I18n.DESKTOP.text("save.normal"));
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
                    new Alert(Alert.AlertType.ERROR, I18n.DESKTOP.text("save.exit")).showAndWait();
                } finally {
                    progress = null;
                }
            }
        }
    }

    private VBox createControls(Stage owner, OverlayWindow overlay, SettingsStore settings) {
        Button show = new Button(I18n.DESKTOP.text("overlay.show"));
        Button hide = new Button(I18n.DESKTOP.text("overlay.hide"));
        show.setOnAction(event -> overlay.show());
        hide.setOnAction(event -> overlay.hide());
        show.disableProperty().bind(overlay.showingProperty());
        hide.disableProperty().bind(overlay.showingProperty().not());

        Button spawn = new Button(I18n.DESKTOP.text("spawn"));
        spawn.setOnAction(event -> overlay.spawnRoach());
        var count = overlay.populationProperty();
        var maximum = overlay.maxRoachesProperty();
        var full = count.greaterThanOrEqualTo(maximum);
        spawn.disableProperty().bind(overlay.showingProperty().not().or(full));

        Label population = new Label();
        population.setId("population");
        population.textProperty().bind(Bindings.createStringBinding(
                () -> I18n.DESKTOP.format("population", count.get(), maximum.get()), count, maximum));
        population.setTextFill(Color.web("#25735e"));
        var queue = overlay.arrivals();
        var pending = new Label();
        pending.setId("pending-spawns");
        pending.textProperty().bind(Bindings.createStringBinding(
                () -> I18n.INTERACTION.format("queue.pending", queue.pendingProperty().get()), queue.pendingProperty()));
        var clearQueue = new Button(I18n.INTERACTION.text("queue.clear"));
        clearQueue.setId("clear-queue");
        clearQueue.disableProperty().bind(queue.pendingProperty().isEqualTo(0));
        clearQueue.setOnAction(event -> queue.clear());
        HBox arrivals = new HBox(16, spawn, population, pending, clearQueue);
        arrivals.setAlignment(Pos.CENTER);

        Label status = new Label();
        status.textProperty().bind(Bindings.when(overlay.showingProperty())
                .then(Bindings.when(full)
                        .then(I18n.DESKTOP.text("full"))
                        .otherwise(I18n.DESKTOP.text("hideHint")))
                .otherwise(Bindings.when(count.isEqualTo(0))
                        .then(I18n.DESKTOP.text("first"))
                        .otherwise(I18n.DESKTOP.text("paused"))));
        status.setTextFill(Color.web("#61594f"));

        Button resetToolbar = new Button(I18n.DESKTOP.text("resetToolbar"));
        resetToolbar.setOnAction(event -> overlay.resetToolbar());
        Button resetShop = new Button(I18n.DESKTOP.text("resetShop"));
        resetShop.setOnAction(event -> overlay.resetShop());
        HBox actions = new HBox(10, show, hide, resetToolbar, resetShop);
        if (settings.developer()) {
            Button debug = new Button(I18n.DESKTOP.text("debug"));
            debug.setOnAction(event -> overlay.toggleDeveloperWindow());
            actions.getChildren().add(debug);
        }
        actions.setAlignment(Pos.CENTER);
        ChoiceBox<Integer> fps = new ChoiceBox<>();
        fps.setId("frame-rate");
        fps.getItems().addAll(30, 60);
        fps.setValue(60);
        fps.setOnAction(event -> overlay.setFrameRate(fps.getValue()));
        Label limit = new Label(I18n.DESKTOP.text("fps"));
        limit.setLabelFor(fps);
        var interaction = new Button(I18n.INTERACTION.text("title"));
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
