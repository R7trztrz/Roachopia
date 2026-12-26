package com.r7trztrz.roachopia.desktop.settings;

import com.r7trztrz.roachopia.core.interaction.InteractionRules;
import com.r7trztrz.roachopia.core.interaction.InteractionSystem;
import com.r7trztrz.roachopia.core.interaction.event.DanmakuEvent;
import com.r7trztrz.roachopia.core.interaction.event.GiftEvent;
import com.r7trztrz.roachopia.core.interaction.event.GiftPaymentType;
import com.r7trztrz.roachopia.core.interaction.event.LiveEventMetadata;
import com.r7trztrz.roachopia.core.interaction.event.LivePlatform;
import com.r7trztrz.roachopia.core.interaction.event.LiveUser;
import javafx.beans.binding.Bindings;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;

import java.io.IOException;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/**
 * Edits a draft of the two live thresholds. Only a successful save publishes the draft.
 *
 * @author Simon Tian
 */
public final class InteractionSettingsWindow {
    private static final LiveEventMetadata SAMPLE = new LiveEventMetadata(LivePlatform.SIMULATOR, "preview",
            Optional.empty(), LiveUser.anonymous(), Instant.EPOCH, Instant.EPOCH);
    private static final DanmakuEvent CHAT = new DanmakuEvent(SAMPLE, "preview");
    private static final GiftEvent GIFT = new GiftEvent(SAMPLE, "sample", "sample", 1, 200, GiftPaymentType.PAID);
    private static final int CHAT_COUNT = 10;

    private final Stage stage = new Stage();
    private final SettingsStore store;
    private final TextField chats = field("danmaku", "每投放一只需要的弹幕条数");
    private final TextField gifts = field("gold", "每投放一只需要的金瓜子数");
    private final Label preview = new Label();
    private final Label notice = new Label();
    private final Button save = new Button("保存设置");

    public InteractionSettingsWindow(Window owner, SettingsStore store, int capacity) {
        this.store = store;
        stage.initOwner(owner);
        stage.initModality(Modality.WINDOW_MODAL);
        stage.setTitle("直播互动设置 · Roachopia");
        stage.setResizable(false);
        var mascot = new ImageView(new Image(resource("/assets/shop/rochi.png"), 66, 66, true, true));
        var title = new VBox(4, label("直播互动设置", "title"), label("分别设置每投放一只小强需要的数量", "muted"));
        var header = new HBox(12, title, spacer(), mascot);
        header.setAlignment(Pos.CENTER_LEFT);
        var rows = new VBox(12, row("普通弹幕", "条弹幕", chats), row("付费礼物", "金瓜子", gifts));
        rows.getStyleClass().add("rules");
        preview.setId("spawn-preview");
        preview.getStyleClass().add("estimate");
        var example = new VBox(6, label("投放预览", "section-title"), preview,
                label("两项独立累计，余数保留。桌面同时最多 " + capacity + " 只。", "muted"));
        example.getStyleClass().add("example");
        notice.setId("rules-notice");
        var reset = new Button("恢复默认");
        reset.setId("reset-rules");
        reset.setOnAction(event -> edit(InteractionRules.DEFAULT));
        reset.getStyleClass().add("reset");
        var cancel = new Button("取消");
        cancel.setId("cancel-rules");
        cancel.setCancelButton(true);
        cancel.setOnAction(event -> stage.close());
        save.setId("save-rules");
        save.setDefaultButton(true);
        save.setOnAction(event -> commit());
        var actions = new HBox(10, reset, spacer(), cancel, save);
        actions.setAlignment(Pos.CENTER_LEFT);
        notice.setMinHeight(18);
        var root = new VBox(12, header, rows, example, notice, actions);
        root.setId("interaction-settings");
        var scene = new Scene(root);
        scene.getStylesheets().add(resource("/styles/interaction-settings.css"));
        stage.setScene(scene);
        reset.setDisable(store.isReadOnly());
        rows.setDisable(store.isReadOnly());
        chats.textProperty().addListener(ignored -> refresh());
        gifts.textProperty().addListener(ignored -> refresh());
        edit(store.current().interaction());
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

    private HBox row(String title, String unit, TextField field) {
        var name = label(title, "section-title");
        name.setMinWidth(Region.USE_PREF_SIZE);
        name.setLabelFor(field);
        var minus = step(field, -1);
        var plus = step(field, 1);
        var editor = new HBox(4, minus, field, plus);
        editor.setAlignment(Pos.CENTER);
        var suffix = new Label(unit + "投放 1 只");
        suffix.setMinWidth(116);
        var row = new HBox(10, name, spacer(), new Label("每"), editor, suffix);
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }

    private Button step(TextField field, int delta) {
        var button = new Button(delta < 0 ? "−" : "+");
        button.setId(field.getId() + (delta < 0 ? "-minus" : "-plus"));
        button.getStyleClass().add("step");
        button.setAccessibleText((delta < 0 ? "减少" : "增加") + field.getAccessibleText());
        button.disableProperty().bind(Bindings.createBooleanBinding(() -> {
            long value = parse(field);
            return delta < 0 ? value <= 1 : value == 0 || value == Long.MAX_VALUE;
        }, field.textProperty()));
        button.setOnAction(event -> {
            long value = parse(field);
            field.setText(Long.toString(value + delta));
        });
        return button;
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

    private void edit(InteractionRules rules) {
        chats.setText(Long.toString(rules.danmakuPerRoach()));
        gifts.setText(Long.toString(rules.goldSeedsPerRoach()));
        refresh();
    }

    private void refresh() {
        long chat = parse(chats);
        long gold = parse(gifts);
        boolean valid = chat > 0 && gold > 0;
        save.setDisable(!valid || store.isReadOnly());
        preview.setText(valid ? estimate(new InteractionRules(chat, gold))
                : "输入有效数量后显示预览");
        notice.setText(store.isReadOnly() ? "设置文件只读，无法保存更改。"
                : !valid ? "请输入大于 0 的整数，且不能超出数值范围。" : "");
    }

    /** Exercise the same rules on an isolated sample without touching the player's live counters. */
    private static String estimate(InteractionRules rules) {
        var sample = new InteractionSystem(rules);
        long fromChats = 0;
        for (int i = 0; i < CHAT_COUNT; i++) {
            fromChats += sample.accept(CHAT).map(InteractionSystem.SpawnRequest::count).orElse(0L);
        }
        long fromGift = sample.accept(GIFT).map(InteractionSystem.SpawnRequest::count).orElse(0L);
        return CHAT_COUNT + " 条弹幕 → " + fromChats + " 只      " + GIFT.totalValue() + " 金瓜子 → " + fromGift + " 只";
    }

    private void commit() {
        try {
            var rules = new InteractionRules(parse(chats), parse(gifts));
            store.save(store.current().withInteraction(rules));
            stage.close();
        } catch (IOException failure) {
            notice.setText("保存失败，请检查设置目录的写入权限。");
        }
    }
}
