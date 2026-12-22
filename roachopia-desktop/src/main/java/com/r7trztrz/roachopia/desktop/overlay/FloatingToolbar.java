package com.r7trztrz.roachopia.desktop.overlay;

import com.r7trztrz.roachopia.core.economy.Equipment;
import com.r7trztrz.roachopia.core.tool.ToolCategory;
import com.r7trztrz.roachopia.core.tool.ToolDefinition;
import com.r7trztrz.roachopia.desktop.asset.ToolAssets;
import com.r7trztrz.roachopia.desktop.asset.ToolVisuals.Icon;
import com.r7trztrz.roachopia.desktop.i18n.ToolMessages;
import com.r7trztrz.roachopia.desktop.settings.DesktopSettings;
import com.r7trztrz.roachopia.desktop.settings.InputAction;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.util.Duration;

import java.util.Locale;

/**
 * Displays the equipped tools above the game canvas without participating in frame rendering.
 *
 * @author Simon Tian
 */
final class FloatingToolbar extends HBox {
    private static final String STYLES = FloatingToolbar.class.getResource("/styles/toolbar.css").toExternalForm();

    FloatingToolbar(ToolAssets assets, Equipment equipment, DesktopSettings settings) {
        setId("floating-toolbar");
        setAlignment(Pos.CENTER);
        setMaxSize(USE_PREF_SIZE, USE_PREF_SIZE);
        getStylesheets().add(STYLES);
        getChildren().add(iconButton(assets, Icon.GRIP, 26));
        for (var slot : ToolCategory.values()) {
            getChildren().add(toolButton(assets, equipment.equipped(slot), settings));
        }
        Region divider = new Region();
        divider.getStyleClass().add("toolbar-divider");
        getChildren().addAll(divider, iconButton(assets, Icon.SHOP, 44), iconButton(assets, Icon.FOLD, 20));
    }

    private static Button toolButton(ToolAssets assets, ToolDefinition tool, DesktopSettings settings) {
        InputAction action = switch (tool.category()) {
            case COMBAT -> InputAction.SELECT_COMBAT;
            case CLEANING -> InputAction.SELECT_CLEANING;
            case COLLECTION -> InputAction.SELECT_COLLECTION;
        };
        String shortcut = settings.shortcut(action).getDisplayText();
        var key = new Label(shortcut);
        key.getStyleClass().add("shortcut-key");
        key.setMinWidth(0);
        key.setMaxWidth(USE_PREF_SIZE);
        StackPane.setAlignment(key, Pos.BOTTOM_RIGHT);
        var image = image(assets.image(tool.id()), 48 * assets.visual(tool.id()).iconScale());
        var graphic = new StackPane(image, key);
        graphic.setPrefSize(54, 54);
        graphic.setMaxSize(54, 54);
        graphic.setMouseTransparent(true);
        var button = button(tool.category().name(), ToolMessages.tooltip(tool, shortcut,
                settings.shortcut(InputAction.EJECT_CANISTER).getDisplayText()));
        button.getStyleClass().add("tool-slot");
        button.setGraphic(graphic);
        return button;
    }

    private static Button iconButton(ToolAssets assets, Icon icon, double size) {
        String name = icon.name().toLowerCase(Locale.ROOT);
        Button button = button(name, ToolMessages.toolbarLabel(name));
        button.setGraphic(image(assets.icon(icon), size));
        return button;
    }

    private static ImageView image(Image source, double size) {
        var view = new ImageView(source);
        view.setFitWidth(size);
        view.setFitHeight(size);
        view.setPreserveRatio(true);
        view.setSmooth(true);
        view.setMouseTransparent(true);
        return view;
    }

    private static Button button(String name, String text) {
        Button button = new Button();
        button.setId("toolbar-" + name.toLowerCase(Locale.ROOT));
        button.setAccessibleText(text);
        button.setFocusTraversable(false);
        var tooltip = new Tooltip(text);
        tooltip.setShowDelay(Duration.millis(500));
        tooltip.getStyleClass().add("toolbar-tip");
        // A popup has its own scene and cannot rely on the overlay's CSS scope.
        tooltip.getScene().getStylesheets().add(STYLES);
        button.setTooltip(tooltip);
        return button;
    }
}
