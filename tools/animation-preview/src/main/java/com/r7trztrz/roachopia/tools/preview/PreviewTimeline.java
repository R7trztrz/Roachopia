package com.r7trztrz.roachopia.tools.preview;

import com.r7trztrz.roachopia.desktop.loop.GameLoop;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ChoiceBox;
import javafx.scene.control.Label;
import javafx.scene.control.Slider;
import javafx.scene.control.Tooltip;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.util.Locale;
import java.util.function.DoubleConsumer;

/**
 * Drives preview sampling from the same paced clock as the desktop game.
 *
 * @author Simon Tian
 */
final class PreviewTimeline extends VBox {
    private final Playback playback = new Playback();
    private final DoubleConsumer sample;
    private final GameLoop clock = new GameLoop(this::tick);
    private final Slider seek = new Slider(0, 1, 0);
    private final Button play = button("play", "播放", "空格", this::toggle);
    private final CheckBox loop = new CheckBox("循环");
    private final ChoiceBox<Double> speed = new ChoiceBox<>();
    private final Label position = new Label();
    private final Label duration = new Label();
    private final HBox ticks = new HBox();
    private boolean syncing;

    PreviewTimeline(DoubleConsumer sample) {
        super(8);
        this.sample = sample;
        getStyleClass().add("timeline");
        loop.setId("loop");
        loop.setSelected(true);
        loop.setTooltip(new Tooltip("L"));
        loop.setOnAction(event -> playback.setLooping(loop.isSelected()));
        speed.setId("speed");
        speed.getItems().addAll(0.1, 0.25, 0.5, 1.0, 1.5, 2.0, 4.0);
        speed.setValue(1.0);
        speed.setOnAction(event -> playback.setSpeed(speed.getValue()));
        duration.setId("duration");
        duration.getStyleClass().add("value");
        position.setId("position");
        position.setMinWidth(72);
        HBox controls = new HBox(10, button("home", "回到起点", "Home", this::rewind),
                button("previous", "上一帧", "←", () -> step(false)), play,
                button("next", "下一帧", "→", () -> step(true)), loop,
                new Label("倍速"), speed, spacer(), position, duration);
        controls.setAlignment(Pos.CENTER_LEFT);
        seek.setId("seek");
        seek.setAccessibleText("播放进度");
        seek.addEventFilter(MouseEvent.MOUSE_PRESSED, event -> pause());
        seek.valueProperty().addListener((observable, old, value) -> {
            if (!syncing) {
                playback.pause();
                playback.seek(value.doubleValue());
                refresh();
            }
        });
        getChildren().addAll(controls, seek, ticks);
    }

    void setCycle(String name, double seconds, boolean restart) {
        setCycle(name, seconds, restart, false);
    }

    /** Tool tuning should hold the inspected instant even when an effect changes duration. */
    void setCycle(String name, double seconds, boolean restart, boolean preserveTime) {
        double previous = playback.seconds();
        playback.setDuration(seconds);
        if (restart) {
            playback.seek(0);
        } else if (preserveTime) {
            playback.seek(previous / seconds);
        }
        duration.setText(String.format(Locale.ROOT, "%s   ·   %.2f s / 周期", name, seconds));
        ticks.getChildren().clear();
        for (int i = 0; i <= 4; i++) {
            if (i > 0) {
                ticks.getChildren().add(spacer());
            }
            Label tick = new Label(String.format(Locale.ROOT, "%.3f s", seconds * i / 4));
            tick.getStyleClass().add("muted");
            ticks.getChildren().add(tick);
        }
        refresh();
    }

    void shortcut(KeyEvent event) {
        if (event.isAltDown() || event.isControlDown() || event.isMetaDown()
                || event.isShiftDown() || speed.isShowing()) {
            return;
        }
        switch (event.getCode()) {
            case SPACE -> toggle();
            case LEFT -> step(false);
            case RIGHT -> step(true);
            case HOME -> rewind();
            case L -> loop.fire();
            case F5 -> {
                playback.seek(0);
                playback.play();
                refresh();
            }
            default -> { return; }
        }
        event.consume();
    }

    void pause() {
        playback.pause();
        clock.stop();
        play.setText("播放");
    }

    private void toggle() {
        if (playback.playing()) {
            pause();
        } else {
            playback.play();
            refresh();
        }
    }

    private void rewind() {
        playback.pause();
        playback.seek(0);
        refresh();
    }

    private void step(boolean forward) {
        playback.step(forward);
        refresh();
    }

    private void tick(double delta) {
        playback.advance(delta);
        refresh();
    }

    private void refresh() {
        if (playback.playing()) {
            play.setText("暂停");
            clock.start();
        } else {
            pause();
        }
        // A clock-driven thumb update must not be mistaken for manual scrubbing.
        syncing = true;
        try {
            seek.setValue(playback.progress());
        } finally {
            syncing = false;
        }
        position.setText(String.format(Locale.ROOT, "%.3f s", playback.seconds()));
        sample.accept(playback.progress());
    }

    private static Button button(String id, String title, String shortcut, Runnable action) {
        Button button = new Button(title);
        button.setId(id);
        button.setTooltip(new Tooltip(shortcut));
        button.setOnAction(event -> action.run());
        return button;
    }

    private static Region spacer() {
        Region space = new Region();
        HBox.setHgrow(space, Priority.ALWAYS);
        return space;
    }
}
