package com.r7trztrz.roachopia.desktop.overlay;

import com.r7trztrz.roachopia.core.tool.ToolCategory;
import com.r7trztrz.roachopia.desktop.settings.DesktopSettings;
import com.r7trztrz.roachopia.desktop.settings.InputAction;
import javafx.scene.Scene;
import javafx.scene.canvas.Canvas;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;

import java.util.EnumSet;
import java.util.function.Consumer;

/**
 * Binds local JavaFX events to one session and filters native shortcut repeats.
 *
 * @author Simon Tian
 */
final class OverlayInputHandler {
    private final EnumSet<KeyCode> heldKeys = EnumSet.noneOf(KeyCode.class);

    void reset() {
        heldKeys.clear();
    }

    void install(Scene scene, DesktopSettings settings, Canvas canvas, FloatingToolbar toolbar,
                 GameSession session, Consumer<ToolCategory> toggle, Runnable cancel) {
        var tools = session.tools;
        var toolInput = session.input;
        for (var slot : ToolCategory.values()) {
            bindToolKey(scene, settings.shortcut(InputAction.forSlot(slot)), () -> toggle.accept(slot));
        }
        bindToolKey(scene, settings.shortcut(InputAction.CANCEL_TOOL), cancel);
        bindToolKey(scene, settings.shortcut(InputAction.EJECT_CANISTER), tools::ejectCanister);
        // The shared canvas sits below all controls, so UI clicks cannot start a strike.
        canvas.addEventHandler(MouseEvent.MOUSE_PRESSED, event -> {
            if (event.getButton() == MouseButton.PRIMARY && !toolbar.isDragging()
                    && toolInput.press(event.getX(), event.getY(), session.world.gameTimeSeconds())) {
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
        scene.addEventFilter(MouseEvent.MOUSE_PRESSED, event -> {
            if (event.getButton() == MouseButton.SECONDARY
                    && (tools.selectedTool().isPresent() || tools.draggingCanister())) {
                cancel.run();
                event.consume();
            }
        });
    }

    void bindShop(Scene scene, KeyCodeCombination shortcut, Runnable toggle) {
        scene.addEventFilter(KeyEvent.KEY_RELEASED, event -> heldKeys.remove(event.getCode()));
        scene.getWindow().focusedProperty().addListener((observable, previous, focused) -> {
            if (!focused) {
                reset();
            }
        });
        bindToolKey(scene, shortcut, toggle);
    }

    private void bindToolKey(Scene scene, KeyCodeCombination key, Runnable action) {
        // Native key repeat dispatches multiple presses before the matching release.
        scene.getAccelerators().put(key, () -> {
            if (heldKeys.add(key.getCode())) {
                action.run();
            }
        });
    }
}
