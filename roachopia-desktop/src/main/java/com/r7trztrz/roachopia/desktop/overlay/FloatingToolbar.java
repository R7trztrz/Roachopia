package com.r7trztrz.roachopia.desktop.overlay;

import com.r7trztrz.roachopia.core.economy.Equipment;
import com.r7trztrz.roachopia.core.economy.SaleResult;
import com.r7trztrz.roachopia.core.tool.ToolCategory;
import com.r7trztrz.roachopia.core.tool.ToolDefinition;
import com.r7trztrz.roachopia.desktop.asset.ToolAssets;
import com.r7trztrz.roachopia.desktop.asset.ToolVisuals.Icon;
import com.r7trztrz.roachopia.desktop.i18n.ToolMessages;
import com.r7trztrz.roachopia.desktop.settings.DesktopSettings;
import com.r7trztrz.roachopia.desktop.settings.DesktopSettings.Anchor;
import com.r7trztrz.roachopia.desktop.settings.DesktopSettings.Toolbar;
import com.r7trztrz.roachopia.desktop.settings.InputAction;
import com.r7trztrz.roachopia.desktop.settings.SettingsStore;
import javafx.css.PseudoClass;
import javafx.geometry.Point2D;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.util.Duration;

import java.io.IOException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * Displays the equipped tools above the game canvas without participating in frame rendering.
 *
 * @author Simon Tian
 */
final class FloatingToolbar extends HBox {
    private static final String STYLES = FloatingToolbar.class.getResource("/styles/toolbar.css").toExternalForm();

    private static final PseudoClass COLLAPSED = PseudoClass.getPseudoClass("collapsed");
    private static final double DRAG_THRESHOLD = 5;
    private static final double EDGE = 6;
    private static final PseudoClass SELECTED = PseudoClass.getPseudoClass("selected");
    private final EnumMap<ToolCategory, Button> slots = new EnumMap<>(ToolCategory.class);
    private final ToolAssets assets;
    private final SettingsStore settings;
    private final Runnable putAway;
    private final List<Node> expanded;
    private final Button toolbox;
    private final Button shop;
    private final Label proceeds = new Label();
    private long pendingProceeds;
    private double proceedsUntil;
    private Toolbar state;
    private Point2D press;
    private Point2D origin;
    private Point2D dragPosition;

    FloatingToolbar(ToolAssets assets, Equipment equipment, SettingsStore settings,
                    Consumer<ToolCategory> toggle, Runnable putAway) {
        this.assets = assets;
        this.settings = settings;
        this.putAway = putAway;
        state = settings.current().toolbar();
        setId("floating-toolbar");
        setAlignment(Pos.CENTER);
        setMaxSize(USE_PREF_SIZE, USE_PREF_SIZE);
        getStylesheets().add(STYLES);

        Button grip = iconButton(assets, Icon.GRIP, 26);
        Button fold = iconButton(assets, Icon.FOLD, 20);
        toolbox = iconButton(assets, Icon.TOOLBOX, 44);
        installDrag(grip);
        installDrag(toolbox);
        fold.setOnAction(event -> change(new Toolbar(state.anchor(), true)));
        toolbox.setOnAction(event -> change(new Toolbar(state.anchor(), false)));

        expanded = new ArrayList<>();
        expanded.add(grip);
        for (var slot : ToolCategory.values()) {
            var button = button(slot.name(), ToolMessages.categoryName(slot));
            button.getStyleClass().add("tool-slot");
            button.setOnAction(event -> toggle.accept(slot));
            slots.put(slot, button);
            refreshTool(equipment.equipped(slot));
            expanded.add(button);
        }
        Region divider = new Region();
        divider.getStyleClass().add("toolbar-divider");
        shop = iconButton(assets, Icon.SHOP, 44);
        String shopHint = ToolMessages.toolbarLabel("shop") + " · "
                + settings.current().shortcut(InputAction.TOGGLE_SHOP).getDisplayText();
        shop.getTooltip().setText(shopHint);
        shop.setAccessibleText(shopHint);
        proceeds.setId("shop-proceeds");
        proceeds.setGraphic(image(assets.icon(Icon.COIN), 15));
        proceeds.setVisible(false);
        proceeds.setMinWidth(USE_PREF_SIZE);
        StackPane.setAlignment(proceeds, Pos.BOTTOM_CENTER);
        proceeds.setMouseTransparent(true);
        var shopIcon = new StackPane(shop.getGraphic(), proceeds);
        shopIcon.setPrefSize(54, 54);
        shopIcon.setMaxSize(54, 54);
        shopIcon.setMouseTransparent(true);
        shop.setGraphic(shopIcon);
        expanded.addAll(List.of(divider, shop, fold));
        displayState();
    }

    /** A normal button action is distinct from dragging cargo into the sale zone. */
    void onShopAction(Runnable action) {
        shop.setOnAction(event -> action.run());
    }

    /** Ignore selection while the pointer owns a drag, even before it crosses the threshold. */
    boolean prepareSelection() {
        if (press != null) {
            return false;
        }
        if (state.collapsed()) {
            change(new Toolbar(state.anchor(), false));
        }
        return true;
    }

    /** The controller owns selection. Buttons only reflect it, including the empty state. */
    void showSelection(ToolCategory selected) {
        slots.forEach((slot, button) -> button.pseudoClassStateChanged(SELECTED, slot == selected));
    }

    /** Only completed sales contribute to the next frame's receipt. */
    void recordSale(SaleResult sale) {
        pendingProceeds = Math.addExact(pendingProceeds, sale.proceeds());
    }

    void updateProceeds(double now) {
        if (pendingProceeds > 0) {
            proceeds.setText("+" + pendingProceeds);
            proceeds.setVisible(true);
            proceedsUntil = now + .8;
        } else if (proceeds.isVisible() && now >= proceedsUntil) {
            proceeds.setVisible(false);
        }
        pendingProceeds = 0;
    }

    void clearProceeds() {
        pendingProceeds = 0;
        proceeds.setVisible(false);
    }

    /** The shop is a child of the movable toolbar and is detached while folded. */
    boolean shopContains(Point2D local) {
        return shop.getParent() == this && shop.isVisible() && !shop.isMouseTransparent()
                && shop.contains(shop.parentToLocal(local));
    }

    private void displayState() {
        pseudoClassStateChanged(COLLAPSED, state.collapsed());
        getChildren().setAll(state.collapsed() ? List.of(toolbox) : expanded);
    }

    void reset() {
        change(new Toolbar(null, false));
    }

    private void change(Toolbar next) {
        cancelDrag();
        putAway.run();
        boolean resize = state.collapsed() != next.collapsed();
        state = next;
        if (resize) {
            displayState();
        }
        getParent().requestLayout();
        save();
    }

    private void save() {
        if (settings.isReadOnly() || state.equals(settings.current().toolbar())) {
            return;
        }
        try {
            settings.save(settings.current().withToolbar(state));
        } catch (IOException error) {
            // Keep the current session usable even on read-only portable media.
            System.getLogger(FloatingToolbar.class.getName()).log(System.Logger.Level.WARNING,
                    "Cannot save toolbar position", error);
        }
    }

    /** Clamp the visible position only. A temporary resize must not overwrite the preferred anchor. */
    void place(double width, double height) {
        if (dragPosition != null) {
            moveWithin(dragPosition.getX(), dragPosition.getY(), width, height);
            return;
        }
        Anchor anchor = state.anchor();
        double x = anchor == null ? width / 2 : width * anchor.x();
        double y = anchor == null ? height - 24 - getHeight() / 2 : height * anchor.y();
        moveWithin(x - getWidth() / 2, y - getHeight() / 2, width, height);
    }

    private void moveWithin(double x, double y, double width, double height) {
        relocate(snapPositionX(clamp(x, width - getWidth())), snapPositionY(clamp(y, height - getHeight())));
    }

    private static double clamp(double value, double space) {
        double inset = Math.min(EDGE, Math.max(0, space / 2));
        return Math.max(inset, Math.min(value, space - inset));
    }

    private void installDrag(Button handle) {
        // Own the press/release pair so a drag cannot also fire the toolbox button.
        handle.addEventFilter(MouseEvent.MOUSE_PRESSED, event -> {
            if (event.getButton() == MouseButton.PRIMARY) {
                press = new Point2D(event.getSceneX(), event.getSceneY());
                origin = new Point2D(getLayoutX(), getLayoutY());
                dragPosition = null;
                event.consume();
            }
        });
        handle.addEventFilter(MouseEvent.MOUSE_DRAGGED, event -> {
            if (press != null && event.isPrimaryButtonDown()) {
                drag(event);
                event.consume();
            }
        });
        handle.addEventFilter(MouseEvent.MOUSE_RELEASED, event -> {
            if (press == null || event.getButton() != MouseButton.PRIMARY) {
                return;
            }
            event.consume();
            drag(event);
            boolean moved = dragPosition != null;
            double width = getParent().getLayoutBounds().getWidth();
            double height = getParent().getLayoutBounds().getHeight();
            cancelDrag();
            if (moved && width >= getWidth() && height >= getHeight()) {
                var anchor = new Anchor((getLayoutX() + getWidth() / 2) / width,
                        (getLayoutY() + getHeight() / 2) / height);
                state = new Toolbar(anchor, state.collapsed());
                save();
            } else if (!moved && handle == toolbox) {
                toolbox.fire();
            }
        });
    }

    private void drag(MouseEvent event) {
        double dx = event.getSceneX() - press.getX();
        double dy = event.getSceneY() - press.getY();
        if (dragPosition == null && Math.hypot(dx, dy) < DRAG_THRESHOLD) {
            return;
        }
        dragPosition = origin.add(dx, dy);
        var bounds = getParent().getLayoutBounds();
        moveWithin(dragPosition.getX(), dragPosition.getY(), bounds.getWidth(), bounds.getHeight());
    }

    boolean isDragging() {
        return press != null;
    }

    void cancelDrag() {
        press = null;
        origin = null;
        dragPosition = null;
    }

    ImageView refreshTool(ToolDefinition tool) {
        var button = slots.get(tool.category());
        var bindings = settings.current();
        InputAction action = InputAction.forSlot(tool.category());
        String shortcut = bindings.shortcut(action).getDisplayText();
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
        String text = ToolMessages.tooltip(tool, shortcut,
                bindings.shortcut(InputAction.EJECT_CANISTER).getDisplayText());
        button.setAccessibleText(text);
        button.getTooltip().setText(text);
        button.setGraphic(graphic);
        return image;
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
