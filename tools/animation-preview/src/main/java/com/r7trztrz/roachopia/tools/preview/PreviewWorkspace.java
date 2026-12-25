package com.r7trztrz.roachopia.tools.preview;

import com.r7trztrz.roachopia.core.behavior.BehaviorProfile;
import com.r7trztrz.roachopia.core.roach.RoachAttributes;
import com.r7trztrz.roachopia.core.tool.ToolCatalog;
import com.r7trztrz.roachopia.core.tool.ToolCategory;
import com.r7trztrz.roachopia.core.tool.ToolId;
import com.r7trztrz.roachopia.core.world.GameWorldConfig;
import com.r7trztrz.roachopia.desktop.animation.AnimationClip;
import com.r7trztrz.roachopia.desktop.animation.AnimationProfile;
import com.r7trztrz.roachopia.desktop.animation.RoachAnimator;
import com.r7trztrz.roachopia.desktop.asset.RoachAssets;
import com.r7trztrz.roachopia.desktop.asset.ToolAssets;
import com.r7trztrz.roachopia.desktop.config.BehaviorProfileLoader;
import com.r7trztrz.roachopia.desktop.config.ToolCatalogLoader;
import com.r7trztrz.roachopia.desktop.i18n.ToolMessages;
import com.r7trztrz.roachopia.desktop.render.RoachRenderer;
import com.r7trztrz.roachopia.desktop.settings.InputAction;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ChoiceBox;
import javafx.scene.control.Label;
import javafx.scene.control.RadioButton;
import javafx.scene.control.ScrollPane;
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
    private final BehaviorProfile behavior;
    private final PreviewCanvas viewport;
    private final Slider size = slider("size", 16, 128);
    private final Slider zoom = slider("zoom", 25, 800);
    private final Slider heading = slider("heading", 0, 360);
    private final ChoiceBox<String> backdrop = new ChoiceBox<>();
    private final ChoiceBox<String> direction = new ChoiceBox<>();
    private final Slider angle = slider("turn-angle", 15, 180);
    private final Slider speed = slider("turn-speed", 30, 720);
    private final VBox turnControls = new VBox(10);
    private final Label summary = new Label();
    private final PreviewTimeline timeline;
    private final ToolCatalog catalog = ToolCatalogLoader.load();
    private final CombatPreview combat;
    private final InteractionPreview interaction;
    private final CheckBox manual = new CheckBox("手动试用");
    private final Button resetScene = new Button("重置场景");
    private final Label hint = label("", "muted");
    private final VBox choices = new VBox(7);
    private final KeyCode ejectKey = KeyCode.valueOf(InputAction.EJECT_CANISTER.defaultBinding());
    private boolean ejectHeld;
    private final ToolEditor editor;
    private final Slider toolZoom = slider("tool-zoom", 60, 180);
    private final CheckBox miss = new CheckBox("模拟未命中");
    private final CheckBox showTool = new CheckBox("显示工具");
    private final Label result = label("", "value");
    private ToolId tool = ToolId.SLIPPER;
    private boolean toolMode;
    private double progress;
    private double cycleSeconds;
    private AnimationClip clip = AnimationClip.IDLE;

    PreviewWorkspace(RoachAssets assets) throws IOException {
        profile = assets.animation();
        behavior = BehaviorProfileLoader.loadCommon();
        forward = assets.rig().forwardAngle();
        viewport = new PreviewCanvas(new RoachRenderer(assets, RoachAssets.COMMON));
        var textures = new ToolAssets();
        combat = new CombatPreview(viewport.canvas(), assets, textures, catalog);
        interaction = new InteractionPreview(assets, textures, catalog, result::setText);
        editor = new ToolEditor(textures.animations(), () -> updateCycle(false));
        var animator = new RoachAnimator(profile);
        timeline = new PreviewTimeline(position -> {
            progress = position;
            if (toolMode) {
                if (interactiveTool()) {
                    interaction.seek(progress * cycleSeconds);
                    return;
                }
                combat.seek(progress * cycleSeconds);
                result.setText("击杀  " + combat.kills() + "  只");
                viewport.requestLayout();
                return;
            }
            updateView();
            viewport.setPose(switch (clip) {
                case TURN -> animator.sampleTurn(signedAngle(), progress);
                case FLY -> animator.sampleFlight(progress, cycleSeconds);
                default -> animator.sampleCycle(clip, progress);
            });
        });
        addEventFilter(KeyEvent.KEY_RELEASED, event -> {
            if (event.getCode() == ejectKey) {
                ejectHeld = false;
            }
        });
        addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (backdrop.isShowing() || direction.isShowing()
                    || event.isShortcutDown() || event.isAltDown() || event.isShiftDown()) {
                return;
            }
            if (event.getCode() == KeyCode.DIGIT0 || event.getCode() == KeyCode.NUMPAD0) {
                if (toolMode) {
                    toolZoom.setValue(100);
                } else {
                    resetView();
                }
                event.consume();
            } else {
                if (interactiveTool() && manual.isSelected()) {
                    if (event.getCode() == ejectKey && tool == ToolId.POWER_VACUUM) {
                        if (!ejectHeld) {
                            interaction.eject();
                        }
                        ejectHeld = true;
                        event.consume();
                    }
                    return;
                }
                timeline.shortcut(event);
            }
        });
        Button characters = new Button("角色动作");
        characters.setId("characters");
        var tabs = row(label("Roachopia", "brand"), label("动画预览", "title"), characters);
        var buttons = new java.util.EnumMap<ToolCategory, Button>(ToolCategory.class);
        for (var category : ToolCategory.values()) {
            var button = new Button(ToolMessages.categoryName(category));
            button.setId(category.name().toLowerCase(java.util.Locale.ROOT));
            tabs.getChildren().add(button);
            buttons.put(category, button);
        }
        tabs.getChildren().addAll(spacer(), label("逐帧参考  ·  60 Hz", "badge"));
        setTop(tabs);
        getTop().getStyleClass().add("header");
        // Keep the turn controls reachable at the minimum window height.
        ScrollPane actions = new ScrollPane(actions());
        actions.setFitToHeight(true);
        actions.setFitToWidth(true);
        actions.setPrefWidth(190);
        actions.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        actions.setStyle("-fx-padding: 0; -fx-background-color: transparent;");
        setLeft(actions);
        setCenter(viewport);
        var properties = properties();
        var toolList = new ScrollPane(toolActions());
        toolList.setFitToHeight(true);
        toolList.setFitToWidth(true);
        toolList.setPrefWidth(190);
        toolList.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        toolList.setStyle("-fx-padding: 0; -fx-background-color: transparent;");
        var lastTool = new java.util.EnumMap<ToolCategory, ToolId>(ToolCategory.class);
        characters.setDisable(true);
        characters.setOnAction(event -> {
            lastTool.put(tool.category(), tool);
            toolMode = false;
            characters.setDisable(true);
            interaction.stop();
            manual.setSelected(false);
            timeline.setDisable(false);
            buttons.values().forEach(button -> button.setDisable(false));
            setLeft(actions);
            setRight(properties);
            viewport.showCombat(null);
            updateCycle(true);
        });
        buttons.forEach((category, button) -> button.setOnAction(event -> {
            if (toolMode) {
                lastTool.put(tool.category(), tool);
            }
            toolMode = true;
            tool = lastTool.getOrDefault(category, catalog.toolsIn(category).get(0).id());
            manual.setSelected(false);
            miss.setSelected(false);
            buttons.values().forEach(tab -> tab.setDisable(tab == button));
            characters.setDisable(false);
            populateTools(category);
            toolList.setVvalue(0);
            setLeft(toolList);
            setRight(editor);
            editor.select(tool);
            updateCycle(true);
        }));
        setRight(properties);
        setBottom(timeline);
        resetView();
    }

    private boolean interactiveTool() {
        return toolMode && tool.category() != ToolCategory.COMBAT;
    }

    private void populateTools(ToolCategory category) {
        choices.getChildren().setAll(label(ToolMessages.categoryName(category), "title"));
        var group = new ToggleGroup();
        for (var definition : catalog.toolsIn(category)) {
            var id = definition.id();
            var button = new RadioButton(ToolMessages.name(id));
            button.setId(id.name());
            button.setToggleGroup(group);
            button.setMaxWidth(Double.MAX_VALUE);
            button.setSelected(id == tool);
            button.setOnAction(event -> {
                tool = id;
                editor.select(id);
                updateCycle(true);
            });
            choices.getChildren().add(button);
        }
    }

    private VBox toolActions() {
        var list = new VBox(7, choices);
        list.getStyleClass().add("panel");
        manual.setId("manual");
        manual.setOnAction(event -> updateCycle(true));
        resetScene.setId("reset-scene");
        resetScene.setOnAction(event -> updateCycle(true));
        resetScene.setMaxWidth(Double.MAX_VALUE);
        manual.setTooltip(new Tooltip("手动操作时暂停时间轴，调整动画参数会重置场景。"));
        manual.managedProperty().bind(manual.visibleProperty());
        resetScene.managedProperty().bind(resetScene.visibleProperty());
        hint.setWrapText(true);
        hint.setMaxWidth(154);
        result.setId("kills");
        miss.setId("miss");
        miss.setOnAction(event -> updateCycle(true));
        showTool.setId("show-tool");
        showTool.setSelected(true);
        showTool.setOnAction(event -> updateToolView());
        toolZoom.setValue(100);
        var zoomValue = label("", "value");
        zoomValue.textProperty().bind(toolZoom.valueProperty().asString("%.0f%%"));
        toolZoom.valueProperty().addListener(observable -> updateToolView());
        var background = new ChoiceBox<String>();
        background.setId("tool-backdrop");
        background.getItems().setAll(backdrop.getItems());
        background.setMaxWidth(Double.MAX_VALUE);
        background.valueProperty().bindBidirectional(backdrop.valueProperty());
        list.getChildren().addAll(new Separator(), manual, resetScene, miss, showTool, background,
                row(new Label("缩放"), spacer(), zoomValue), toolZoom, spacer(), result, hint);
        return list;
    }

    private void updateToolView() {
        if (interactiveTool()) {
            viewport.showInteraction(interaction.surface(), toolZoom.getValue() / 100);
            interaction.showTool(showTool.isSelected());
            return;
        }
        combat.view(toolZoom.getValue() / 100, showTool.isSelected());
        viewport.requestLayout();
    }

    private VBox actions() {
        VBox list = new VBox(6, label("动作列表", "title"));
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
                turnControls.setVisible(clip == AnimationClip.TURN);
                updateCycle(true);
            });
            list.getChildren().add(button);
        }
        direction.setId("turn-direction");
        direction.getItems().addAll("顺时针", "逆时针");
        direction.setMaxWidth(Double.MAX_VALUE);
        direction.setOnAction(event -> updateCycle(false));
        turnControls.getChildren().addAll(new Separator(), direction,
                control("角度", angle, "°"), control("速度", speed, "°/s"));
        turnControls.setVisible(false);
        turnControls.managedProperty().bind(turnControls.visibleProperty());
        list.getChildren().addAll(turnControls, spacer(), label("普通蟑螂", "title"), label(RoachAssets.COMMON, "muted"));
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
            if (slider == size || slider == angle || slider == speed) {
                updateCycle(false);
            } else {
                updateView();
            }
        });
        return new VBox(7, row(new Label(title), spacer(), value), slider);
    }

    private double signedAngle() {
        return Math.round(angle.getValue()) * (direction.getSelectionModel().getSelectedIndex() == 1 ? -1 : 1);
    }

    private void updateView() {
        double rotation = clip == AnimationClip.TURN ? signedAngle() * progress : 0;
        viewport.setView(Math.round(size.getValue()) * Math.round(zoom.getValue()) / 100.0,
                Math.round(heading.getValue()) + rotation);
    }

    private void resetView() {
        angle.setValue(90);
        speed.setValue(RoachAttributes.DEFAULT.turnSpeed());
        direction.getSelectionModel().selectFirst();
        size.setValue(GameWorldConfig.DEFAULT.baseSize());
        zoom.setValue(400);
        heading.setValue(forward);
        backdrop.getSelectionModel().selectFirst();
    }

    void cancelInput() {
        ejectHeld = false;
        interaction.cancelInput();
    }

    void pause() {
        interaction.stop();
        timeline.pause();
    }

    private void updateCycle(boolean restart) {
        if (toolMode) {
            boolean live = interactiveTool() && manual.isSelected();
            ejectHeld = false;
            manual.setVisible(interactiveTool());
            resetScene.setVisible(live);
            miss.setDisable(live);
            showTool.setDisable(live);
            timeline.setDisable(live);
            if (live) {
                timeline.pause();
            }
            if (interactiveTool()) {
                cycleSeconds = interaction.configure(tool, editor.current(), miss.isSelected(), live);
                updateToolView();
                hint.setText(live ? instruction() : "0.15 s 开始操作");
            } else {
                interaction.stop();
                viewport.showCombat(combat);
                combat.view(toolZoom.getValue() / 100, showTool.isSelected());
                cycleSeconds = combat.configure(tool, editor.current(), miss.isSelected());
                hint.setText("0.15 s 开始攻击");
            }
            timeline.setCycle(ToolMessages.name(tool), cycleSeconds, restart, true);
            return;
        }
        cycleSeconds = PreviewCycle.seconds(profile, clip, Math.round(size.getValue()),
                signedAngle(), Math.round(speed.getValue()), behavior);
        timeline.setCycle(name(clip), cycleSeconds, restart);
        summary.setText(switch (clip) {
            case IDLE -> "按时间驱动";
            case WALK -> "按移动距离驱动";
            case RUN -> "奔跑速度  %.0f px/s".formatted(RoachAttributes.DEFAULT.runSpeed());
            case STARTLE -> "受惊停顿 · 触须竖起";
            case BRAKE -> "原地急停 · 身体回弹";
            case FLY -> "飞行速度  %.0f px/s".formatted(behavior.flight().speed());
            case TURN -> "以当前朝向为起点原地转向";
        });
    }

    private String instruction() {
        return switch (tool) {
            case TISSUE, SPONGE, BRUSH -> "按住左键往复擦拭";
            case CLEANING_SPRAY -> "点击污渍喷洒";
            case ELECTRIC_SCRUBBER -> "按住左键持续清洁";
            case TWEEZERS, TONGS -> "按住夹取，松开放下";
            case SCOOP -> "按住左键沿途拾取";
            case POWER_VACUUM -> "按住吸取，" + ejectKey.getName() + " 弹罐\n可直接拖动集尘罐";
            default -> "按住左键持续吸取";
        };
    }

    private static String name(AnimationClip action) {
        return switch (action) {
            case IDLE -> "待机";
            case WALK -> "爬行";
            case RUN -> "奔跑";
            case STARTLE -> "受惊";
            case BRAKE -> "急停";
            case TURN -> "转向";
            case FLY -> "飞行";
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
