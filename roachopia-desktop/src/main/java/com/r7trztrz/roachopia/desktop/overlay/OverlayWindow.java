package com.r7trztrz.roachopia.desktop.overlay;

import com.r7trztrz.roachopia.core.economy.Equipment;
import com.r7trztrz.roachopia.core.interaction.SpawnOrigin;
import com.r7trztrz.roachopia.core.tool.ToolCatalog;
import com.r7trztrz.roachopia.core.tool.ToolCategory;
import com.r7trztrz.roachopia.core.tool.ToolDefinition;
import com.r7trztrz.roachopia.core.world.GameWorld;
import com.r7trztrz.roachopia.core.world.GameWorldConfig;
import com.r7trztrz.roachopia.desktop.asset.RoachAssets;
import com.r7trztrz.roachopia.desktop.asset.ShopAssets;
import com.r7trztrz.roachopia.desktop.asset.ToolAssets;
import com.r7trztrz.roachopia.desktop.config.BehaviorProfileLoader;
import com.r7trztrz.roachopia.desktop.i18n.I18n;
import com.r7trztrz.roachopia.desktop.loop.GameLoop;
import com.r7trztrz.roachopia.desktop.performance.FrameMetrics;
import com.r7trztrz.roachopia.desktop.performance.RuntimeMetrics;
import com.r7trztrz.roachopia.desktop.persistence.PlayerSession;
import com.r7trztrz.roachopia.desktop.render.GameRenderer;
import com.r7trztrz.roachopia.desktop.settings.DesktopSettings;
import com.r7trztrz.roachopia.desktop.settings.InputAction;
import com.r7trztrz.roachopia.desktop.settings.SettingsStore;
import com.r7trztrz.roachopia.desktop.shop.ShopCatalog;
import com.r7trztrz.roachopia.desktop.shop.ShopCheckout;
import com.r7trztrz.roachopia.desktop.shop.ShopPane;
import javafx.application.ConditionalFeature;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyIntegerProperty;
import javafx.beans.property.ReadOnlyIntegerWrapper;
import javafx.collections.ListChangeListener;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.geometry.Rectangle2D;
import javafx.scene.Scene;
import javafx.scene.canvas.Canvas;
import javafx.scene.control.Button;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.robot.Robot;
import javafx.stage.Screen;
import javafx.stage.Stage;
import javafx.stage.StageStyle;

import java.io.IOException;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.random.RandomGenerator;

/**
 * Manages a reusable, transparent overlay on the primary display.
 * All operations must run on the JavaFX application thread.
 *
 * @author Simon Tian
 */
public final class OverlayWindow {
    // Windows passes clicks through pixels with zero alpha. One alpha step keeps the
    // entire playfield hittable without adding a window or painting into every frame.
    private static final Color CAPTURE_FILL = Color.rgb(0, 0, 0, 1.0 / 255);

    private final Stage stage;
    private final StackPane root;
    private final FloatingToolbar toolbar;
    private final Canvas canvas = new Canvas();
    private final ShopPane shop;
    private final KeyCodeCombination shopShortcut;
    private final GameSession session;
    private final LiveArrivals arrivals;
    private final OverlayInputHandler bindings = new OverlayInputHandler();
    private final ReadOnlyIntegerWrapper maxRoaches = new ReadOnlyIntegerWrapper();
    private final ReadOnlyIntegerWrapper population = new ReadOnlyIntegerWrapper();
    private final GameLoop loop;
    private final FrameMetrics metrics;
    private final DeveloperWindow developer;
    private PerformancePanel panel;
    private int frameLimit = 60;
    private boolean firstShow = true;

    public OverlayWindow(SettingsStore settings, ToolCatalog catalog, PlayerSession progress) throws IOException {
        // Prevent an opaque, always-on-top fallback on unsupported platforms.
        if (!Platform.isSupported(ConditionalFeature.TRANSPARENT_WINDOW)) {
            throw new UnsupportedOperationException("Transparent windows are unavailable.");
        }

        // Resolve the complete pack once, before showing the always-on-top window.
        var sandbox = progress.sandbox().orElse(null);
        var player = progress.player();
        Equipment equipment = player.equipment();
        RoachAssets assets = new RoachAssets();
        var initialBounds = Screen.getPrimary().getVisualBounds();
        maxRoaches.set(settings.current().spawn().maxRoaches());
        var config = new GameWorldConfig(maxRoaches.get(), assets.rig().defaultSize(),
                Optional.of(BehaviorProfileLoader.loadCommon()));
        var world = new GameWorld(initialBounds.getWidth(), initialBounds.getHeight(), config, RandomGenerator.getDefault());
        var toolAssets = new ToolAssets();
        toolbar = new FloatingToolbar(toolAssets, equipment, settings, this::toggleTool, this::putAwayTool);
        shop = new ShopPane(new ShopAssets(toolAssets), new ShopCatalog(catalog, player, settings.current()),
                new ShopCheckout(player, this::shopEquipped), settings);
        shopShortcut = settings.current().shortcut(InputAction.TOGGLE_SHOP);
        toolbar.onShopAction(this::toggleShop);
        Button close = createCloseButton();
        session = new GameSession(world, player, canvas, new GameRenderer(canvas, assets), toolAssets,
                toolAssets.animations(), RandomGenerator.getDefault(), toolbar, close, shop);
        session.tools.onSale(sale -> {
            toolbar.recordSale(sale);
            shop.refresh();
        });
        stage = new Stage(StageStyle.TRANSPARENT);
        arrivals = new LiveArrivals(settings.current(), settings.developer());
        metrics = settings.developer() ? new FrameMetrics() : null;
        developer = sandbox == null ? null : new DeveloperWindow(this, catalog, sandbox, this::clearDesktop);
        if (developer != null) {
            session.input.setGuides(developer.guides());
        }
        Robot mouse = new Robot();
        loop = new GameLoop(deltaSeconds -> {
            if (metrics != null) {
                metrics.beginFrame();
            }
            // Sample once even over transparent pixels. Preserve the start of a held sweep.
            var position = canvas.screenToLocal(mouse.getMousePosition());
            arrivals.advance(session.world, deltaSeconds);
            session.advance(deltaSeconds, position, toolbar.isDragging());
            toolbar.updateProceeds(session.world.gameTimeSeconds());
            if (position == null) {
                session.world.clearMouse();
            } else {
                session.world.observeMouse(position.getX(), position.getY());
            }
            population.set(session.world.roaches().size());
            if (metrics != null) {
                metrics.logicComplete();
            }
            session.render(true, metrics);
            if (developer != null) {
                developer.guides().draw(canvas.getGraphicsContext2D(), session.world, session.tools,
                        session.input.zone() == PointerZone.PLAYFIELD ? position : null,
                        toolAssets.laserSight(), toolAssets.animations().vacuum().ejectSeconds());
                developer.update(session.world, session.player.wallet().balance(), session.input.zone(), session.tools);
            }
            if (metrics != null) {
                metrics.endFrame();
                if (panel != null) {
                    panel.refreshIfDue(metrics, session.world, frameLimit);
                }
            }
        });

        stage.setTitle(I18n.DESKTOP.text("overlay.title"));
        stage.setResizable(false);
        stage.setAlwaysOnTop(true);

        // Keep the canvas out of preferred-size calculations so the root can shrink.
        canvas.setManaged(false);
        root = new OverlayPane(toolbar);
        root.getChildren().addAll(canvas, toolbar, close, session.layers.carry, session.layers.cans, shop);
        root.layoutBoundsProperty().addListener((observable, previous, bounds) ->
                resizeCanvas(bounds.getWidth(), bounds.getHeight()));
        Scene scene = new Scene(root, Color.TRANSPARENT);
        scene.getStylesheets().add(OverlayWindow.class.getResource("/styles/overlay.css").toExternalForm());
        bindings.install(scene, settings.current(), canvas, toolbar, session, this::toggleTool, this::putAwayTool);
        stage.focusedProperty().addListener((observable, previous, focused) -> {
            if (!focused) {
                clearToolInput();
            }
        });
        stage.setScene(scene);
        installWindowShortcuts(scene);
        if (developer != null) {
            installWindowShortcuts(developer.scene());
        }

        // All exit paths, including controller shutdown, hide the same stage.
        ListChangeListener<Screen> displays = change -> {
            // JavaFX may still be publishing the new primary display during the notification.
            Platform.runLater(() -> {
                if (stage.isShowing()) {
                    toolbar.cancelDrag();
                    fitPrimaryScreen();
                }
            });
        };
        stage.setOnShown(event -> {
            Screen.getScreens().addListener(displays);
            if (firstShow) {
                firstShow = false;
                spawnRoaches(1, SpawnOrigin.INITIAL);
            }
            if (panel != null) {
                panel.start(metrics, session.world, frameLimit);
            }
            loop.start();
        });
        stage.setOnHidden(event -> {
            Screen.getScreens().removeListener(displays);
            loop.stop();
            shop.hideImmediately();
            clearToolInput();
            if (developer != null) {
                developer.refresh(session.world, session.player.wallet().balance(), PointerZone.OUTSIDE, session.tools);
            }
            session.world.clearMouse();
            if (panel != null) {
                panel.stop();
            }
            if (metrics != null) {
                var snapshot = metrics.snapshot();
                if (snapshot.samples() > 0) {
                    var runtime = panel == null ? null : panel.latestRuntime();
                    if (runtime != null) {
                        logMetrics(snapshot, runtime);
                    } else {
                        CompletableFuture.supplyAsync(RuntimeMetrics::sample)
                                .thenAccept(reading -> logMetrics(snapshot, reading));
                    }
                }
                metrics.reset();
            }
        });
    }

    private static void logMetrics(FrameMetrics.Snapshot snapshot, RuntimeMetrics runtime) {
        System.getLogger(OverlayWindow.class.getName()).log(System.Logger.Level.INFO,
                snapshot + " " + runtime);
    }

    /** Change the overlay limit independently of the animation preview. */
    public void setFrameRate(int fps) {
        loop.setFrameRate(fps);
        frameLimit = fps;
        if (metrics != null) {
            metrics.reset();
            if (panel != null && stage.isShowing()) {
                panel.refresh(metrics, session.world, frameLimit);
            }
        }
    }

    private void toggleShop() {
        if (shop.isOpen()) {
            shop.hide();
        } else if (!toolbar.isDragging()) {
            putAwayTool();
            shop.show();
        }
    }

    private void toggleTool(ToolCategory slot) {
        if (toolbar.prepareSelection()) {
            shop.hideImmediately();
            session.tools.toggle(slot);
            syncToolMode();
        }
    }

    private void putAwayTool() {
        session.tools.putAway();
        syncToolMode();
    }

    private void syncToolMode() {
        var selected = session.tools.selectedTool();
        toolbar.showSelection(selected.map(ToolDefinition::category).orElse(null));
        stage.getScene().setFill(selected.isPresent() ? CAPTURE_FILL : Color.TRANSPARENT);
        // Hiding the stage stops the loop, so do not rely on a later frame to erase the pointer.
        if (selected.isEmpty() && session.input.clear()) {
            session.render(true, null);
        }
    }

    private void clearToolInput() {
        bindings.reset();
        toolbar.cancelDrag();
        shop.cancelDrag();
        root.requestLayout();
        putAwayTool();
    }

    /** The shop shortcut stays local to game windows and never reveals a hidden overlay. */
    public void installWindowShortcuts(Scene scene) {
        bindings.bindShop(scene, shopShortcut, () -> {
            if (stage.isShowing()) {
                toggleShop();
            }
        });
        if (developer != null) {
            scene.getAccelerators().put(new KeyCodeCombination(KeyCode.F4), this::toggleDeveloperWindow);
            scene.getAccelerators().put(new KeyCodeCombination(KeyCode.F3), this::togglePanel);
        }
    }

    public void toggleDeveloperWindow() {
        if (developer != null) {
            developer.refresh(session.world, session.player.wallet().balance(), session.input.zone(), session.tools);
            developer.toggle();
        }
    }

    /** Equipping changes the slot without selecting a pointer tool or closing the shop. */
    private void shopEquipped(ToolDefinition tool) {
        shop.animateToolbarIcon(toolbar.refreshTool(tool));
        if (developer != null) {
            developer.reloadEquipment();
            developer.refresh(session.world, session.player.wallet().balance(), session.input.zone(), session.tools);
        }
    }

    void showFundingNotice() {
        shop.notifyProgress(false);
    }

    void applyDeveloperChange(Runnable change, boolean reset) {
        putAwayTool();
        change.run();
        shop.refresh();
        if (reset) {
            shop.notifyProgress(true);
            toolbar.clearProceeds();
        }
        for (var slot : ToolCategory.values()) {
            toolbar.refreshTool(session.player.equipment().equipped(slot));
        }
        developer.refresh(session.world, session.player.wallet().balance(), session.input.zone(), session.tools);
    }

    private void clearDesktop() {
        arrivals.clear();
        session.clearDesktop();
        toolbar.clearProceeds();
        clearToolInput();
        population.set(0);
        session.render(true, null);
        developer.refresh(session.world, session.player.wallet().balance(), session.input.zone(), session.tools);
    }

    private void togglePanel() {
        if (!stage.isShowing()) {
            return;
        }
        if (panel != null) {
            panel.stop();
            root.getChildren().remove(panel);
            panel = null;
            return;
        }
        panel = new PerformancePanel();
        panel.start(metrics, session.world, frameLimit);
        StackPane.setAlignment(panel, Pos.TOP_LEFT);
        StackPane.setMargin(panel, new Insets(16));
        root.getChildren().add(panel);
    }

    /**
     * Sizes the toolbar after CSS and positions it independently of the fixed overlay controls.
     *
     * @author Simon Tian
     */
    private static final class OverlayPane extends StackPane {
        private final FloatingToolbar toolbar;

        private OverlayPane(FloatingToolbar toolbar) {
            this.toolbar = toolbar;
        }

        @Override
        protected void layoutChildren() {
            super.layoutChildren();
            toolbar.place(getWidth(), getHeight());
        }
    }

    public void resetShop() {
        shop.resetPosition();
    }

    public void resetToolbar() {
        toolbar.reset();
    }

    private Button createCloseButton() {
        Button close = new Button("×");
        close.setId("overlay-close");
        close.setAccessibleText(I18n.DESKTOP.text("overlay.hide"));
        close.setOnAction(event -> hide());
        StackPane.setAlignment(close, Pos.TOP_RIGHT);
        StackPane.setMargin(close, new Insets(16, 16, 0, 0));
        return close;
    }

    private void resizeCanvas(double width, double height) {
        shop.fit(width, height);
        canvas.setWidth(width);
        canvas.setHeight(height);

        // Ignore transient layout sizes that cannot contain a full collision circle.
        if (width >= session.world.config().baseSize() && height >= session.world.config().baseSize()) {
            session.world.resize(width, height);
            session.render(true, null);
        }
    }

    public ReadOnlyIntegerProperty populationProperty() {
        return population.getReadOnlyProperty();
    }

    public LiveArrivals arrivals() {
        return arrivals;
    }

    public ReadOnlyIntegerProperty maxRoachesProperty() {
        return maxRoaches.getReadOnlyProperty();
    }

    /** Publish the new limit only after the world and scheduler have adopted it. */
    public void applyInteractionSettings(DesktopSettings settings) {
        int limit = settings.spawn().maxRoaches();
        session.world.setMaxRoaches(limit);
        arrivals.configure(settings);
        maxRoaches.set(limit);
        if (developer != null) {
            developer.refresh(session.world, session.player.wallet().balance(), session.input.zone(), session.tools);
        }
        if (panel != null && stage.isShowing()) {
            panel.refresh(metrics, session.world, frameLimit);
        }
    }

    /** Both automatic and manual arrivals use the world's population limit. */
    public void spawnRoach() {
        spawnRoaches(1, SpawnOrigin.MANUAL);
    }

    void spawnRoaches(int count) {
        spawnRoaches(count, SpawnOrigin.DEVELOPER);
    }

    private void spawnRoaches(int count, SpawnOrigin origin) {
        if (!stage.isShowing()) {
            return;
        }
        for (int i = 0; i < count && session.world.canSpawn(); i++) {
            session.world.spawnRoach(origin);
        }
        population.set(session.world.roaches().size());
        if (developer != null) {
            developer.refresh(session.world, session.player.wallet().balance(), session.input.zone(), session.tools);
        }
    }

    public ReadOnlyBooleanProperty showingProperty() {
        return stage.showingProperty();
    }

    /** Recalculate logical bounds on each show to account for display changes. */
    public void show() {
        fitPrimaryScreen();
        stage.show();
    }

    private void fitPrimaryScreen() {
        Rectangle2D bounds = Screen.getPrimary().getVisualBounds();
        // Match the first layout pass to the screen before the window is shown.
        root.setPrefSize(bounds.getWidth(), bounds.getHeight());
        stage.setX(bounds.getMinX());
        stage.setY(bounds.getMinY());
        stage.setWidth(bounds.getWidth());
        stage.setHeight(bounds.getHeight());
    }

    public void hide() {
        stage.hide();
    }

    public void close() {
        if (developer != null) {
            developer.close();
        }
        stage.close();
    }
}
