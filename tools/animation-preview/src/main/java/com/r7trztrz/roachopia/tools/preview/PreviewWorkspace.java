package com.r7trztrz.roachopia.tools.preview;

import com.r7trztrz.roachopia.core.world.GameWorldConfig;
import com.r7trztrz.roachopia.desktop.animation.AnimationClip;
import com.r7trztrz.roachopia.desktop.animation.AnimationProfile;
import com.r7trztrz.roachopia.desktop.animation.RoachAnimator;
import com.r7trztrz.roachopia.desktop.asset.RoachAssets;
import com.r7trztrz.roachopia.desktop.render.RoachRenderer;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ChoiceBox;
import javafx.scene.control.Label;
import javafx.scene.control.RadioButton;
import javafx.scene.control.Separator;
import javafx.scene.control.Slider;
import javafx.scene.control.ToggleGroup;
import javafx.scene.control.Tooltip;
import javafx.scene.image.WritableImage;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.Background;
import javafx.scene.layout.BackgroundFill;
import javafx.scene.layout.BackgroundImage;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;

import java.io.IOException;

/**
 * Connects the clip list, animated viewport, view settings and reference timeline.
 * All changes stay in this workspace and leave production resources untouched.
 *
 * @author Simon Tian
 */
final class PreviewWorkspace extends BorderPane {
    private final AnimationProfile profile;
    private final double forward;
    private final PreviewCanvas viewport;
    private final Slider size = slider("size", 16, 128);
    private final Slider zoom = slider("zoom", 25, 800);
    private final Slider heading = slider("heading", 0, 360);
    private final ChoiceBox<String> backdrop = new ChoiceBox<>();
    private final Label summary = new Label();
    private final PreviewTimeline timeline;
    private AnimationClip clip = AnimationClip.IDLE;

    PreviewWorkspace(RoachAssets assets) throws IOException {
        profile = assets.animation();
        forward = assets.rig().forwardAngle();
        viewport = new PreviewCanvas(new RoachRenderer(assets, RoachAssets.COMMON));
        var animator = new RoachAnimator(profile);
        timeline = new PreviewTimeline(progress -> viewport.setPose(animator.sampleCycle(clip, progress)));
        addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (backdrop.isShowing() || event.isShortcutDown() || event.isAltDown() || event.isShiftDown()) {
                return;
            }
            if (event.getCode() == KeyCode.DIGIT0 || event.getCode() == KeyCode.NUMPAD0) {
                resetView();
                event.consume();
            } else {
                timeline.shortcut(event);
            }
        });
        setTop(row(label("Roachopia", "brand"), label("动画预览", "title"),
                spacer(), label("逐帧参考  ·  60 Hz", "badge")));
        getTop().getStyleClass().add("header");
        setLeft(actions());
        setCenter(viewport);
        setRight(properties());
        setBottom(timeline);
        resetView();
    }

    private VBox actions() {
        VBox list = new VBox(10, label("动作列表", "title"));
        list.getStyleClass().add("panel");
        list.setPrefWidth(190);
        ToggleGroup group = new ToggleGroup();
        for (AnimationClip action : AnimationClip.values()) {
            RadioButton button = new RadioButton(name(action));
            button.setId(action.name());
            button.setMaxWidth(Double.MAX_VALUE);
            button.setToggleGroup(group);
            button.setSelected(action == clip);
            button.selectedProperty().addListener((observable, old, selected) -> {
                if (!selected) {
                    return;
                }
                clip = action;
                updateCycle(true);
            });
            list.getChildren().add(button);
        }
        list.getChildren().addAll(spacer(), label("普通蟑螂", "title"), label(RoachAssets.COMMON, "muted"));
        return list;
    }

    private VBox properties() {
        Button reset = new Button("复位视图");
        reset.setId("reset");
        reset.setTooltip(new Tooltip("0"));
        reset.setOnAction(event -> resetView());
        backdrop.setId("backdrop");
        backdrop.getItems().addAll("米白", "深棕", "透明棋盘格");
        backdrop.setMaxWidth(Double.MAX_VALUE);
        backdrop.getSelectionModel().selectedIndexProperty().addListener((observable, old, selected) -> {
            viewport.setBackground(switch (selected.intValue()) {
                case 1 -> new Background(new BackgroundFill(Color.web("#382f2a"), null, null));
                case 2 -> checkerboard();
                default -> new Background(new BackgroundFill(Color.web("#f8f6ef"), null, null));
            });
        });

        VBox panel = new VBox(16, row(label("视图属性", "title"), spacer(), reset),
                control("体型", size, " px"), control("缩放", zoom, "%"),
                control("朝向", heading, "°"), label("向右为 0°，顺时针旋转", "muted"),
                new Separator(), new VBox(8, new Label("画布背景"), backdrop),
                spacer(), summary);
        panel.getStyleClass().add("panel");
        panel.setPrefWidth(260);
        summary.getStyleClass().add("muted");
        return panel;
    }

    private VBox control(String title, Slider slider, String suffix) {
        Label value = label("", "value");
        value.textProperty().bind(slider.valueProperty().asString("%.0f" + suffix.replace("%", "%%")));
        slider.valueProperty().addListener(observable -> {
            viewport.setView(Math.round(size.getValue()) * Math.round(zoom.getValue()) / 100.0,
                    Math.round(heading.getValue()));
            if (slider == size) {
                updateCycle(false);
            }
        });
        return new VBox(7, row(new Label(title), spacer(), value), slider);
    }

    private void resetView() {
        size.setValue(GameWorldConfig.DEFAULT.baseSize());
        zoom.setValue(400);
        heading.setValue(forward);
        backdrop.getSelectionModel().selectFirst();
    }

    void pause() {
        timeline.pause();
    }

    private void updateCycle(boolean restart) {
        double seconds = PreviewCycle.seconds(profile, clip, Math.round(size.getValue()));
        timeline.setCycle(name(clip), seconds, restart);
        summary.setText(switch (clip) {
            case IDLE -> "按时间驱动";
            case WALK -> "按移动距离驱动";
        });
    }

    private static String name(AnimationClip action) {
        return switch (action) {
            case IDLE -> "待机";
            case WALK -> "爬行";
        };
    }

    private static Slider slider(String id, int min, int max) {
        Slider slider = new Slider(min, max, min);
        slider.setId(id);
        slider.setBlockIncrement(1);
        return slider;
    }

    private static Background checkerboard() {
        WritableImage tile = new WritableImage(32, 32);
        Color light = Color.web("#faf9f5");
        Color dark = Color.web("#e5e3dc");
        for (int y = 0; y < 32; y++) {
            for (int x = 0; x < 32; x++) {
                tile.getPixelWriter().setColor(x, y, x / 16 == y / 16 ? light : dark);
            }
        }
        return new Background(new BackgroundImage(tile, null, null, null, null));
    }

    private static Label label(String text, String style) {
        Label label = new Label(text);
        label.getStyleClass().add(style);
        return label;
    }

    private static Region spacer() {
        Region space = new Region();
        HBox.setHgrow(space, Priority.ALWAYS);
        VBox.setVgrow(space, Priority.ALWAYS);
        return space;
    }

    private static HBox row(javafx.scene.Node... nodes) {
        HBox row = new HBox(14, nodes);
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }
}
