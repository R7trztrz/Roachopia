package com.r7trztrz.roachopia.desktop.overlay;

import com.r7trztrz.roachopia.core.economy.DeveloperProgress;
import com.r7trztrz.roachopia.core.tool.ToolCatalog;
import com.r7trztrz.roachopia.core.tool.ToolCategory;
import com.r7trztrz.roachopia.core.tool.ToolController;
import com.r7trztrz.roachopia.core.tool.ToolSpec;
import com.r7trztrz.roachopia.core.world.GameWorld;
import com.r7trztrz.roachopia.desktop.i18n.I18n;
import com.r7trztrz.roachopia.desktop.i18n.ToolMessages;
import javafx.beans.binding.Bindings;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ChoiceBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.Screen;
import javafx.stage.Stage;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Developer controls for the isolated sandbox player and the current desktop.
 *
 * @author Simon Tian
 */
final class DeveloperWindow {
    private final Stage stage = new Stage();
    private final List<Runnable> reload = new ArrayList<>();
    private final Label counts = new Label();
    private final CollectionInspector inventory;
    private final EconomyInspector economy;
    private double nextInventoryUpdate;
    private boolean wasDragging;
    private final Label pointer = new Label();
    private final Label balance = new Label();
    private long lastBalance = -1;
    private PointerZone lastZone;
    private boolean lastVacuum;
    private int lastCount;
    private int lastCapacity;
    private final DebugGuides guides = new DebugGuides();
    private int alive = -1;
    private int lastLimit;
    private int corpses;
    private int stains;

    DeveloperWindow(OverlayWindow overlay, ToolCatalog catalog, DeveloperProgress sandbox, Runnable clear) {
        var equipment = sandbox.player().equipment();
        stage.setTitle(I18n.DEVELOPER.text("title"));
        stage.setAlwaysOnTop(true);
        stage.setResizable(false);

        var slots = new GridPane();
        slots.setHgap(14);
        slots.setVgap(9);
        for (var category : ToolCategory.values()) {
            var choices = catalog.toolsIn(category);
            var picker = new ChoiceBox<String>();
            picker.setId("dev-" + category.name().toLowerCase(Locale.ROOT));
            picker.setPrefWidth(210);
            reload.add(() -> {
                picker.setOnAction(null);
                var owned = choices.stream().filter(tool -> equipment.owns(tool.id())).toList();
                picker.getItems().setAll(owned.stream()
                        .map(tool -> I18n.DEVELOPER.format("equipment.tool", tool.level(), ToolMessages.name(tool.id())))
                        .toList());
                picker.getSelectionModel().select(owned.indexOf(equipment.equipped(category)));
                picker.setOnAction(event -> {
                    int index = picker.getSelectionModel().getSelectedIndex();
                    if (index >= 0) {
                        overlay.applyDeveloperChange(() -> equipment.equip(owned.get(index).id()), false);
                    }
                });
            });
            var label = new Label(ToolMessages.categoryName(category));
            label.setLabelFor(picker);
            slots.addRow(slots.getRowCount(), label, picker);
        }

        reloadEquipment();
        economy = new EconomyInspector(sandbox, overlay, this::reloadEquipment);
        counts.setId("dev-counts");
        balance.setId("dev-balance");
        var actions = new HBox(7);
        for (int amount : new int[]{1, 10, 50}) {
            Button spawn = new Button("+" + amount);
            spawn.setId("dev-spawn-" + amount);
            spawn.disableProperty().bind(overlay.showingProperty().not()
                    .or(overlay.populationProperty().greaterThanOrEqualTo(overlay.maxRoachesProperty())));
            spawn.setOnAction(event -> overlay.spawnRoaches(amount));
            actions.getChildren().add(spawn);
            HBox.setHgrow(spawn, Priority.ALWAYS);
            spawn.setMaxWidth(Double.MAX_VALUE);
        }
        Button reset = new Button(I18n.DEVELOPER.text("clear"));
        reset.setId("dev-clear");
        reset.getStyleClass().add("clear");
        reset.setOnAction(event -> clear.run());
        actions.getChildren().add(reset);

        var options = new GridPane();
        options.setHgap(20);
        options.setVgap(10);
        int index = 0;
        for (var guide : DebugGuides.Guide.values()) {
            var option = new CheckBox(guide.label);
            option.setId("dev-" + guide.name().toLowerCase(Locale.ROOT));
            option.setOnAction(event -> guides.set(guide, option.isSelected()));
            options.add(option, index % 2, index / 2);
            index++;
        }
        inventory = new CollectionInspector(catalog);
        var root = new VBox(5, heading(I18n.DEVELOPER.text("equipment")), slots,
                heading(I18n.DEVELOPER.text("economy")), balance, economy,
                heading(I18n.DEVELOPER.text("desktop")), counts, pointer, actions,
                heading(I18n.DEVELOPER.text("queue")), queueControls(overlay.arrivals()),
                heading(I18n.DEVELOPER.text("inventory")), inventory,
                heading(I18n.DEVELOPER.text("guides")), options);
        root.setId("developer-tools");
        var scroll = new ScrollPane(root);
        scroll.setFitToWidth(true);
        scroll.setPrefViewportWidth(378);
        scroll.setPrefViewportHeight(Math.min(804, Screen.getPrimary().getVisualBounds().getHeight() - 80));
        var scene = new Scene(scroll);
        scene.getStylesheets().add(getClass().getResource("/styles/developer.css").toExternalForm());
        stage.setScene(scene);
    }

    void reloadEquipment() {
        reload.forEach(Runnable::run);
    }

    private static VBox queueControls(LiveArrivals arrivals) {
        var stats = new Label();
        stats.setId("dev-queue-stats");
        stats.setWrapText(true);
        var diagnostics = arrivals.diagnosticsProperty();
        stats.textProperty().bind(Bindings.createStringBinding(() -> {
            var snapshot = diagnostics.get();
            var policy = snapshot.policy();
            String speed = policy.instant() ? I18n.INTERACTION.text("instant")
                    : I18n.DEVELOPER.format("queue.speed", policy.perSecond());
            return I18n.DEVELOPER.format("queue.stats", snapshot.pending(), policy.capacity(),
                    snapshot.batches(), speed, snapshot.discarded());
        }, diagnostics));
        var actions = new HBox(7);
        for (int count : new int[]{100, 1000}) {
            var add = new Button(I18n.DEVELOPER.format("queue.add", count));
            add.setId("dev-queue-" + count);
            add.setOnAction(event -> arrivals.enqueueDebug(count));
            actions.getChildren().add(add);
        }
        var clear = new Button(I18n.INTERACTION.text("queue.clear"));
        clear.setId("dev-queue-clear");
        clear.disableProperty().bind(arrivals.pendingProperty().isEqualTo(0));
        clear.setOnAction(event -> arrivals.clear());
        actions.getChildren().add(clear);
        return new VBox(5, stats, actions);
    }

    private static Label heading(String text) {
        Label label = new Label(text);
        label.getStyleClass().add("heading");
        return label;
    }

    Scene scene() {
        return stage.getScene();
    }

    DebugGuides guides() {
        return guides;
    }

    void update(GameWorld world, long coins, PointerZone zone, ToolController tools) {
        if (!stage.isShowing()) {
            return;
        }
        if (world.gameTimeSeconds() >= nextInventoryUpdate || coins != lastBalance
                || tools.draggingCanister() != wasDragging) {
            refresh(world, coins, zone, tools);
        } else {
            showPointer(zone, tools);
        }
    }

    private void showPointer(PointerZone zone, ToolController tools) {
        var selected = tools.draggingCanister() ? null : tools.selectedTool().orElse(null);
        var spec = selected == null ? null : selected.spec();
        int capacity = spec instanceof ToolSpec.GrabSpec grab ? grab.capacity()
                : spec instanceof ToolSpec.ScoopSpec scoop ? scoop.capacity()
                : spec instanceof ToolSpec.VacuumSpec vacuum ? vacuum.capacity() : 0;
        int count = spec instanceof ToolSpec.VacuumSpec ? tools.vacuumLoad(selected.id()).size()
                : capacity == 0 ? 0 : tools.carriedCorpses().size();
        boolean vacuum = spec instanceof ToolSpec.VacuumSpec;
        if (zone != lastZone || capacity != lastCapacity || count != lastCount || vacuum != lastVacuum) {
            lastVacuum = vacuum;
            lastZone = zone;
            lastCount = count;
            lastCapacity = capacity;
            String cargo = capacity == 0 ? "" : vacuum
                    ? I18n.DEVELOPER.format("pointer.vacuum", count, capacity)
                    : I18n.DEVELOPER.format("pointer.cargo", count, capacity);
            pointer.setText(I18n.DEVELOPER.format("pointer", zone.label, cargo));
        }
    }

    void refresh(GameWorld world, long coins, PointerZone zone, ToolController tools) {
        showPointer(zone, tools);
        economy.refresh();
        // Bound inventory scans on an unlimited desktop independently of the render rate.
        inventory.refresh(world, tools);
        wasDragging = tools.draggingCanister();
        nextInventoryUpdate = world.gameTimeSeconds() + .1;
        if (coins != lastBalance) {
            balance.setText(I18n.DEVELOPER.format("balance", coins));
            lastBalance = coins;
        }
        int nextAlive = world.roaches().size();
        int nextCorpses = world.corpses().size();
        int nextStains = world.stains().size();
        int limit = world.config().maxRoaches();
        if (alive != nextAlive || corpses != nextCorpses || stains != nextStains || lastLimit != limit) {
            lastLimit = limit;
            alive = nextAlive;
            corpses = nextCorpses;
            stains = nextStains;
            counts.setText(I18n.DEVELOPER.format("counts", alive, limit, corpses, stains));
        }
    }

    void toggle() {
        if (stage.isShowing()) {
            stage.hide();
        } else {
            stage.show();
        }
    }

    void close() {
        stage.close();
    }
}
