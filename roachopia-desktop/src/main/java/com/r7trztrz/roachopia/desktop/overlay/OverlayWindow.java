package com.r7trztrz.roachopia.desktop.overlay;

import com.r7trztrz.roachopia.core.economy.DeveloperProgress;
import com.r7trztrz.roachopia.core.economy.Equipment;
import com.r7trztrz.roachopia.core.economy.PlayerState;
import com.r7trztrz.roachopia.core.simulation.GameplayTimeline;
import com.r7trztrz.roachopia.core.tool.ToolCategory;
import com.r7trztrz.roachopia.core.tool.ToolController;
import com.r7trztrz.roachopia.core.tool.ToolDefinition;
import com.r7trztrz.roachopia.core.world.GameWorld;
import com.r7trztrz.roachopia.core.world.GameWorldConfig;
import com.r7trztrz.roachopia.desktop.asset.RoachAssets;
import com.r7trztrz.roachopia.desktop.asset.ToolAssets;
import com.r7trztrz.roachopia.desktop.config.BehaviorProfileLoader;
import com.r7trztrz.roachopia.desktop.config.ToolCatalogLoader;
import com.r7trztrz.roachopia.desktop.loop.GameLoop;
import com.r7trztrz.roachopia.desktop.performance.FrameMetrics;
import com.r7trztrz.roachopia.desktop.performance.RuntimeMetrics;
import com.r7trztrz.roachopia.desktop.render.GameRenderer;
import com.r7trztrz.roachopia.desktop.settings.DesktopSettings;
import com.r7trztrz.roachopia.desktop.settings.InputAction;
import com.r7trztrz.roachopia.desktop.settings.SettingsStore;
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
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.robot.Robot;
import javafx.stage.Screen;
import javafx.stage.Stage;
import javafx.stage.StageStyle;

import java.io.IOException;
import java.util.EnumSet;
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
    private final GameWorld world;
    private final PlayerState player;
    private final ToolController tools;
    private final GameplayTimeline timeline;
    private final ToolInput toolInput;
    private final ToolRenderer toolRenderer;
    private final CarryView carryView;
    private final VacuumEffects vacuum;
    private final CanisterRenderer canisters;
    private final EnumSet<KeyCode> heldKeys = EnumSet.noneOf(KeyCode.class);
    private final GameRenderer renderer;
    private final ReadOnlyIntegerWrapper population = new ReadOnlyIntegerWrapper();
    private final GameLoop loop;
    private final FrameMetrics metrics;
    private final DeveloperWindow developer;
    private PerformancePanel panel;
    private int frameLimit = 60;
    private boolean firstShow = true;

    public OverlayWindow(SettingsStore settings) throws IOException {
        // Prevent an opaque, always-on-top fallback on unsupported platforms.
        if (!Platform.isSupported(ConditionalFeature.TRANSPARENT_WINDOW)) {
            throw new UnsupportedOperationException("Transparent windows are unavailable.");
        }

        // Resolve the complete pack once, before showing the always-on-top window.
        var catalog = ToolCatalogLoader.load();
        var sandbox = settings.developer() ? new DeveloperProgress(catalog) : null;
        player = sandbox == null ? new PlayerState(catalog) : sandbox.player();
        Equipment equipment = player.equipment();
        RoachAssets assets = new RoachAssets();
        var initialBounds = Screen.getPrimary().getVisualBounds();
        var config = new GameWorldConfig(GameWorldConfig.DEFAULT.maxRoaches(), assets.rig().defaultSize(),
                Optional.of(BehaviorProfileLoader.loadCommon()));
        world = new GameWorld(initialBounds.getWidth(), initialBounds.getHeight(), config, RandomGenerator.getDefault());
        renderer = new GameRenderer(canvas, assets);
        ToolAssets toolAssets = new ToolAssets();
        canisters = new CanisterRenderer(canvas, toolAssets);
        vacuum = new VacuumEffects(canvas, renderer, toolAssets.animations().vacuum());
        tools = new ToolController(player, world, vacuum::add);
        toolbar = new FloatingToolbar(toolAssets, equipment, settings, this::toggleTool, this::putAwayTool);
        tools.onSale(toolbar::recordSale);
        Button close = createCloseButton();
        toolInput = new ToolInput(tools, new ToolPointer(canvas, toolbar, close), toolAssets.animations());
        toolRenderer = new ToolRenderer(canvas, toolAssets);
        carryView = new CarryView(toolAssets, renderer);
        timeline = new GameplayTimeline(world, tools, RandomGenerator.getDefault(),
                toolRenderer::onCombatEvents, toolAssets.laserSight(), toolRenderer::onCleaningEvent);
        stage = new Stage(StageStyle.TRANSPARENT);
        metrics = settings.developer() ? new FrameMetrics() : null;
        developer = sandbox == null ? null : new DeveloperWindow(this, catalog, sandbox, this::clearDesktop);
        if (developer != null) {
            toolInput.setGuides(developer.guides());
        }
        Robot mouse = new Robot();
        loop = new GameLoop(deltaSeconds -> {
            if (metrics != null) {
                metrics.beginFrame();
            }
            // Sample once even over transparent pixels. Preserve the start of a held sweep.
            var position = canvas.screenToLocal(mouse.getMousePosition());
            double previousX = tools.x();
            double previousY = tools.y();
            toolInput.update(position, toolbar.isDragging());
            timeline.advance(deltaSeconds, previousX, previousY);
            toolInput.advance(world.gameTimeSeconds());
            toolRenderer.advance(world.gameTimeSeconds());
            vacuum.advance(world.gameTimeSeconds());
            toolbar.updateProceeds(world.gameTimeSeconds());
            if (position == null) {
                world.clearMouse();
            } else {
                world.observeMouse(position.getX(), position.getY());
            }
            population.set(world.roaches().size());
            if (metrics != null) {
                metrics.logicComplete();
            }
            renderer.render(world, metrics);
            canisters.render(world, tools.canisterDrag().orElse(null));
            var frame = toolInput.frame();
            vacuum.render(frame);
            toolRenderer.render(frame, carryView);
            if (developer != null) {
                developer.guides().draw(canvas.getGraphicsContext2D(), world, tools,
                        toolInput.zone() == PointerZone.PLAYFIELD ? position : null,
                        toolAssets.laserSight(), toolAssets.animations().vacuum().ejectSeconds());
                developer.update(world, player.wallet().balance(), toolInput.zone(), tools);
            }
            if (metrics != null) {
                metrics.endFrame();
                if (panel != null) {
                    panel.refreshIfDue(metrics, world, frameLimit);
                }
            }
        });

        stage.setTitle("Roachopia Overlay");
        stage.setResizable(false);
        stage.setAlwaysOnTop(true);

        // Keep the canvas out of preferred-size calculations so the root can shrink.
        canvas.setManaged(false);
        root = new OverlayPane(toolbar);
        root.getChildren().addAll(canvas, toolbar, close, carryView, canisters);
        root.layoutBoundsProperty().addListener((observable, previous, bounds) ->
                resizeCanvas(bounds.getWidth(), bounds.getHeight()));
        Scene scene = new Scene(root, Color.TRANSPARENT);
        scene.getStylesheets().add(OverlayWindow.class.getResource("/styles/overlay.css").toExternalForm());
        installToolInput(scene, settings.current());
        stage.focusedProperty().addListener((observable, previous, focused) -> {
            if (!focused) {
                clearToolInput();
            }
        });
        installDeveloperShortcuts(scene);
        if (developer != null) {
            installDeveloperShortcuts(developer.scene());
        }
        stage.setScene(scene);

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
                spawnRoach();
            }
            if (panel != null) {
                panel.start(metrics, world, frameLimit);
            }
            loop.start();
        });
        stage.setOnHidden(event -> {
            Screen.getScreens().removeListener(displays);
            loop.stop();
            clearToolInput();
            if (developer != null) {
                developer.refresh(world, player.wallet().balance(), PointerZone.OUTSIDE, tools);
            }
            world.clearMouse();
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
                panel.refresh(metrics, world, frameLimit);
            }
        }
    }

    private void installToolInput(Scene scene, DesktopSettings settings) {
        for (var slot : ToolCategory.values()) {
            bindToolKey(scene, settings.shortcut(InputAction.forSlot(slot)), () -> toggleTool(slot));
        }
        bindToolKey(scene, settings.shortcut(InputAction.CANCEL_TOOL), this::putAwayTool);
        bindToolKey(scene, settings.shortcut(InputAction.EJECT_CANISTER), tools::ejectCanister);
        // The shared canvas sits below all controls, so UI clicks cannot start a strike.
        canvas.addEventHandler(MouseEvent.MOUSE_PRESSED, event -> {
            if (event.getButton() == MouseButton.PRIMARY && !toolbar.isDragging()
                    && toolInput.press(event.getX(), event.getY(), world.gameTimeSeconds())) {
                event.consume();
            }
        });
        canvas.addEventHandler(MouseEvent.MOUSE_DRAGGED, event -> {
            if (event.isPrimaryButtonDown()) {
                toolInput.drag(canvas.sceneToLocal(event.getSceneX(), event.getSceneY()), toolbar.isDragging());
            }
        });
        scene.addEventFilter(MouseEvent.MOUSE_RELEASED, event -> {
            if (event.getButton() == MouseButton.PRIMARY) {
                toolInput.drag(canvas.sceneToLocal(event.getSceneX(), event.getSceneY()), toolbar.isDragging());
                toolInput.release();
            }
        });
        scene.addEventFilter(KeyEvent.KEY_RELEASED, event -> heldKeys.remove(event.getCode()));
        scene.addEventFilter(MouseEvent.MOUSE_PRESSED, event -> {
            if (event.getButton() == MouseButton.SECONDARY
                    && (tools.selectedTool().isPresent() || tools.draggingCanister())) {
                putAwayTool();
                event.consume();
            }
        });
    }

    private void bindToolKey(Scene scene, KeyCodeCombination key, Runnable action) {
        // Native key repeat dispatches multiple presses before the matching release.
        scene.getAccelerators().put(key, () -> {
            if (heldKeys.add(key.getCode())) {
                action.run();
            }
        });
    }

    private void toggleTool(ToolCategory slot) {
        if (toolbar.prepareSelection()) {
            tools.toggle(slot);
            syncToolMode();
        }
    }

    private void putAwayTool() {
        tools.putAway();
        syncToolMode();
    }

    private void syncToolMode() {
        var selected = tools.selectedTool();
        toolbar.showSelection(selected.map(ToolDefinition::category).orElse(null));
        stage.getScene().setFill(selected.isPresent() ? CAPTURE_FILL : Color.TRANSPARENT);
        // Hiding the stage stops the loop, so do not rely on a later frame to erase the pointer.
        if (selected.isEmpty() && toolInput.clear()) {
            renderer.render(world);
            canisters.render(world, tools.canisterDrag().orElse(null));
            var frame = toolInput.frame();
            vacuum.render(frame);
            toolRenderer.render(frame, carryView);
        }
    }

    private void clearToolInput() {
        heldKeys.clear();
        toolbar.cancelDrag();
        root.requestLayout();
        putAwayTool();
    }

    /** Developer accelerators stay local to the game windows. */
    public void installDeveloperShortcuts(Scene scene) {
        if (developer != null) {
            scene.getAccelerators().put(new KeyCodeCombination(KeyCode.F4), this::toggleDeveloperWindow);
            scene.getAccelerators().put(new KeyCodeCombination(KeyCode.F3), this::togglePanel);
        }
    }

    public void toggleDeveloperWindow() {
        if (developer != null) {
            developer.refresh(world, player.wallet().balance(), toolInput.zone(), tools);
            developer.toggle();
        }
    }

    void applyDeveloperChange(Runnable change, boolean reset) {
        putAwayTool();
        change.run();
        if (reset) {
            toolbar.clearProceeds();
        }
        for (var slot : ToolCategory.values()) {
            toolbar.refreshTool(player.equipment().equipped(slot));
        }
        developer.refresh(world, player.wallet().balance(), toolInput.zone(), tools);
    }

    private void clearDesktop() {
        toolInput.clearDesktop();
        carryView.setVisible(false);
        toolRenderer.clear();
        vacuum.clear();
        toolbar.clearProceeds();
        timeline.clearDesktop();
        clearToolInput();
        population.set(0);
        renderer.render(world);
        canisters.render(world, null);
        developer.refresh(world, player.wallet().balance(), toolInput.zone(), tools);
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
        panel.start(metrics, world, frameLimit);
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

    public void resetToolbar() {
        toolbar.reset();
    }

    private Button createCloseButton() {
        Button close = new Button("×");
        close.setId("overlay-close");
        close.setAccessibleText("隐藏覆盖层");
        close.setOnAction(event -> hide());
        StackPane.setAlignment(close, Pos.TOP_RIGHT);
        StackPane.setMargin(close, new Insets(16, 16, 0, 0));
        return close;
    }

    private void resizeCanvas(double width, double height) {
        canvas.setWidth(width);
        canvas.setHeight(height);

        // Ignore transient layout sizes that cannot contain a full collision circle.
        if (width >= world.config().baseSize() && height >= world.config().baseSize()) {
            world.resize(width, height);
            renderer.render(world);
            canisters.render(world, tools.canisterDrag().orElse(null));
        }
    }

    public ReadOnlyIntegerProperty populationProperty() {
        return population.getReadOnlyProperty();
    }

    public int maxRoaches() {
        return world.config().maxRoaches();
    }

    /** Both automatic and manual arrivals use the world's population limit. */
    public void spawnRoach() {
        spawnRoaches(1);
    }

    void spawnRoaches(int count) {
        if (!stage.isShowing()) {
            return;
        }
        for (int i = 0; i < count && world.canSpawn(); i++) {
            world.spawnRoach();
        }
        population.set(world.roaches().size());
        if (developer != null) {
            developer.refresh(world, player.wallet().balance(), toolInput.zone(), tools);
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
