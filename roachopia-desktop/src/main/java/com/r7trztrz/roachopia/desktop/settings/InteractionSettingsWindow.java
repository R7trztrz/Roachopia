package com.r7trztrz.roachopia.desktop.settings;

import com.r7trztrz.roachopia.core.interaction.InteractionRules;
import com.r7trztrz.roachopia.core.interaction.SpawnPolicy;
import com.r7trztrz.roachopia.desktop.i18n.I18n;
import javafx.beans.binding.Bindings;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;

import java.io.IOException;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Edits a draft of live thresholds and delivery preferences. Only a successful save publishes the draft.
 *
 * @author Simon Tian
 */
public final class InteractionSettingsWindow {
    private final Stage stage = new Stage();
    private final SettingsStore store;
    private final TextField chats = field("danmaku", I18n.INTERACTION.text("chat.access"));
    private final TextField gifts = field("gold", I18n.INTERACTION.text("gift.access"));
    private final TextField maximum = field("max-roaches", I18n.INTERACTION.text("maxRoaches"));
    private final Label warning = label(I18n.INTERACTION.text("performance"), "performance-warning");
    private final TextField capacity = field("capacity", I18n.INTERACTION.text("capacity"));
    private final TextField rate = field("rate", I18n.INTERACTION.text("rate.access"));
    private final CheckBox instant = new CheckBox(I18n.INTERACTION.text("instant"));
    private final Consumer<DesktopSettings> onSaved;
    private final Label notice = new Label();
    private final Button save = new Button(I18n.COMMON.text("save"));

    public InteractionSettingsWindow(Window owner, SettingsStore store, Consumer<DesktopSettings> onSaved) {
        this.onSaved = onSaved;
        this.store = store;
        stage.initOwner(owner);
        stage.initModality(Modality.WINDOW_MODAL);
        stage.setTitle(I18n.INTERACTION.text("window"));
        stage.setResizable(false);
        var mascot = new ImageView(new Image(resource("/assets/shop/rochi.png"), 66, 66, true, true));
        var title = new VBox(4, label(I18n.INTERACTION.text("title"), "title"),
                label(I18n.INTERACTION.text("subtitle"), "muted"));
        var header = new HBox(12, title, spacer(), mascot);
        header.setAlignment(Pos.CENTER_LEFT);
        var every = I18n.INTERACTION.text("every");
        var rows = new VBox(12,
                row(I18n.INTERACTION.text("chat"), every, I18n.INTERACTION.text("chat.unit"), chats),
                row(I18n.INTERACTION.text("gift"), every, I18n.INTERACTION.text("gift.unit"), gifts));
        rows.getStyleClass().add("rules");
        instant.setId("instant");
        var speed = row(I18n.INTERACTION.text("rate"), "", I18n.INTERACTION.text("rate.unit"), rate);
        speed.disableProperty().bind(instant.selectedProperty());
        var mode = new HBox(14, instant, label(I18n.INTERACTION.text("instant.hint"), "muted"));
        mode.setAlignment(Pos.CENTER_LEFT);
        warning.setId("population-warning");
        var hint = label(I18n.INTERACTION.text("populationHint"), "muted");
        hint.visibleProperty().bind(warning.visibleProperty().not());
        var help = new StackPane(hint, warning);
        help.setAlignment(Pos.CENTER_LEFT);
        var unit = I18n.INTERACTION.text("unit");
        var population = new VBox(4, row(I18n.INTERACTION.text("maxRoaches"), "", unit, maximum), help);
        var pacing = new VBox(12, population, row(I18n.INTERACTION.text("capacity"), "", unit, capacity), speed, mode);
        pacing.getStyleClass().add("rules");
        pacing.setDisable(store.isReadOnly());
        notice.setId("rules-notice");
        var reset = new Button(I18n.COMMON.text("reset"));
        reset.setId("reset-rules");
        reset.setOnAction(event -> edit(InteractionRules.DEFAULT, SpawnPolicy.DEFAULT));
        reset.getStyleClass().add("reset");
        var cancel = new Button(I18n.COMMON.text("cancel"));
        cancel.setId("cancel-rules");
        cancel.setCancelButton(true);
        cancel.setOnAction(event -> stage.close());
        save.setId("save-rules");
        save.setDefaultButton(true);
        save.setOnAction(event -> commit());
        var actions = new HBox(10, reset, spacer(), cancel, save);
        actions.setAlignment(Pos.CENTER_LEFT);
        notice.setMinHeight(18);
        var root = new VBox(12, header, rows, pacing, notice, actions);
        root.setId("interaction-settings");
        var scene = new Scene(root);
        scene.getStylesheets().add(resource("/styles/interaction-settings.css"));
        stage.setScene(scene);
        reset.setDisable(store.isReadOnly());
        rows.setDisable(store.isReadOnly());
        maximum.textProperty().addListener(ignored -> refresh());
        chats.textProperty().addListener(ignored -> refresh());
        gifts.textProperty().addListener(ignored -> refresh());
        capacity.textProperty().addListener(ignored -> refresh());
        rate.textProperty().addListener(ignored -> refresh());
        instant.setOnAction(event -> {
            if (instant.isSelected() && !valid(rate)) {
                rate.setText(Long.toString(store.current().spawn().perSecond()));
            }
        });
        edit(store.current().interaction(), store.current().spawn());
    }

    public void show() {
        stage.show();
        stage.toFront();
    }

    private static String resource(String path) {
        return Objects.requireNonNull(InteractionSettingsWindow.class.getResource(path), path).toExternalForm();
    }

    private static Region spacer() {
        var space = new Region();
        HBox.setHgrow(space, Priority.ALWAYS);
        return space;
    }

    private static Label label(String text, String style) {
        var label = new Label(text);
        label.getStyleClass().add(style);
        return label;
    }

    private static TextField field(String id, String description) {
        var field = new TextField();
        field.setId(id);
        field.setAccessibleText(description);
        field.setPrefWidth(98);
        return field;
    }

    private HBox row(String title, String prefix, String unit, TextField field) {
        var name = label(title, "section-title");
        name.setMinWidth(Region.USE_PREF_SIZE);
        name.setLabelFor(field);
        var minus = step(field, -1);
        var plus = step(field, 1);
        var editor = new HBox(4, minus, field, plus);
        editor.setAlignment(Pos.CENTER);
        var suffix = new Label(unit);
        suffix.setMinWidth(116);
        var row = new HBox(10, name, spacer(), new Label(prefix), editor, suffix);
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }

    private Button step(TextField field, int delta) {
        var button = new Button(delta < 0 ? "−" : "+");
        button.setId(field.getId() + (delta < 0 ? "-minus" : "-plus"));
        button.getStyleClass().add("step");
        button.setAccessibleText(delta < 0 ? I18n.COMMON.format("decrease", field.getAccessibleText())
                : I18n.COMMON.format("increase", field.getAccessibleText()));
        button.disableProperty().bind(Bindings.createBooleanBinding(() -> {
            long value = parse(field);
            return delta < 0 ? value <= 1 : value == 0 || value >= limit(field);
        }, field.textProperty()));
        button.setOnAction(event -> {
            long value = parse(field);
            field.setText(Long.toString(value + delta));
        });
        return button;
    }

    private long limit(TextField field) {
        if (field == maximum) {
            return SpawnPolicy.MAX_ROACHES;
        }
        if (field == capacity) {
            return SpawnPolicy.MAX_CAPACITY;
        }
        return field == rate ? SpawnPolicy.MAX_RATE : Long.MAX_VALUE;
    }

    private boolean valid(TextField field) {
        long value = parse(field);
        return value > 0 && value <= limit(field);
    }

    private static long parse(TextField field) {
        String text = field.getText().strip();
        if (!text.matches("[0-9]{1,19}")) {
            return 0;
        }
        try {
            return Long.parseLong(text);
        } catch (NumberFormatException overflow) {
            return 0;
        }
    }

    private void edit(InteractionRules rules, SpawnPolicy policy) {
        maximum.setText(Integer.toString(policy.maxRoaches()));
        capacity.setText(Long.toString(policy.capacity()));
        rate.setText(Long.toString(policy.perSecond()));
        instant.setSelected(policy.instant());
        chats.setText(Long.toString(rules.danmakuPerRoach()));
        gifts.setText(Long.toString(rules.goldSeedsPerRoach()));
        refresh();
    }

    private void refresh() {
        warning.setVisible(parse(maximum) > SpawnPolicy.DEFAULT.maxRoaches());
        String error = "";
        if (store.isReadOnly()) {
            error = I18n.INTERACTION.text("readOnly");
        } else if (!valid(chats) || !valid(gifts)) {
            error = I18n.INTERACTION.text("invalidThreshold");
        } else {
            for (var field : new TextField[]{maximum, capacity, rate}) {
                if (!valid(field)) {
                    error = I18n.INTERACTION.format("range", field.getAccessibleText(), limit(field));
                    break;
                }
            }
        }
        save.setDisable(!error.isEmpty());
        notice.setText(error);
    }

    private void commit() {
        try {
            var rules = new InteractionRules(parse(chats), parse(gifts));
            var policy = new SpawnPolicy(parse(capacity), parse(rate), instant.isSelected(), (int) parse(maximum));
            store.save(store.current().withInteraction(rules).withSpawn(policy));
            onSaved.accept(store.current());
            stage.close();
        } catch (IOException failure) {
            notice.setText(I18n.INTERACTION.text("save.error"));
        }
    }
}
