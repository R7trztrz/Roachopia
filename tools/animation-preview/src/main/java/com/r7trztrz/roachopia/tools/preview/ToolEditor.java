package com.r7trztrz.roachopia.tools.preview;

import com.r7trztrz.roachopia.core.tool.ToolCategory;
import com.r7trztrz.roachopia.core.tool.ToolId;
import com.r7trztrz.roachopia.desktop.animation.ToolAnimations;
import javafx.geometry.Pos;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Slider;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;

import java.io.IOException;
import java.util.Locale;

/**
 * Edits only visual settings. Switching clips retains all other tool edits.
 *
 * @author Simon Tian
 */
final class ToolEditor extends VBox {
    private final AnimationDraft draft;
    private final Runnable refresh;
    private final VBox fields = new VBox(12);
    private final ScrollPane scroll = new ScrollPane(fields);
    private final Label status = new Label("调整仅在本窗口生效");
    private ToolId id;

    ToolEditor(ToolAnimations defaults, Runnable refresh) {
        super(12);
        this.draft = new AnimationDraft(defaults);
        this.refresh = refresh;
        getStyleClass().add("panel");
        setPrefWidth(300);
        setMinWidth(280);
        var title = new Label("动画参数");
        title.getStyleClass().add("title");
        var reset = new Button("全部复位");
        reset.setId("reset-tools");
        reset.setOnAction(event -> {
            draft.reset();
            select(id);
            status.setText("已恢复所有工具的默认值");
            refresh.run();
        });
        var export = new Button("导出 animation.json");
        export.setId("export-tools");
        export.setMaxWidth(Double.MAX_VALUE);
        export.setOnAction(event -> export());
        fields.getStyleClass().add("parameters");
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.getStyleClass().add("tuning");
        VBox.setVgrow(scroll, Priority.ALWAYS);
        status.getStyleClass().add("muted");
        getChildren().addAll(row(title, reset), scroll, status, export);
    }

    ToolAnimations current() {
        return draft.current();
    }

    private void export() {
        var chooser = new FileChooser();
        chooser.setTitle("导出全部工具动画参数");
        chooser.setInitialFileName("animation.json");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("JSON", "*.json"));
        var file = chooser.showSaveDialog(getScene().getWindow());
        if (file == null) {
            return;
        }
        try {
            draft.export(file.toPath());
            status.setText("已导出全部工具参数");
        } catch (IOException error) {
            var alert = new Alert(Alert.AlertType.ERROR, error.getMessage());
            alert.initOwner(getScene().getWindow());
            alert.setHeaderText("无法导出动画参数");
            alert.showAndWait();
        }
    }

    void select(ToolId id) {
        this.id = id;
        fields.getChildren().clear();
        scroll.setVvalue(0);
        if (id.category() == ToolCategory.CLEANING) {
            group("清洁共用特效");
            field("/cleaning/particleSeconds", "泡沫与闪光时间（秒）", .1, 1.2, .01);
            field("/cleaning/foamCount", "泡沫与闪光数量", 1, 48, 1);
            if (id == ToolId.CLEANING_SPRAY) {
                field("/cleaning/mistCount", "喷雾颗粒数量", 1, 120, 1);
                field("/cleaning/recoilAmount", "后坐幅度", 0, 16, .1);
                field("/cleaning/recoilSeconds", "喷雾后坐时间（秒）", .05, .5, .005);
            } else if (id == ToolId.ELECTRIC_SCRUBBER) {
                field("/cleaning/scrubDegreesPerSecond", "刷轮转速（度/秒）", 90, 2160, 1);
                field("/cleaning/arcCount", "弧线数量", 1, 16, 1);
                field("/cleaning/arcDegrees", "弧线角度", 1, 180, 1);
            } else {
                String path = "/cleaning/" + id.name().toLowerCase(Locale.ROOT) + "/";
                group("按压姿态");
                field(path + "scaleX", "横向缩放", .5, 1.6, .01);
                field(path + "scaleY", "纵向缩放", .5, 1.6, .01);
                if (id == ToolId.BRUSH) {
                    field("/cleaning/shakeRate", "振动速度（弧度/秒）", 1, 120, 1);
                    field("/cleaning/shakeDistance", "振动幅度", 0, 12, .1);
                }
            }
        } else if (id.category() == ToolCategory.COLLECTION) {
            collectionFields();
        } else if (id == ToolId.INSECTICIDE) {
            group("喷雾颗粒");
            field("/spray/particles", "颗粒数量", 5, 120, 1);
            field("/spray/travelSeconds", "飘散时间（秒）", .1, 1, .01);
            field("/spray/spread", "扩散幅度", 0, 120, 1);
            field("/spray/initialRadius", "初始半径", 1, 12, 1);
            field("/spray/growth", "半径增量", 1, 35, 1);
            group("罐身");
            field("/spray/shakeDegrees", "抖动角度", 0, 15, .5);
            field("/spray/shakeRate", "抖动速度（弧度/秒）", 1, 100, 1);
        } else if (id == ToolId.CHAIN_STUN_GUN) {
            group("激光与电弧");
            field("/laser/beamSeconds", "光束时间（秒）", .02, .6, .005);
            field("/laser/arcSeconds", "电弧时间（秒）", .05, 1, .01);
            field("/laser/flickerSeconds", "闪烁间隔（秒）", .01, .12, .001);
            field("/laser/arcJitter", "电弧弯折幅度", .005, .2, .005);
            field("/laser/flashSeconds", "闪光时间（秒）", .01, .4, .01);
            field("/laser/flashRadius", "闪光半径", 5, 60, 1);
            group("枪身");
            field("/laser/recoilSeconds", "后坐时间（秒）", .02, .5, .01);
            field("/laser/recoilDistance", "后坐距离", 0, 50, 1);
            field("/laser/recoilDegrees", "后坐角度", -30, 30, 1);
            field("/laser/barrelDegrees", "枪管校准角度", -45, 45, 1);
        } else {
            String path = "/strikes/" + id + "/";
            group("挥拍姿态");
            field(path + "liftHeight", "抬起高度", 0, 80, 1);
            field(path + "liftDegrees", "抬起角度", -90, 90, 1);
            field(path + "liftScale", "抬起缩放", .5, 2, .01);
            field(path + "impactScale", "落下缩放", .3, 1.5, .01);
            field(path + "reboundDegrees", "回弹角度", -45, 45, 1);
            field(path + "recoverySeconds", "回弹时间（秒）", .02, .5, .01);
            group("拍击共用参数");
            field("/impactSeconds", "特效时间（秒）", .05, .8, .01);
            if (id == ToolId.ELECTRIC_SWATTER) {
                group("电蚊拍电弧");
                field("/impact/arcs", "电弧数量", 1, 16, 1);
                field("/impact/arcRadius", "电弧半径", 5, 100, 1);
                field("/impact/flickerSeconds", "闪烁间隔（秒）", .01, .12, .001);
            } else {
                group("拖鞋与苍蝇拍共用火花");
                field("/impact/sparks", "火花数量", 3, 30, 1);
                field("/impact/startRadius", "初始半径", 5, 80, 1);
                field("/impact/expansion", "扩散距离", 5, 85, 1);
                field("/impact/sparkLength", "火花长度", 1, 36, 1);
            }
        }
    }

    private void collectionFields() {
        switch (id) {
            case TWEEZERS -> {
                group("夹臂与携带");
                field("/tweezers/closeSeconds", "闭合时间（秒）", .02, .4, .01);
                field("/tweezers/loadedDegrees", "夹取角度", 1, 5, .1);
                field("/tweezers/emptyDegrees", "空夹角度", 5, 12, .1);
                field("/tweezers/carriedSize", "携带尺寸", 24, 72, 1);
            }
            case TONGS -> {
                group("夹臂与双具排列");
                field("/tongs/closeSeconds", "闭合时间（秒）", .02, .4, .01);
                field("/tongs/closedWidth", "闭合宽度比例", .3, 1, .01);
                field("/tongs/carriedSize", "携带尺寸", 24, 72, 1);
                field("/tongs/spacingX", "水平间距", 1, 42, 1);
                field("/tongs/spacingY", "垂直间距", -24, 24, 1);
            }
            case SCOOP -> {
                group("铲面与携带");
                field("/scoop/liftSeconds", "抬起时间（秒）", .02, .5, .01);
                field("/scoop/tiltDegrees", "抬起角度", -35, 35, 1);
                field("/scoop/carriedSize", "携带尺寸", 20, 60, 1);
            }
            case HAND_VACUUM, POWER_VACUUM -> {
                group("吸尘器共用特效");
                field("/vacuum/travelSeconds", "吸入时间（秒）", .04, .6, .01);
                field("/vacuum/spinDegrees", "吸入旋转角度", 1, 720, 1);
                field("/vacuum/flowSeconds", "气流周期（秒）", .1, 1, .01);
                field("/vacuum/flowRadius", "气流半径", 12, 100, 1);
                if (id == ToolId.POWER_VACUUM) {
                    group("集尘罐弹出");
                    field("/vacuum/ejectSeconds", "弹出时间（秒）", .12, 1, .01);
                    field("/vacuum/ejectHeight", "弹出高度", 25, 100, 1);
                    field("/vacuum/bounceHeight", "回弹高度", 1, 24, 1);
                }
            }
            default -> throw new IllegalArgumentException("Unsupported collection tool " + id);
        }
    }

    private void group(String text) {
        var label = new Label(text);
        label.getStyleClass().add("value");
        fields.getChildren().add(label);
    }

    private void field(String path, String name, double min, double max, double step) {
        double initial = draft.get(path);
        var slider = new Slider(Math.min(min, initial), Math.max(max, initial), initial);
        slider.setId("param-" + path.substring(path.lastIndexOf('/') + 1));
        slider.setAccessibleText(name);
        slider.setBlockIncrement(step);
        var value = new Label();
        String format = step == 1 ? "%.0f" : step >= .01 ? "%.2f" : "%.3f";
        value.setText(String.format(Locale.ROOT, format, initial));
        slider.valueProperty().addListener((observable, old, next) -> {
            double rounded = Math.round(next.doubleValue() / step) * step;
            String display = String.format(Locale.ROOT, format, rounded);
            if (!display.equals(value.getText())) {
                draft.set(path, Double.parseDouble(display));
                value.setText(display);
                status.setText("有未导出的调整");
                refresh.run();
            }
        });
        fields.getChildren().add(new VBox(5, row(new Label(name), value), slider));
    }

    private static HBox row(Label label, javafx.scene.Node right) {
        label.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(label, Priority.ALWAYS);
        var row = new HBox(6, label, right);
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }
}
