package com.r7trztrz.roachopia.desktop;

import com.r7trztrz.roachopia.core.world.GameWorldConfig;
import com.r7trztrz.roachopia.desktop.settings.DesktopSettings;
import com.r7trztrz.roachopia.desktop.settings.InputAction;
import com.r7trztrz.roachopia.desktop.settings.SettingsStore;
import com.r7trztrz.roachopia.desktop.shop.ShopCategory;
import com.r7trztrz.roachopia.desktop.shop.ShopPane;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.geometry.Rectangle2D;
import javafx.scene.Node;
import javafx.scene.SnapshotParameters;
import javafx.scene.canvas.Canvas;
import javafx.scene.control.Button;
import javafx.scene.control.ChoiceBox;
import javafx.scene.control.Label;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.paint.Color;
import javafx.stage.Screen;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import javafx.stage.Window;
import javafx.util.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Exercises the overlay with real windows on an interactive desktop.
 *
 * @author Simon Tian
 */
@EnabledIfSystemProperty(named = "roachopia.uiTests", matches = "true")
@ExtendWith(JavaFxExtension.class)
class OverlayWindowTest {
    @Test
    void overlayTracksThePrimaryDisplayAndClosesWithTheController(@TempDir Path gameRoot) throws Exception {
        var settings = new SettingsStore(gameRoot, Boolean.getBoolean("roachopia.dev"));
        // Run the entire scenario on the FX thread and propagate failures to JUnit.
        FutureTask<Void> scenario = new FutureTask<>(() -> {
            Stage controller = new Stage();
            try {
                new RoachopiaApplication().start(controller, settings);
                Button show = button(controller, "显示覆盖层");
                Button hide = button(controller, "隐藏覆盖层");
                int limit = GameWorldConfig.DEFAULT.maxRoaches();
                Button spawn = button(controller, "投放蟑螂");
                Label population = assertInstanceOf(Label.class, controller.getScene().lookup("#population"));
                assertTrue(hide.isDisabled());
                assertTrue(spawn.isDisabled());
                assertEquals("当前数量  0 / " + limit, population.getText());
                show.fire();
                assertEquals("当前数量  1 / " + limit, population.getText());
                assertFalse(spawn.isDisabled());

                Stage overlay = Window.getWindows().stream()
                        .filter(window -> window != controller && window instanceof Stage)
                        .map(Stage.class::cast)
                        .filter(window -> window.getStyle() == StageStyle.TRANSPARENT)
                        .findFirst().orElseThrow();
                assertTrue(overlay.isAlwaysOnTop());
                assertFalse(overlay.isResizable());
                assertEquals(Color.TRANSPARENT, overlay.getScene().getFill());
                assertTrue(show.isDisabled());

                Rectangle2D bounds = Screen.getPrimary().getVisualBounds();
                assertEquals(bounds.getMinX(), overlay.getX(), 1);
                assertEquals(bounds.getMinY(), overlay.getY(), 1);
                assertEquals(bounds.getWidth(), overlay.getWidth(), 1);
                assertEquals(bounds.getHeight(), overlay.getHeight(), 1);

                var root = overlay.getScene().getRoot();
                assertEquals(6, root.getChildrenUnmodifiable().size());
                var toolbar = assertInstanceOf(javafx.scene.layout.HBox.class, root.lookup("#floating-toolbar"));
                assertEquals(80, toolbar.getHeight(), 1);
                assertEquals(bounds.getWidth() / 2, toolbar.getLayoutX() + toolbar.getWidth() / 2, 1);
                assertEquals(24, bounds.getHeight() - toolbar.getLayoutY() - toolbar.getHeight(), 1);
                assertEquals(3, toolbar.lookupAll(".tool-slot").size());
                assertEquals(6, toolbar.lookupAll(".button").size());
                checkSlot(toolbar, "combat", "拖鞋", "1", "拍击");
                checkSlot(toolbar, "cleaning", "纸巾", "2", "擦拭");
                checkSlot(toolbar, "collection", "镊子", "3", "夹起");
                Button close = assertInstanceOf(Button.class, root.lookup("#overlay-close"));
                assertEquals(32, close.getWidth(), 0.01);
                assertEquals(32, close.getHeight(), 0.01);
                assertEquals(16, close.getLayoutY(), 1);
                assertEquals(16, overlay.getScene().getWidth() - close.getLayoutX() - close.getWidth(), 1);
                Canvas canvas = assertInstanceOf(Canvas.class, root.getChildrenUnmodifiable().get(0));
                assertEquals(1, root.getChildrenUnmodifiable().stream().filter(Canvas.class::isInstance).count());
                var grip = assertInstanceOf(javafx.scene.Group.class, root.getChildrenUnmodifiable().get(3));
                assertFalse(grip.isManaged());
                assertFalse(grip.isVisible());
                assertTrue(grip.isMouseTransparent());
                var canister = assertInstanceOf(javafx.scene.Group.class, root.getChildrenUnmodifiable().get(4));
                assertFalse(canister.isManaged());
                assertFalse(canister.isVisible());
                assertTrue(canister.isMouseTransparent());
                assertEquals(bounds.getWidth(), canvas.getWidth(), 1);
                assertEquals(bounds.getHeight(), canvas.getHeight(), 1);
                double centerX = canvas.getWidth() / 2;
                double centerY = canvas.getHeight() / 2;
                var pixels = overlay.getScene().snapshot(null).getPixelReader();
                assertEquals(Color.TRANSPARENT, pixels.getColor(0, 0));
                // The first arrival starts offscreen instead of occupying the center.
                assertEquals(Color.TRANSPARENT, pixels.getColor((int) centerX, (int) centerY));
                assertTrue(pixels.getColor((int) close.getLayoutX() + 16, 32).isOpaque());
                assertEquals(Color.TRANSPARENT, pixels.getColor((int) close.getLayoutX(), 16));

                click(canvas, centerX, centerY);
                assertTrue(overlay.isShowing());

                root.resize(centerX, centerY);
                assertEquals(centerX, canvas.getWidth());
                assertEquals(centerY, canvas.getHeight());
                root.resize(centerX * 2, centerY * 2);

                var fps = assertInstanceOf(ChoiceBox.class, controller.getScene().lookup("#frame-rate"));
                assertEquals(60, fps.getValue());
                checkPerformancePanel(controller, overlay, canvas);
                fps.getSelectionModel().selectFirst();
                assertEquals(30, fps.getValue());
                assertLoopActivity(canvas, true);
                fps.getSelectionModel().selectLast();
                assertEquals(60, fps.getValue());
                spawn.fire();
                assertEquals("当前数量  2 / " + limit, population.getText());
                hide.fire();
                assertTrue(spawn.isDisabled());
                spawn.fire();
                assertEquals("当前数量  2 / " + limit, population.getText());
                assertLoopActivity(canvas, false);
                assertFalse(overlay.isShowing());
                show.fire();
                assertFalse(spawn.isDisabled());
                assertEquals("当前数量  2 / " + limit, population.getText());
                assertTrue(overlay.getScene().getAccelerators().containsKey(
                        settings.current().shortcut(InputAction.CANCEL_TOOL)));
                overlay.getScene().getRoot().fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED,
                        "", "", KeyCode.ESCAPE, false, false, false, false));
                assertTrue(overlay.isShowing());
                assertTrue(show.isDisabled());
                assertSame(canvas, root.getChildrenUnmodifiable().get(0));
                assertLoopActivity(canvas, true);
                close.fire();
                assertFalse(overlay.isShowing());
                show.fire();
                assertEquals("当前数量  2 / " + limit, population.getText());
                // Exercise the actual controller binding before the next animation pulse.
                for (int i = 2; i < limit; i++) {
                    spawn.fire();
                }
                assertTrue(spawn.isDisabled());
                spawn.fire();
                assertEquals("当前数量  " + limit + " / " + limit, population.getText());
                controller.close();
                assertLoopActivity(canvas, false);
                assertFalse(overlay.isShowing());
            } finally {
                controller.close();
            }
            return null;
        });
        Platform.runLater(scenario);
        scenario.get(15, TimeUnit.SECONDS);
    }

    @Test
    void restoresCustomCancelShortcutAlongsideDeveloperControls(@TempDir Path gameRoot) throws Exception {
        boolean developer = Boolean.getBoolean("roachopia.dev");
        var store = new SettingsStore(gameRoot, developer);
        store.save(store.current().withBinding(InputAction.CANCEL_TOOL, "CTRL+Q")
                .withBinding(InputAction.EJECT_CANISTER, "R")
                .withBinding(InputAction.SELECT_COMBAT, "F6"));
        var restored = new SettingsStore(gameRoot, developer);
        FutureTask<Void> scenario = new FutureTask<>(() -> {
            Stage controller = new Stage();
            try {
                new RoachopiaApplication().start(controller, restored);
                button(controller, "显示覆盖层").fire();
                Stage overlay = Window.getWindows().stream().filter(Stage.class::isInstance)
                        .map(Stage.class::cast).filter(stage -> stage.getStyle() == StageStyle.TRANSPARENT)
                        .findFirst().orElseThrow();
                var combat = assertInstanceOf(Button.class, overlay.getScene().lookup("#toolbar-combat"));
                assertEquals("F6", assertInstanceOf(Label.class, combat.lookup(".shortcut-key")).getText());
                assertTrue(combat.getTooltip().getText().contains("F6"));
                var shortcuts = overlay.getScene().getAccelerators();
                assertTrue(shortcuts.containsKey(new KeyCodeCombination(KeyCode.Q, KeyCodeCombination.CONTROL_DOWN)));
                assertFalse(shortcuts.containsKey(new KeyCodeCombination(KeyCode.ESCAPE)));
                assertTrue(shortcuts.containsKey(new KeyCodeCombination(KeyCode.R)));
                assertFalse(shortcuts.containsKey(new KeyCodeCombination(KeyCode.E)));
                var bar = toolbar();
                tap(bar, KeyCode.DIGIT1);
                assertSelected(bar, null);
                tap(bar, KeyCode.F6);
                assertSelected(bar, combat);
                tap(bar, KeyCode.ESCAPE);
                assertSelected(bar, combat);
                assertEquals(developer, shortcuts.containsKey(new KeyCodeCombination(KeyCode.F3)));
                overlay.getScene().getRoot().fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED,
                        "", "", KeyCode.Q, false, true, false, false));
                assertSelected(bar, null);
                assertTrue(overlay.isShowing());
            } finally {
                controller.close();
            }
            return null;
        });
        Platform.runLater(scenario);
        scenario.get(15, TimeUnit.SECONDS);
    }

    @Test
    void toolbarPersistsDragsAndFoldingWithoutChangingBindings(@TempDir Path gameRoot) throws Exception {
        var settings = new SettingsStore(gameRoot, false);
        settings.save(settings.current().withBinding(InputAction.SELECT_COMBAT, "F6"));
        FutureTask<Void> scenario = new FutureTask<>(() -> {
            Stage controller = new Stage();
            try {
                new RoachopiaApplication().start(controller, settings);
                button(controller, "显示覆盖层").fire();
                var bar = toolbar();
                double x = bar.getLayoutX();
                double y = bar.getLayoutY();
                var grip = (Button) bar.lookup("#toolbar-grip");
                gesture(grip, 2, 2);
                assertNull(settings.current().toolbar().anchor());
                gesture(grip, 40, -60);
                assertEquals(x + 40, bar.getLayoutX(), 1);
                assertEquals(y - 60, bar.getLayoutY(), 1);
                button(controller, "复位工具栏").fire();
                layout(bar);
                assertEquals(x, bar.getLayoutX(), 1);
                assertEquals(y, bar.getLayoutY(), 1);
                gesture(grip, -40, -60);
                var anchor = settings.current().toolbar().anchor();
                assertNotNull(anchor);
                ((Button) bar.lookup("#toolbar-fold")).fire();
                layout(bar);
                assertTrue(settings.current().toolbar().collapsed());
                assertEquals(anchor, settings.current().toolbar().anchor());
                assertEquals(56, bar.getWidth(), 1);
                assertEquals(56, bar.getHeight(), 1);
                assertEquals(1, bar.getChildren().size());
                gesture((Button) bar.lookup("#toolbar-toolbox"), -10000, -10000);
                assertTrue(settings.current().toolbar().collapsed());
                assertEquals(6, bar.getLayoutX(), 1);
                assertEquals(6, bar.getLayoutY(), 1);
                controller.close();

                Stage restarted = new Stage();
                try {
                    var restored = new SettingsStore(gameRoot, false);
                    new RoachopiaApplication().start(restarted, restored);
                    button(restarted, "显示覆盖层").fire();
                    bar = toolbar();
                    assertEquals(6, bar.getLayoutX(), 1);
                    assertEquals(6, bar.getLayoutY(), 1);
                    var box = (Button) bar.lookup("#toolbar-toolbox");
                    assertNotNull(box);
                    gesture(box, 3, 2);
                    layout(bar);
                    assertFalse(restored.current().toolbar().collapsed());
                    assertEquals(6, bar.getLayoutX(), 1);
                    assertEquals(80, bar.getHeight(), 1);
                    gesture((Button) bar.lookup("#toolbar-grip"), 10000, 10000);
                    var root = bar.getParent();
                    var before = restored.current().toolbar();
                    var bounds = root.getLayoutBounds();
                    root.resize(600, 350);
                    layout(bar);
                    assertTrue(bar.getLayoutX() + bar.getWidth() <= 600);
                    assertTrue(bar.getLayoutY() + bar.getHeight() <= 350);
                    assertEquals(before, restored.current().toolbar());
                    root.resize(bounds.getWidth(), bounds.getHeight());
                    layout(bar);
                    assertEquals(bounds.getWidth() - 6, bar.getLayoutX() + bar.getWidth(), 1);
                    ((Button) bar.lookup("#toolbar-fold")).fire();
                    layout(bar);
                    button(restarted, "复位工具栏").fire();
                    layout(bar);
                    assertEquals(x, bar.getLayoutX(), 1);
                    assertEquals(y, bar.getLayoutY(), 1);
                    var saved = new SettingsStore(gameRoot, false).current();
                    assertNull(saved.toolbar().anchor());
                    assertFalse(saved.toolbar().collapsed());
                    assertEquals("F6", saved.keyBindings().get(InputAction.SELECT_COMBAT));
                } finally {
                    restarted.close();
                }
            } finally {
                controller.close();
            }
            return null;
        });
        Platform.runLater(scenario);
        scenario.get(15, TimeUnit.SECONDS);
    }

    @Test
    void toolButtonsAndLocalKeysShareSelection(@TempDir Path gameRoot) throws Exception {
        var store = new SettingsStore(gameRoot, Boolean.getBoolean("roachopia.dev"));
        FutureTask<Void> scenario = new FutureTask<>(() -> {
            Stage controller = new Stage();
            try {
                new RoachopiaApplication().start(controller, store);
                button(controller, "显示覆盖层").fire();
                var bar = toolbar();
                var root = bar.getParent();
                var combat = (Button) bar.lookup("#toolbar-combat");
                var cleaning = (Button) bar.lookup("#toolbar-cleaning");
                var collection = (Button) bar.lookup("#toolbar-collection");
                assertSelected(bar, null);
                combat.fire();
                assertSelected(bar, combat);
                bar.applyCss();
                assertEquals(Color.web("#a5e2c1"), combat.getBackground().getFills().get(1).getFill());
                combat.fire();
                assertSelected(bar, null);
                key(root, KeyCode.DIGIT1, true);
                key(root, KeyCode.DIGIT1, true);
                assertSelected(bar, combat);
                key(root, KeyCode.DIGIT1, false);
                tap(root, KeyCode.DIGIT1);
                assertSelected(bar, null);
                tap(root, KeyCode.DIGIT2);
                assertSelected(bar, cleaning);
                collection.fire();
                assertSelected(bar, collection);
                tap(root, KeyCode.ESCAPE);
                assertSelected(bar, null);
                assertTrue(root.getScene().getWindow().isShowing());
                tap(root, KeyCode.DIGIT3);
                assertSelected(bar, collection);
                collection.fireEvent(new MouseEvent(MouseEvent.MOUSE_PRESSED, 0, 0, 0, 0,
                        MouseButton.SECONDARY, 1, false, false, false, false,
                        false, false, true, false, false, false, null));
                assertSelected(bar, null);

                combat.fire();
                ((Button) bar.lookup("#toolbar-fold")).fire();
                layout(bar);
                assertFalse(combat.getPseudoClassStates().contains(javafx.css.PseudoClass.getPseudoClass("selected")));
                tap(root, KeyCode.DIGIT2);
                layout(bar);
                assertFalse(store.current().toolbar().collapsed());
                assertSelected(bar, cleaning);
                button(controller, "复位工具栏").fire();
                assertSelected(bar, null);

                var grip = (Button) bar.lookup("#toolbar-grip");
                grip.fireEvent(new MouseEvent(MouseEvent.MOUSE_PRESSED, 1, 2, 1, 2, MouseButton.PRIMARY, 1,
                        false, false, false, false, true, false, false, false, false, false, null));
                tap(root, KeyCode.DIGIT1);
                assertSelected(bar, null);
                grip.fireEvent(new MouseEvent(MouseEvent.MOUSE_RELEASED, 1, 2, 1, 2, MouseButton.PRIMARY, 1,
                        false, false, false, false, false, false, false, false, false, false, null));
                key(root, KeyCode.DIGIT3, true);
                assertSelected(bar, collection);
                button(controller, "隐藏覆盖层").fire();
                button(controller, "显示覆盖层").fire();
                assertSelected(bar, null);
                tap(root, KeyCode.DIGIT3);
                assertSelected(bar, collection);
                assertFalse(controller.getScene().getAccelerators().containsKey(new KeyCodeCombination(KeyCode.DIGIT3)));
                assertTrue(root.getScene().getAccelerators().containsKey(new KeyCodeCombination(KeyCode.E)));
            } finally {
                controller.close();
            }
            return null;
        });
        Platform.runLater(scenario);
        scenario.get(15, TimeUnit.SECONDS);
    }

    @Test
    void captureCoversBlankPixelsUntilCancelled(@TempDir Path gameRoot) throws Exception {
        var settings = new SettingsStore(gameRoot, false);
        FutureTask<Void> scenario = new FutureTask<>(() -> {
            Stage controller = new Stage();
            try {
                new RoachopiaApplication().start(controller, settings);
                button(controller, "显示覆盖层").fire();
                var bar = toolbar();
                var scene = bar.getScene();
                var canvas = (Canvas) bar.getParent().getChildrenUnmodifiable().get(0);
                var combat = (Button) bar.lookup("#toolbar-combat");
                // No pulses occur during this sequence. The first roach is still offscreen.
                int x = (int) (scene.getWidth() / 2);
                int y = (int) (scene.getHeight() / 2);
                assertEquals(0, scene.snapshot(null).getPixelReader().getArgb(x, y) >>> 24);
                combat.fire();
                var active = scene.snapshot(null).getPixelReader();
                assertEquals(1, active.getArgb(x, y) >>> 24);
                assertEquals(1, active.getArgb(0, 0) >>> 24);
                assertEquals(1, active.getArgb(2 * x - 1, 2 * y - 1) >>> 24);
                click(canvas, x, y);
                assertSelected(bar, combat);
                canvas.fireEvent(new MouseEvent(MouseEvent.MOUSE_PRESSED, x, y, x, y,
                        MouseButton.SECONDARY, 1, false, false, false, false,
                        false, false, true, false, false, false, null));
                assertSelected(bar, null);
                assertEquals(0, scene.snapshot(null).getPixelReader().getArgb(x, y) >>> 24);
                combat.fire();
                ((Button) bar.lookup("#toolbar-fold")).fire();
                assertEquals(Color.TRANSPARENT, scene.getFill());
                tap(scene.getRoot(), KeyCode.DIGIT1);
                assertSelected(bar, combat);
                ((Button) scene.lookup("#overlay-close")).fire();
                assertFalse(scene.getWindow().isShowing());
                assertEquals(Color.TRANSPARENT, scene.getFill());
            } finally {
                controller.close();
            }
            return null;
        });
        Platform.runLater(scenario);
        scenario.get(15, TimeUnit.SECONDS);
    }

    @Test
    void shopUsesTheExistingOverlayAndNeverPausesTheWorld(@TempDir Path gameRoot) throws Exception {
        var store = new SettingsStore(gameRoot, false);
        FutureTask<Void> scenario = new FutureTask<>(() -> {
            var controller = new Stage();
            try {
                new RoachopiaApplication().start(controller, store);
                button(controller, "显示覆盖层").fire();
                var bar = toolbar();
                var root = bar.getParent();
                var shop = root.lookup("#shop-pane");
                var icon = (Button) bar.lookup("#toolbar-shop");
                var combat = (Button) bar.lookup("#toolbar-combat");
                assertFalse(shop.isVisible());
                combat.fire();
                assertSelected(bar, combat);
                icon.fire();
                layout(bar);
                assertTrue(shop.isVisible());
                assertSelected(bar, null);
                assertSame(shop, root.getChildrenUnmodifiable().get(5));
                assertEquals("0", ((Label) shop.lookup("#shop-balance")).getText());
                assertEquals(3, shop.lookupAll(".shop-card.locked").size());
                assertLoopActivity((Canvas) root.getChildrenUnmodifiable().get(0), true);
                ((Button) shop.lookup("#shop-close")).fire();
                assertTrue(shop.isMouseTransparent());
                waitForPulses(250);
                assertFalse(shop.isVisible());
                assertTrue(root.getScene().getWindow().isShowing());
                icon.fire();
                tap(root, KeyCode.DIGIT1);
                assertSelected(bar, combat);
                assertFalse(shop.isVisible());
                icon.fire();
                icon.fire();
                assertFalse(shop.isVisible());
                icon.fire();
                button(controller, "隐藏覆盖层").fire();
                assertFalse(shop.isVisible());
            } finally {
                controller.close();
            }
            return null;
        });
        Platform.runLater(scenario);
        scenario.get(15, TimeUnit.SECONDS);
    }

    @Test
    void shopShortcutHonorsRebindingRepeatAndHiddenOverlay(@TempDir Path gameRoot) throws Exception {
        var settings = new SettingsStore(gameRoot, false);
        settings.save(settings.current().withBinding(InputAction.TOGGLE_SHOP, "F7"));
        var scenario = new FutureTask<Void>(() -> {
            var controller = new Stage();
            try {
                new RoachopiaApplication().start(controller, new SettingsStore(gameRoot, false));
                var main = controller.getScene().getRoot();
                tap(main, KeyCode.F7);
                button(controller, "显示覆盖层").fire();
                var bar = toolbar();
                var shop = bar.getParent().lookup("#shop-pane");
                assertFalse(shop.isVisible());
                assertTrue(((Button) bar.lookup("#toolbar-shop")).getTooltip().getText().contains("F7"));
                tap(bar, KeyCode.B);
                assertFalse(shop.isVisible());
                tap(bar, KeyCode.DIGIT1);
                key(bar, KeyCode.F7, true);
                key(bar, KeyCode.F7, true);
                key(bar, KeyCode.F7, false);
                assertTrue(shop.isVisible());
                assertSelected(bar, null);
                tap(bar, KeyCode.ESCAPE);
                assertTrue(shop.isVisible());
                tap(main, KeyCode.F7);
                assertFalse(((ShopPane) shop).isOpen());
                ((Button) bar.lookup("#toolbar-fold")).fire();
                tap(bar, KeyCode.F7);
                assertTrue(shop.isVisible());
                assertTrue(bar.lookup("#toolbar-toolbox").isVisible());
            } finally {
                controller.close();
            }
            return null;
        });
        Platform.runLater(scenario);
        scenario.get(15, TimeUnit.SECONDS);
    }

    @Test
    void shopDragScalesRestoresAndResetsIndependently(@TempDir Path gameRoot) throws Exception {
        var settings = new SettingsStore(gameRoot, false);
        var scenario = new FutureTask<Void>(() -> {
            var controller = new Stage();
            var restarted = new Stage();
            try {
                new RoachopiaApplication().start(controller, settings);
                button(controller, "显示覆盖层").fire();
                var bar = toolbar();
                tap(bar, KeyCode.B);
                layout(bar);
                var shop = (ShopPane) bar.getParent().lookup("#shop-pane");
                assertTrue(shop.isVisible());
                var header = shop.lookup("#shop-header");
                gesture(header, 2, 2);
                assertNull(settings.current().shop().anchor());
                gesture(shop.lookup("#shop-close"), 80, 50);
                assertNull(settings.current().shop().anchor());
                if (!shop.isVisible()) {
                    tap(bar, KeyCode.B);
                }
                waitForPulses(250);
                shop.fit(1280, 800);
                var start = shop.localToParent(shop.getLayoutBounds());
                for (var type : java.util.List.of(MouseEvent.MOUSE_PRESSED, MouseEvent.MOUSE_DRAGGED)) {
                    double x = type == MouseEvent.MOUSE_PRESSED ? 480 : 540;
                    header.fireEvent(new MouseEvent(type, x, 45, x, 45, MouseButton.PRIMARY, 1,
                            false, false, false, false, true, false, false, true, false, false, null));
                }
                assertEquals(start.getMinX() + 60, shop.localToParent(shop.getLayoutBounds()).getMinX(), 1);
                assertNull(settings.current().shop().anchor());
                tap(bar, KeyCode.B);
                tap(bar, KeyCode.B);
                waitForPulses(250);
                assertEquals(start.getMinX(), shop.localToParent(shop.getLayoutBounds()).getMinX(), 1);
                assertNull(new SettingsStore(gameRoot, false).current().shop().anchor());
                gesture(header, 50, 30);
                var moved = shop.localToParent(shop.getLayoutBounds());
                assertEquals(start.getMinX() + 50, moved.getMinX(), 1);
                assertEquals(start.getMinY() + 30, moved.getMinY(), 1);
                var anchor = settings.current().shop().anchor();
                assertNotNull(anchor);
                ((Button) shop.lookup("#shop-tab-cleaning")).fire();
                shop.fit(640, 360);
                var tiny = shop.localToParent(shop.getLayoutBounds());
                assertTrue(tiny.getMinX() >= 0 && tiny.getMaxX() <= 640);
                assertTrue(tiny.getMinY() >= 0 && tiny.getMaxY() <= 360);
                assertEquals(anchor, settings.current().shop().anchor());
                waitForPulses(250);
                shop.fit(1280, 800);
                assertEquals(moved.getMinX(), shop.localToParent(shop.getLayoutBounds()).getMinX(), 1);
                gesture(header, 10000, 10000);
                var corner = shop.localToParent(shop.getLayoutBounds());
                assertEquals(1268, corner.getMaxX(), 1);
                assertEquals(788, corner.getMaxY(), 1);
                gesture(bar.lookup("#toolbar-grip"), -30, -45);
                var saved = settings.current();
                assertEquals(ShopCategory.CLEANING, saved.shop().category());
                controller.close();

                var restored = new SettingsStore(gameRoot, false);
                assertEquals(saved, restored.current());
                new RoachopiaApplication().start(restarted, restored);
                button(restarted, "显示覆盖层").fire();
                bar = toolbar();
                tap(bar, KeyCode.B);
                layout(bar);
                shop = (ShopPane) bar.getParent().lookup("#shop-pane");
                waitForPulses(250);
                shop.fit(1280, 800);
                assertEquals(1268, shop.localToParent(shop.getLayoutBounds()).getMaxX(), 1);
                assertTrue(((Button) shop.lookup("#shop-tab-cleaning")).getPseudoClassStates()
                        .contains(javafx.css.PseudoClass.getPseudoClass("current")));
                button(restarted, "复位商店").fire();
                waitForPulses(250);
                assertEquals(start.getMinX(), shop.localToParent(shop.getLayoutBounds()).getMinX(), 1);
                assertEquals(start.getMinY(), shop.localToParent(shop.getLayoutBounds()).getMinY(), 1);
                var reset = new SettingsStore(gameRoot, false).current();
                assertNull(reset.shop().anchor());
                assertEquals(saved.toolbar(), reset.toolbar());
                assertEquals(saved.shop().category(), reset.shop().category());
            } finally {
                controller.close();
                restarted.close();
            }
            return null;
        });
        Platform.runLater(scenario);
        scenario.get(20, TimeUnit.SECONDS);
    }

    @Test
    void disablingAnimationsPreservesInstantVisibilityAndPreferences(@TempDir Path gameRoot) throws Exception {
        var settings = new SettingsStore(gameRoot, false);
        settings.save(settings.current().withShop(new DesktopSettings.Shop(null, ShopCategory.COMBAT, false)));
        var scenario = new FutureTask<Void>(() -> {
            var controller = new Stage();
            try {
                new RoachopiaApplication().start(controller, settings);
                button(controller, "显示覆盖层").fire();
                var bar = toolbar();
                var shop = (ShopPane) bar.getParent().lookup("#shop-pane");
                tap(bar, KeyCode.B);
                assertEquals(1, shop.getOpacity());
                ((Button) shop.lookup("#shop-tab-cleaning")).fire();
                gesture(shop.lookup("#shop-header"), 35, 40);
                tap(bar, KeyCode.B);
                assertFalse(shop.isVisible());
                assertFalse(new SettingsStore(gameRoot, false).current().shop().animationsEnabled());
            } finally {
                controller.close();
            }
            return null;
        });
        Platform.runLater(scenario);
        scenario.get(15, TimeUnit.SECONDS);
    }

    @Test
    void reopeningDuringFadeKeepsTheFittedScaleAndClearsInputOnShutdown(@TempDir Path gameRoot) throws Exception {
        var settings = new SettingsStore(gameRoot, false);
        var scenario = new FutureTask<Void>(() -> {
            var controller = new Stage();
            try {
                new RoachopiaApplication().start(controller, settings);
                button(controller, "显示覆盖层").fire();
                var bar = toolbar();
                var shop = (ShopPane) bar.getParent().lookup("#shop-pane");
                shop.fit(640, 360);
                double fitted = shop.getScaleX();
                tap(bar, KeyCode.B);
                assertEquals(0, shop.getOpacity());
                waitForPulses(260);
                tap(bar, KeyCode.B);
                assertTrue(shop.isVisible());
                assertTrue(shop.isMouseTransparent());
                assertFalse(shop.isOpen());
                tap(bar, KeyCode.B);
                waitForPulses(260);
                assertTrue(shop.isOpen());
                assertFalse(shop.isMouseTransparent());
                assertEquals(1, shop.getOpacity());
                assertEquals(fitted, shop.getScaleX());
                assertNull(settings.current().shop().anchor());
                tap(bar, KeyCode.B);
                button(controller, "隐藏覆盖层").fire();
                assertFalse(shop.isVisible());
                assertFalse(shop.isOpen());
            } finally {
                controller.close();
            }
            return null;
        });
        Platform.runLater(scenario);
        scenario.get(15, TimeUnit.SECONDS);
    }

    private void assertSelected(javafx.scene.Parent bar, Button expected) {
        var fill = assertInstanceOf(Color.class, bar.getScene().getFill());
        assertEquals(expected == null ? 0 : 1.0 / 255, fill.getOpacity(), 1e-8);
        var selected = javafx.css.PseudoClass.getPseudoClass("selected");
        var slots = bar.lookupAll(".tool-slot");
        assertEquals(3, slots.size());
        for (var slot : slots) {
            assertEquals(slot == expected, slot.getPseudoClassStates().contains(selected), slot.getId());
        }
    }

    private void tap(javafx.scene.Node target, KeyCode code) {
        key(target, code, true);
        key(target, code, false);
    }

    private void key(javafx.scene.Node target, KeyCode code, boolean pressed) {
        target.fireEvent(new KeyEvent(pressed ? KeyEvent.KEY_PRESSED : KeyEvent.KEY_RELEASED,
                "", "", code, false, false, false, false));
    }

    private javafx.scene.layout.HBox toolbar() {
        return Window.getWindows().stream().filter(Stage.class::isInstance)
                .map(Stage.class::cast).filter(stage -> stage.getStyle() == StageStyle.TRANSPARENT)
                .map(stage -> (javafx.scene.layout.HBox) stage.getScene().lookup("#floating-toolbar"))
                .findFirst().orElseThrow();
    }

    private void layout(javafx.scene.layout.HBox bar) {
        bar.getParent().applyCss();
        bar.getParent().layout();
    }

    private void gesture(Node handle, double dx, double dy) {
        var point = handle.localToScene(handle.getLayoutBounds().getWidth() / 2, handle.getLayoutBounds().getHeight() / 2);
        for (var type : java.util.List.of(MouseEvent.MOUSE_PRESSED, MouseEvent.MOUSE_DRAGGED, MouseEvent.MOUSE_RELEASED)) {
            double x = point.getX() + (type == MouseEvent.MOUSE_PRESSED ? 0 : dx);
            double y = point.getY() + (type == MouseEvent.MOUSE_PRESSED ? 0 : dy);
            handle.fireEvent(new MouseEvent(type, x, y, x, y, MouseButton.PRIMARY, 1,
                    false, false, false, false, type != MouseEvent.MOUSE_RELEASED,
                    false, false, true, false, false, null));
        }
    }

    private void checkSlot(javafx.scene.Parent toolbar, String slot, String name, String key, String action) {
        var button = assertInstanceOf(Button.class, toolbar.lookup("#toolbar-" + slot));
        assertEquals(60, button.getWidth(), 1);
        assertEquals(60, button.getHeight(), 1);
        var badge = assertInstanceOf(Label.class, button.lookup(".shortcut-key"));
        assertEquals(key, badge.getText());
        assertTrue(badge.getWidth() < button.getWidth() / 2);
        assertTrue(badge.getLayoutX() > 24);
        var icon = assertInstanceOf(javafx.scene.image.ImageView.class, button.lookup(".image-view"));
        assertNotNull(icon.getImage());
        assertEquals(48, icon.getFitWidth());
        var tip = button.getTooltip();
        assertEquals(Duration.millis(500), tip.getShowDelay());
        assertTrue(tip.getText().contains(name));
        assertTrue(tip.getText().contains("Lv.1"));
        assertTrue(tip.getText().contains(action));
    }

    private void checkPerformancePanel(Stage controller, Stage overlay, Canvas canvas) {
        var shortcut = new KeyCodeCombination(KeyCode.F3);
        var root = overlay.getScene().getRoot();
        boolean developer = Boolean.getBoolean("roachopia.dev");
        assertEquals(developer, controller.getScene().getAccelerators().containsKey(shortcut));
        assertEquals(developer, overlay.getScene().getAccelerators().containsKey(shortcut));
        assertNull(root.lookup("#performance-panel"));
        pressF3(controller);
        if (!developer) {
            assertNull(root.lookup("#performance-panel"));
            return;
        }

        var panel = assertInstanceOf(javafx.scene.layout.VBox.class, root.lookup("#performance-panel"));
        assertTrue(panel.isMouseTransparent());
        assertEquals("1 / " + GameWorldConfig.DEFAULT.maxRoaches(), ((Label) panel.lookup("#performance-population")).getText());
        var nearby = (Label) panel.lookup("#performance-nearby");
        assertTrue(nearby.getText().matches("[01] 只"));
        var fps = (Label) panel.lookup("#performance-fps");
        assertTrue(fps.getText().endsWith(" / 60"));
        var limit = (ChoiceBox<?>) controller.getScene().lookup("#frame-rate");
        limit.getSelectionModel().selectFirst();
        assertEquals("— / 30", fps.getText());
        waitForPulses(1100);
        assertTrue(fps.getText().matches("[0-9]+[.][0-9] / 30"), fps.getText());
        assertEquals(16, panel.getLayoutX(), 1);
        assertEquals(16, panel.getLayoutY(), 1);
        assertTrue(((Label) panel.lookup("#performance-p99")).getText().endsWith(" ms"));
        assertSame(canvas, root.getChildrenUnmodifiable().get(0));
        limit.getSelectionModel().selectLast();
        assertEquals("— / 60", fps.getText());
        button(controller, "隐藏覆盖层").fire();
        pressF3(controller);
        button(controller, "显示覆盖层").fire();
        assertSame(panel, root.lookup("#performance-panel"));
        assertEquals("—", ((Label) panel.lookup("#performance-heap")).getText());
        assertEquals("— / 60", fps.getText());
        pressF3(overlay);
        assertNull(root.lookup("#performance-panel"));
        assertEquals(6, root.getChildrenUnmodifiable().size());
    }

    private void pressF3(Stage window) {
        window.getScene().getRoot().fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED,
                "", "", KeyCode.F3, false, false, false, false));
    }

    private void assertLoopActivity(Canvas canvas, boolean active) {
        // A live frame must erase this probe. A stopped loop must leave it untouched.
        var graphics = canvas.getGraphicsContext2D();
        graphics.setFill(Color.BLUE);
        graphics.fillRect(0, 0, 4, 4);

        waitForPulses(250);

        SnapshotParameters parameters = new SnapshotParameters();
        parameters.setFill(Color.TRANSPARENT);
        parameters.setViewport(new Rectangle2D(0, 0, 4, 4));
        var pixels = canvas.snapshot(parameters, null).getPixelReader();
        assertEquals(!active, Color.BLUE.equals(pixels.getColor(1, 1)));
    }

    private void waitForPulses(int millis) {
        // Yield to actual JavaFX pulses without blocking the application thread.
        PauseTransition delay = new PauseTransition(Duration.millis(millis));
        delay.setOnFinished(event -> Platform.exitNestedEventLoop(delay, null));
        delay.play();
        Platform.enterNestedEventLoop(delay);
    }

    private void click(Canvas canvas, double x, double y) {
        canvas.fireEvent(new MouseEvent(MouseEvent.MOUSE_CLICKED, x, y, 0, 0, MouseButton.PRIMARY, 1,
                false, false, false, false, false, false, false, true, false, true, null));
    }

    private Button button(Stage controller, String text) {
        return controller.getScene().getRoot().lookupAll(".button").stream()
                .map(Button.class::cast)
                .filter(button -> text.equals(button.getText()))
                .findFirst().orElseThrow();
    }
}
