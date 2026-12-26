package com.r7trztrz.roachopia.desktop.shop;

import com.r7trztrz.roachopia.desktop.asset.ShopAssets;
import com.r7trztrz.roachopia.desktop.i18n.ToolMessages;
import com.r7trztrz.roachopia.desktop.settings.DesktopSettings;
import com.r7trztrz.roachopia.desktop.settings.DesktopSettings.Shop;
import com.r7trztrz.roachopia.desktop.settings.SettingsStore;
import javafx.css.PseudoClass;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import java.io.IOException;
import java.text.NumberFormat;
import java.util.EnumMap;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * Reusable store window in overlay coordinates. Its local layout stays at design
 * size even when a small display requires a uniform scale.
 *
 * @author Simon Tian
 */
public final class ShopPane extends BorderPane {
    private static final double WIDTH = 900;
    private static final double HEIGHT = 560;
    private static final PseudoClass CURRENT = PseudoClass.getPseudoClass("current");

    private final ShopAssets assets;
    private final ShopCatalog catalog;
    private final ShopShelf shelf;
    private final Label balance = new Label();
    private final EnumMap<ShopCategory, Button> tabs = new EnumMap<>(ShopCategory.class);
    private final ShopPlacement placement;
    private final ShopTransition transition;
    private final ShopFeedback feedback;
    private long displayedBalance;
    private final Consumer<Shop> save;
    private Shop state;

    ShopPane(ShopAssets assets, ShopCatalog catalog, ShopCheckout checkout) {
        this(assets, catalog, checkout, DesktopSettings.defaults().shop(), ignored -> {});
    }

    public ShopPane(ShopAssets assets, ShopCatalog catalog, ShopCheckout checkout, SettingsStore settings) {
        this(assets, catalog, checkout, settings.current().shop(), next -> {
            if (!settings.isReadOnly() && !settings.current().shop().equals(next)) {
                try {
                    settings.save(settings.current().withShop(next));
                } catch (IOException error) {
                    System.getLogger(ShopPane.class.getName()).log(System.Logger.Level.WARNING,
                            "Cannot save shop preferences", error);
                }
            }
        });
    }

    private ShopPane(ShopAssets assets, ShopCatalog catalog, ShopCheckout checkout,
                     Shop initial, Consumer<Shop> save) {
        state = initial;
        this.save = save;
        this.assets = assets;
        this.catalog = catalog;
        feedback = new ShopFeedback(assets.animations(), this::canAnimate);
        shelf = new ShopShelf(assets, catalog, this::canAnimate, product -> checkout(checkout, product));
        setId("shop-pane");
        getStylesheets().add(ShopPane.class.getResource("/styles/shop.css").toExternalForm());
        setManaged(false);
        setVisible(false);
        setPickOnBounds(true);
        resize(WIDTH, HEIGHT);
        transition = new ShopTransition(this, assets.animations().window());
        var bar = header();
        setTop(bar);
        placement = new ShopPlacement(this, bar, state.anchor(), anchor -> {
            state = new Shop(anchor, state.category(), state.animationsEnabled());
            save.accept(state);
        });
        setLeft(sidebar());
        setCenter(shelf);
    }

    private void checkout(ShopCheckout checkout, ShopCatalog.Product product) {
        if (!isOpen()) {
            return;
        }
        boolean purchased = product.status() == ShopCatalog.Status.AVAILABLE;
        var next = catalog.products(state.category()).stream()
                .filter(item -> item.requiredTool().orElse(null) == product.id())
                .findFirst();
        boolean changed = checkout.submit(product);
        refresh();
        if (changed) {
            if (canAnimate()) {
                shelf.celebrate(product, purchased ? next.map(ShopCatalog.Product::id).orElse(null) : null);
            }
            feedback.notice(ShopText.format(purchased ? "purchased" : "equipped", product.name()));
        } else {
            feedback.notice(ShopText.text(catalog.balance() < product.price() && purchased
                    ? "status.insufficient_funds" : "checkoutChanged"));
        }
    }

    private HBox header() {
        var title = label(ToolMessages.toolbarLabel("shop"), "shop-title");
        var brand = label(ShopText.text("brand.platform"), "shop-brand");
        HBox.setHgrow(feedback, Priority.ALWAYS);
        balance.setId("shop-balance");
        balance.setGraphic(image(assets.coin(), 22));
        var close = new Button("×");
        close.setId("shop-close");
        close.setAccessibleText(ShopText.text("close"));
        close.setFocusTraversable(false);
        close.setOnAction(event -> hide());
        var bar = new HBox(12, image(assets.television(), 48), title, brand, feedback, balance, close);
        bar.setId("shop-header");
        bar.setAlignment(Pos.CENTER_LEFT);
        return bar;
    }

    private VBox sidebar() {
        var side = new VBox(4);
        side.setId("shop-sidebar");
        side.setAlignment(Pos.TOP_CENTER);
        for (var entry : ShopCategory.values()) {
            var tab = new Button(entry.title());
            tab.setId("shop-tab-" + entry.name().toLowerCase(Locale.ROOT));
            tab.getStyleClass().add("shop-tab");
            tab.setFocusTraversable(false);
            tab.setMaxWidth(Double.MAX_VALUE);
            tab.setAlignment(Pos.CENTER_LEFT);
            if (entry.slot().isPresent()) {
                var starter = catalog.products(entry).get(0);
                tab.setGraphic(image(assets.product(starter.id()), 27));
            } else {
                tab.getStyleClass().add("shop-future");
                var icon = new StackPane(image(assets.lock(), 21));
                icon.setPrefWidth(27);
                tab.setGraphic(icon);
            }
            tab.setOnAction(event -> {
                if (state.category() != entry) {
                    state = new Shop(state.anchor(), entry, state.animationsEnabled());
                    save.accept(state);
                }
                refresh(true);
                shelf.fadeIn();
            });
            tabs.put(entry, tab);
            side.getChildren().add(tab);
        }
        var spacer = new Region();
        VBox.setVgrow(spacer, Priority.ALWAYS);
        var host = image(assets.host(), 112);
        host.setId("shop-host");
        host.setAccessibleText(ShopText.text("host"));
        side.getChildren().addAll(spacer, host, label(ShopText.text("brand.company"), "shop-brand"),
                label(ShopText.text("brand.companyName"), "shop-company"));
        return side;
    }

    public boolean isOpen() {
        return transition.isOpen();
    }

    private boolean animated() {
        return state.animationsEnabled() && getScene() != null && getScene().getWindow() != null
                && getScene().getWindow().isShowing();
    }

    private boolean canAnimate() {
        return isOpen() && animated();
    }

    public void animateToolbarIcon(ImageView icon) {
        feedback.bounceIcon(icon);
    }

    public void notifyProgress(boolean reset) {
        if (isOpen()) {
            feedback.notice(ShopText.text(reset ? "resetProgress" : "funded"));
        }
    }

    public void show() {
        displayedBalance = catalog.balance();
        transition.change(true, animated());
        refresh(true);
    }

    public void hide() {
        close(animated());
    }

    public void hideImmediately() {
        close(false);
    }

    private void close(boolean animate) {
        cancelDrag();
        transition.change(false, animate);
        shelf.stop();
        feedback.clear();
    }

    /** Refresh on opening or a progress change, never on every animation frame. */
    public void refresh() {
        refresh(false);
    }

    private void refresh(boolean resetSelection) {
        if (isOpen()) {
            long amount = catalog.balance();
            balance.setText(coins(amount));
            feedback.balance(balance.getGraphic(), amount - displayedBalance);
            displayedBalance = amount;
            tabs.forEach((entry, tab) -> tab.pseudoClassStateChanged(CURRENT, entry == state.category()));
            shelf.display(state.category(), resetSelection);
        }
    }

    public void fit(double width, double height) {
        placement.fit(width, height);
    }

    public void cancelDrag() {
        placement.cancel();
    }

    public void resetPosition() {
        placement.reset();
    }

    static String coins(long amount) {
        return NumberFormat.getIntegerInstance(Locale.SIMPLIFIED_CHINESE).format(amount);
    }

    static Label label(String text, String style) {
        var label = new Label(text);
        label.getStyleClass().add(style);
        return label;
    }

    static ImageView image(Image source, double size) {
        var view = new ImageView(source);
        view.setFitHeight(size);
        view.setFitWidth(size);
        view.setPreserveRatio(true);
        view.setMouseTransparent(true);
        return view;
    }
}
