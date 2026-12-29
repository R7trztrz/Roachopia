package com.r7trztrz.roachopia.desktop;

import com.r7trztrz.roachopia.core.cleaning.CleaningSystem;
import com.r7trztrz.roachopia.core.tool.ToolCategory;
import com.r7trztrz.roachopia.core.tool.ToolController;
import com.r7trztrz.roachopia.core.tool.ToolId;
import com.r7trztrz.roachopia.core.world.GameWorld;
import com.r7trztrz.roachopia.desktop.config.ToolCatalogLoader;
import com.r7trztrz.roachopia.desktop.i18n.ToolMessages;
import com.r7trztrz.roachopia.desktop.persistence.PlayerSession;
import com.r7trztrz.roachopia.desktop.settings.SettingsStore;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.util.Duration;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ChoiceBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.paint.Color;
import javafx.scene.image.ImageView;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyEvent;
import javafx.stage.Stage;
import javafx.stage.Window;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import java.awt.image.BufferedImage;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies developer controls in isolated sessions with real JavaFX stages.
 *
 * @author Simon Tian
 */
@EnabledIfSystemProperty(named = "roachopia.uiTests", matches = "true")
@ExtendWith(JavaFxExtension.class)
class DeveloperWindowTest {
    @Test
    void normalModeHasNoDeveloperControls(@TempDir Path root) throws Exception {
        run(root, false, main -> {
            assertFalse(main.getScene().getAccelerators().containsKey(new KeyCodeCombination(KeyCode.F4)));
            assertFalse(main.getScene().getRoot().lookupAll(".button").stream()
                    .anyMatch(node -> ((Button) node).getText().contains("F4")));
            pressF4(main);
            assertTrue(Window.getWindows().stream().noneMatch(w -> w.getScene().lookup("#developer-tools") != null));
        });
    }

    @Test
    void switchesAllSlotsAndRespectsPopulationLimit(@TempDir Path root) throws Exception {
        run(root, true, main -> {
            pressF4(main);
            Stage debug = find("#developer-tools");
            assertEquals("金币余额  0", ((Label) debug.getScene().lookup("#dev-balance")).getText());
            assertTrue(((Button) debug.getScene().lookup("#dev-spawn-10")).isDisabled());
            assertNotNull(debug.getScene().lookup("#dev-canisters"));
            assertTrue(((Label) debug.getScene().lookup("#dev-hand-load")).getText().contains("0 / 10"));
            assertTrue(((Label) debug.getScene().lookup("#dev-power-load")).getText().contains("0 / 20"));
            button(main, "显示覆盖层").fire();
            var overlay = find("#floating-toolbar");
            for (String slot : new String[]{"combat", "cleaning", "collection"}) {
                var picker = (ChoiceBox<?>) debug.getScene().lookup("#dev-" + slot);
                var tool = (Button) overlay.getScene().lookup("#toolbar-" + slot);
                assertEquals(5, picker.getItems().size());
                assertEquals(0, picker.getSelectionModel().getSelectedIndex());
                for (int level = 1; level <= 5; level++) {
                    picker.getSelectionModel().select(level - 1);
                    assertTrue(tool.getTooltip().getText().contains("Lv." + level));
                    assertNotNull(((ImageView) tool.lookup(".image-view")).getImage());
                }
            }
            assertTrue(debug.getScene().getRoot().lookupAll(".check-box").stream()
                    .noneMatch(node -> ((CheckBox) node).isSelected()));
            var spawn = (Button) debug.getScene().lookup("#dev-spawn-50");
            spawn.fire();
            spawn.fire();
            assertTrue(spawn.isDisabled());
            saveSnapshot(debug.getScene().snapshot(null), "dev-inventory.png");
            assertTrue(((Label) main.getScene().lookup("#population")).getText().contains("100 / 100"));
            ((Button) debug.getScene().lookup("#dev-clear")).fire();
            assertFalse(spawn.isDisabled());
            assertTrue(((Label) debug.getScene().lookup("#dev-counts")).getText().contains("0 / 100"));
            assertTrue(((Button) overlay.getScene().lookup("#toolbar-combat")).getTooltip().getText().contains("Lv.5"));
            var collection = (ChoiceBox<?>) debug.getScene().lookup("#dev-collection");
            ((Button) debug.getScene().lookup("#dev-add-coins")).fire();
            assertTrue(((Label) debug.getScene().lookup("#dev-balance")).getText().contains("1000"));
            ((Button) debug.getScene().lookup("#dev-reset-progress")).fire();
            assertEquals(1, collection.getItems().size());
            assertEquals("金币余额  0", ((Label) debug.getScene().lookup("#dev-balance")).getText());
            assertTrue(((Button) overlay.getScene().lookup("#toolbar-collection")).getTooltip().getText().contains("Lv.1"));
            ((Button) debug.getScene().lookup("#dev-unlock")).fire();
            assertEquals(5, collection.getItems().size());
            assertEquals(0, collection.getSelectionModel().getSelectedIndex());
            pressF4(debug);
            assertFalse(debug.isShowing());
            pressF4(overlay);
            assertTrue(debug.isShowing());
            main.close();
            assertFalse(debug.isShowing());
        });
    }

    @Test
    void hiddenOverlayProgressSurvivesImmediateExitAndRestart(@TempDir Path root) throws Exception {
        run(root, true, main -> {
            pressF4(main);
            var scene = find("#developer-tools").getScene();
            ((Button) scene.lookup("#dev-reset-progress")).fire();
            ((Button) scene.lookup("#dev-add-coins")).fire();
        });
        run(root, true, main -> {
            pressF4(main);
            var scene = find("#developer-tools").getScene();
            assertEquals("金币余额  1000", ((Label) scene.lookup("#dev-balance")).getText());
            assertEquals(1, ((ChoiceBox<?>) scene.lookup("#dev-collection")).getItems().size());
        });
    }

    @Test
    void shopUpdatesBothWindowsAndRestoresPurchasesAndFreeSwitches(@TempDir Path root) throws Exception {
        run(root, true, main -> {
            pressF4(main);
            var debug = find("#developer-tools").getScene();
            ((Button) debug.lookup("#dev-reset-progress")).fire();
            ((Button) debug.lookup("#dev-add-coins")).fire();
            button(main, "显示覆盖层").fire();
            var overlay = find("#floating-toolbar").getScene();
            ((Button) overlay.lookup("#toolbar-shop")).fire();
            ((ToggleButton) overlay.lookup("#shop-card-2")).fire();
            ((Button) overlay.lookup("#shop-action")).fire();
            assertEquals("500", ((Label) overlay.lookup("#shop-balance")).getText());
            assertEquals("金币余额  500", ((Label) debug.lookup("#dev-balance")).getText());
            var picker = (ChoiceBox<?>) debug.lookup("#dev-combat");
            assertEquals(2, picker.getItems().size());
            assertEquals(1, picker.getSelectionModel().getSelectedIndex());
            assertTrue(((Button) overlay.lookup("#toolbar-combat")).getTooltip().getText().contains("苍蝇拍"));
            assertTrue(overlay.lookup("#shop-pane").isVisible());
            assertEquals(Color.TRANSPARENT, overlay.getFill());
            assertFalse(overlay.lookup("#shop-proceeds").isVisible());
        });
        run(root, true, main -> {
            button(main, "显示覆盖层").fire();
            var overlay = find("#floating-toolbar").getScene();
            var combat = (Button) overlay.lookup("#toolbar-combat");
            assertTrue(combat.getTooltip().getText().contains("苍蝇拍"));
            ((Button) overlay.lookup("#toolbar-shop")).fire();
            assertTrue(((ToggleButton) overlay.lookup("#shop-card-2")).isSelected());
            ((ToggleButton) overlay.lookup("#shop-card-1")).fire();
            ((Button) overlay.lookup("#shop-action")).fire();
            assertTrue(combat.getTooltip().getText().contains("拖鞋"));
            assertEquals("500", ((Label) overlay.lookup("#shop-balance")).getText());
            assertEquals(Color.TRANSPARENT, overlay.getFill());
        });
        run(root, true, main -> {
            pressF4(main);
            var debug = find("#developer-tools").getScene();
            var picker = (ChoiceBox<?>) debug.lookup("#dev-combat");
            assertEquals(2, picker.getItems().size());
            assertEquals(0, picker.getSelectionModel().getSelectedIndex());
            assertEquals("金币余额  500", ((Label) debug.lookup("#dev-balance")).getText());
        });
    }

    @Test
    void economyControlsValidateAmountsAndKeepTheShopInSync(@TempDir Path root) throws Exception {
        run(root, true, main -> {
            pressF4(main);
            var debug = find("#developer-tools").getScene();
            button(main, "显示覆盖层").fire();
            var overlay = find("#floating-toolbar").getScene();
            ((Button) overlay.lookup("#toolbar-shop")).fire();
            ((Button) debug.lookup("#dev-reset-progress")).fire();
            assertEquals("已恢复初始进度", ((Label) overlay.lookup("#shop-message")).getText());
            var balance = (Label) overlay.lookup("#shop-balance");
            var amount = (TextField) debug.lookup("#dev-amount");
            var error = debug.lookup("#dev-economy-error");
            var set = (Button) debug.lookup("#dev-set-balance");
            for (var bad : new String[]{"", "-4", "1.2", "999999999999999999999"}) {
                amount.setText(bad);
                set.fire();
                assertTrue(error.isVisible());
                assertEquals("0", balance.getText());
            }
            amount.setText("500");
            set.fire();
            assertFalse(error.isVisible());
            assertEquals("500", balance.getText());
            ((ToggleButton) overlay.lookup("#shop-card-2")).fire();
            ((Button) overlay.lookup("#shop-action")).fire();
            assertEquals("0", balance.getText());
            assertEquals("-500", ((Label) overlay.lookup("#shop-delta")).getText());
            assertEquals("已购买并装备 · 苍蝇拍", ((Label) overlay.lookup("#shop-message")).getText());
            // The replacement button's skin attaches its graphic on the next CSS pass.
            overlay.getRoot().applyCss();
            overlay.getRoot().layout();
            var revealed = (ToggleButton) overlay.lookup("#shop-card-3");
            assertEquals(1, revealed.getGraphic().lookupAll(".unlock-mask").size());
            var delay = new PauseTransition(Duration.millis(550));
            delay.setOnFinished(event -> Platform.exitNestedEventLoop(delay, null));
            delay.play();
            Platform.enterNestedEventLoop(delay);
            assertTrue(revealed.getGraphic().lookupAll(".unlock-mask").isEmpty());
            assertEquals(1, revealed.lookup(".shop-name").getOpacity());
            assertTrue(overlay.lookup("#shop-message").isVisible());
            var parameters = new javafx.scene.SnapshotParameters();
            parameters.setFill(Color.TRANSPARENT);
            saveSnapshot(overlay.lookup("#shop-pane").snapshot(parameters, null), "shop-feedback.png");
            var summary = (Label) debug.lookup("#dev-upgrade-cost");
            assertTrue(summary.getText().contains("329,500"));
            ((Button) debug.lookup("#dev-fund")).fire();
            assertEquals("329,500", balance.getText());
            assertEquals("+329,500", ((Label) overlay.lookup("#shop-delta")).getText());
            assertEquals("已补足试购金币", ((Label) overlay.lookup("#shop-message")).getText());
            ((Button) debug.lookup("#dev-add-10k")).fire();
            ((Button) debug.lookup("#dev-add-100k")).fire();
            ((Button) debug.lookup("#dev-fund")).fire();
            assertEquals("439,500", balance.getText());
            ((Button) debug.lookup("#dev-clear-coins")).fire();
            assertEquals("0", balance.getText());
            assertTrue(summary.getText().contains("4 / 15"));
            ((Button) debug.lookup("#dev-unlock")).fire();
            assertTrue(summary.getText().contains("15 / 15"));
            assertEquals("0", balance.getText());
            assertTrue(overlay.getRoot().lookupAll(".unlock-mask").isEmpty());
            ((Button) overlay.lookup("#shop-close")).fire();
            assertFalse(overlay.lookup("#shop-message").isVisible());
            assertFalse(overlay.lookup("#shop-delta").isVisible());
        });
    }

    @Test
    void ordinarySalesFundAnUpgradeThatSurvivesClosingDuringFeedback(@TempDir Path root) throws Exception {
        var catalog = ToolCatalogLoader.load();
        var world = new GameWorld(800, 600);
        // Earn the budget through normal pickup and settlement, without a developer wallet.
        try (var session = PlayerSession.open(root, false, catalog, () -> fail(), error -> fail(error)).orElseThrow()) {
            var tools = new ToolController(session.player(), world, intake -> fail());
            tools.toggle(ToolCategory.COLLECTION);
            for (int i = 0; i < 81; i++) {
                var target = world.spawnRoach().orElseThrow();
                target.reposition(300, 200, 0);
                world.killRoach(target.id(), ToolId.SLIPPER, true).orElseThrow();
                world.update(.25);
                assertTrue(tools.press(300, 200));
                assertTrue(tools.sellCarried());
                assertFalse(tools.sellCarried());
                tools.release();
            }
            assertEquals(405, session.player().wallet().balance());
            assertTrue(world.corpses().isEmpty());
            assertEquals(81, world.stains().size());
        }
        run(root, false, main -> {
            button(main, "显示覆盖层").fire();
            var overlay = find("#floating-toolbar").getScene();
            ((Button) overlay.lookup("#toolbar-shop")).fire();
            ((Button) overlay.lookup("#shop-tab-cleaning")).fire();
            ((ToggleButton) overlay.lookup("#shop-card-2")).fire();
            ((Button) overlay.lookup("#shop-action")).fire();
            assertEquals("5", ((Label) overlay.lookup("#shop-balance")).getText());
        });
        try (var restored = PlayerSession.open(root, false, catalog, () -> fail(), error -> fail(error)).orElseThrow()) {
            assertEquals(5, restored.player().wallet().balance());
            // The new desktop starts empty. Only the purchased equipment carries over.
            var fresh = new GameWorld(800, 600);
            var target = fresh.spawnRoach().orElseThrow();
            target.reposition(300, 200, 0);
            fresh.killRoach(target.id(), ToolId.SLIPPER, true).orElseThrow();
            var tools = new ToolController(restored.player(), fresh, intake -> fail());
            var cleaning = new CleaningSystem(fresh, event -> {});
            tools.toggle(ToolCategory.CLEANING);
            assertTrue(tools.press(100, 200));
            assertEquals(ToolId.SPONGE, tools.activeContinuousTool().orElseThrow().id());
            tools.moveTo(500, 200);
            tools.moveTo(100, 200);
            cleaning.drainMotion(tools);
            assertEquals(1, fresh.stains().size());
            tools.moveTo(500, 200);
            tools.release();
            cleaning.drainMotion(tools);
            assertTrue(fresh.stains().isEmpty());
            assertEquals(1, fresh.corpses().size());
            assertEquals(5, restored.player().wallet().balance());
        }
    }

    @Test
    void allTwelvePurchasesReachTheToolbarAndSurviveAnImmediateRestart(@TempDir Path root) throws Exception {
        var catalog = ToolCatalogLoader.load();
        run(root, true, main -> {
            pressF4(main);
            var debug = find("#developer-tools").getScene();
            ((Button) debug.lookup("#dev-reset-progress")).fire();
            ((Button) debug.lookup("#dev-fund")).fire();
            button(main, "显示覆盖层").fire();
            var overlay = find("#floating-toolbar").getScene();
            ((Button) overlay.lookup("#toolbar-shop")).fire();
            long budget = 330_000;
            for (var category : ToolCategory.values()) {
                String slot = category.name().toLowerCase(java.util.Locale.ROOT);
                ((Button) overlay.lookup("#shop-tab-" + slot)).fire();
                var picker = (ChoiceBox<?>) debug.lookup("#dev-" + slot);
                for (var tool : catalog.toolsIn(category)) {
                    if (tool.level() > 1) {
                        ((ToggleButton) overlay.lookup("#shop-card-" + tool.level())).fire();
                        var action = (Button) overlay.lookup("#shop-action");
                        assertFalse(action.isDisabled());
                        action.fire();
                        budget -= tool.price();
                        assertTrue(overlay.lookup("#shop-action").isDisabled());
                    }
                    assertEquals(String.format(java.util.Locale.US, "%,d", budget),
                            ((Label) overlay.lookup("#shop-balance")).getText());
                    assertEquals(tool.level(), picker.getItems().size());
                    assertEquals(tool.level() - 1, picker.getSelectionModel().getSelectedIndex());
                    var toolbar = (Button) overlay.lookup("#toolbar-" + slot);
                    assertTrue(toolbar.getTooltip().getText().contains(ToolMessages.name(tool.id())));
                }
            }
            assertEquals(0, budget);
        });
        run(root, true, main -> {
            pressF4(main);
            var debug = find("#developer-tools").getScene();
            button(main, "显示覆盖层").fire();
            var overlay = find("#floating-toolbar").getScene();
            for (String slot : new String[]{"combat", "cleaning", "collection"}) {
                var picker = (ChoiceBox<?>) debug.lookup("#dev-" + slot);
                assertEquals(5, picker.getItems().size());
                assertEquals(4, picker.getSelectionModel().getSelectedIndex());
                ((Button) overlay.lookup("#toolbar-shop")).fire();
                assertEquals("0", ((Label) overlay.lookup("#shop-balance")).getText());
                assertTrue(((ToggleButton) overlay.lookup("#shop-card-5")).isSelected());
                ((Button) overlay.lookup("#toolbar-" + slot)).fire();
                assertFalse(overlay.lookup("#shop-pane").isVisible());
                assertNotEquals(Color.TRANSPARENT, overlay.getFill());
            }
        });
    }

    @Test
    void hiddenOverlayQueuesWithoutSpawningAndBothClearActionsWork(@TempDir Path root) throws Exception {
        run(root, true, main -> {
            pressF4(main);
            var debug = find("#developer-tools").getScene();
            var pending = (Label) main.getScene().lookup("#pending-spawns");
            var clear = (Button) main.getScene().lookup("#clear-queue");
            var add = (Button) debug.lookup("#dev-queue-100");
            var stats = (Label) debug.lookup("#dev-queue-stats");
            assertTrue(clear.isDisabled());
            add.fire();
            ((Button) debug.lookup("#dev-queue-1000")).fire();
            assertEquals("待投放  1000", pending.getText());
            assertTrue(stats.getText().contains("累计丢弃 100 只"));
            saveSnapshot(main.getScene().getRoot().snapshot(null, null), "main-queue.png");
            saveSnapshot(debug.lookup("#developer-tools").snapshot(null, null), "dev-queue.png");
            ((Button) main.getScene().lookup("#open-interaction-settings")).fire();
            var settings = find("#interaction-settings").getScene();
            ((TextField) settings.lookup("#capacity")).setText("50");
            ((CheckBox) settings.lookup("#instant")).fire();
            ((Button) settings.lookup("#save-rules")).fire();
            assertEquals("待投放  50", pending.getText());
            assertTrue(stats.getText().contains("瞬间投放"));
            assertTrue(stats.getText().contains("累计丢弃 1050 只"));
            ((Button) debug.lookup("#dev-queue-clear")).fire();
            assertTrue(clear.isDisabled());
            add.fire();
            button(main, "显示覆盖层").fire();
            clear.fire();
            assertTrue(clear.isDisabled());
            assertTrue(((Label) main.getScene().lookup("#population")).getText().contains("1 / 100"));
            add.fire();
            ((Button) debug.lookup("#dev-clear")).fire();
            assertTrue(clear.isDisabled());
            assertTrue(((Label) main.getScene().lookup("#population")).getText().contains("0 / 100"));
        });
    }

    @Test
    void populationLimitChangesImmediatelyWithoutRemovingResidents(@TempDir Path root) throws Exception {
        run(root, true, main -> {
            pressF4(main);
            var debug = find("#developer-tools").getScene();
            button(main, "显示覆盖层").fire();
            var spawn = (Button) debug.lookup("#dev-spawn-10");
            var manual = button(main, "投放蟑螂");
            var count = (Label) main.getScene().lookup("#population");
            var stats = (Label) debug.lookup("#dev-counts");
            spawn.fire();
            for (int limit : new int[]{5, 11, 12}) {
                ((Button) main.getScene().lookup("#open-interaction-settings")).fire();
                var scene = find("#interaction-settings").getScene();
                ((TextField) scene.lookup("#max-roaches")).setText(Integer.toString(limit));
                ((Button) scene.lookup("#save-rules")).fire();
                assertEquals("当前数量  11 / " + limit, count.getText());
                assertTrue(stats.getText().contains("11 / " + limit));
                assertEquals(limit <= 11, manual.isDisabled());
                assertEquals(limit <= 11, spawn.isDisabled());
            }
            spawn.fire();
            assertEquals("当前数量  12 / 12", count.getText());
        });
        assertEquals(12, new SettingsStore(root, true).current().spawn().maxRoaches());
    }

    @Test
    void liveSettingsValidatePersistAndCancel(@TempDir Path root) throws Exception {
        run(root, false, main -> {
            var open = (Button) main.getScene().lookup("#open-interaction-settings");
            open.fire();
            var window = find("#interaction-settings");
            var scene = window.getScene();
            var chats = (TextField) scene.lookup("#danmaku");
            var gold = (TextField) scene.lookup("#gold");
            var save = (Button) scene.lookup("#save-rules");
            assertNull(scene.lookup("#spawn-preview"));
            assertEquals("1", chats.getText());
            assertEquals("1", gold.getText());
            saveSnapshot(scene.getRoot().snapshot(null, null), "interaction-settings.png");
            for (var node : scene.getRoot().lookupAll(".label")) {
                var label = (Label) node;
                assertTrue(label.getWidth() + 1 >= label.prefWidth(-1), label.getText());
            }
            assertTrue(scene.lookup("#gold-minus").isDisabled());
            ((Button) scene.lookup("#danmaku-plus")).fire();
            assertEquals("2", chats.getText());
            for (String invalid : new String[]{"", "0", "-1", "1.5", "abc", "9223372036854775808"}) {
                gold.setText(invalid);
                assertTrue(save.isDisabled());
                assertFalse(((Label) scene.lookup("#rules-notice")).getText().isBlank());
            }
            gold.setText("100");
            var capacity = (TextField) scene.lookup("#capacity");
            var rate = (TextField) scene.lookup("#rate");
            assertEquals("1000", capacity.getText());
            assertEquals("10", rate.getText());
            var maximum = (TextField) scene.lookup("#max-roaches");
            var warning = scene.lookup("#population-warning");
            assertEquals("100", maximum.getText());
            assertFalse(warning.isVisible());
            maximum.setText("0");
            assertTrue(save.isDisabled());
            maximum.setText("101");
            assertTrue(warning.isVisible());
            assertFalse(save.isDisabled());
            saveSnapshot(scene.getRoot().snapshot(null, null), "interaction-warning.png");
            maximum.setText("501");
            assertTrue(save.isDisabled());
            maximum.setText("500");
            assertTrue(scene.lookup("#max-roaches-plus").isDisabled());
            capacity.setText("100001");
            assertTrue(save.isDisabled());
            capacity.setText("100000");
            assertTrue(scene.lookup("#capacity-plus").isDisabled());
            rate.setText("101");
            assertTrue(save.isDisabled());
            rate.setText("100");
            assertTrue(scene.lookup("#rate-plus").isDisabled());
            assertFalse(save.isDisabled());
            capacity.setText("0");
            assertTrue(save.isDisabled());
            capacity.setText("500");
            rate.setText("-1");
            assertTrue(save.isDisabled());
            rate.setText("7");
            ((CheckBox) scene.lookup("#instant")).fire();
            assertTrue(rate.isDisabled());
            assertFalse(save.isDisabled());
            save.fire();
            assertFalse(window.isShowing());
            open.fire();
            var reopened = find("#interaction-settings").getScene();
            assertEquals("100", ((TextField) reopened.lookup("#gold")).getText());
            assertEquals("500", ((TextField) reopened.lookup("#capacity")).getText());
            assertEquals("7", ((TextField) reopened.lookup("#rate")).getText());
            assertTrue(reopened.lookup("#rate").isDisabled());
            ((Button) reopened.lookup("#reset-rules")).fire();
            assertFalse(reopened.lookup("#rate").isDisabled());
            assertEquals("100", ((TextField) reopened.lookup("#max-roaches")).getText());
            assertFalse(reopened.lookup("#population-warning").isVisible());
            assertEquals("1", ((TextField) reopened.lookup("#gold")).getText());
            ((Button) reopened.lookup("#cancel-rules")).fire();
        });
        var persisted = new SettingsStore(root, false).current().interaction();
        assertEquals(2, persisted.danmakuPerRoach());
        assertEquals(100, persisted.goldSeedsPerRoach());
        assertEquals(1, new SettingsStore(root, true).current().interaction().danmakuPerRoach());
    }

    private void saveSnapshot(javafx.scene.image.WritableImage shot, String file) {
        var preview = new BufferedImage((int) shot.getWidth(), (int) shot.getHeight(), BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < preview.getHeight(); y++) {
            for (int x = 0; x < preview.getWidth(); x++) {
                preview.setRGB(x, y, shot.getPixelReader().getArgb(x, y));
            }
        }
        assertDoesNotThrow(() -> ImageIO.write(preview, "png", Path.of("target", file).toFile()));
    }

    private void run(Path root, boolean developer, java.util.function.Consumer<Stage> check) throws Exception {
        var store = new SettingsStore(root, developer);
        FutureTask<Void> scenario = new FutureTask<>(() -> {
            var main = new Stage();
            try {
                new RoachopiaApplication().start(main, store);
                check.accept(main);
            } finally {
                main.close();
            }
            return null;
        });
        Platform.runLater(scenario);
        scenario.get(15, TimeUnit.SECONDS);
    }

    private Stage find(String selector) {
        return Window.getWindows().stream().filter(Stage.class::isInstance).map(Stage.class::cast)
                .filter(stage -> stage.getScene().lookup(selector) != null).findFirst().orElseThrow();
    }

    private Button button(Stage main, String text) {
        return main.getScene().getRoot().lookupAll(".button").stream().map(Button.class::cast)
                .filter(button -> text.equals(button.getText())).findFirst().orElseThrow();
    }

    private void pressF4(Stage stage) {
        stage.getScene().getRoot().fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED,
                "", "", KeyCode.F4, false, false, false, false));
    }
}
