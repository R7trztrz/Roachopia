package com.r7trztrz.roachopia.desktop.shop;

import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.util.Locale;

import static com.r7trztrz.roachopia.desktop.shop.ShopPane.label;

/**
 * Renders catalog rows without inferring scores from localized text or tool levels.
 * A selected product uses the same column geometry as the equipped item.
 *
 * @author Simon Tian
 */
final class ShopAttributes extends VBox {
    ShopAttributes(ShopCatalog.Details details) {
        setId("shop-attributes");
        boolean single = details.selected().id() == details.equipped().id();
        var heading = line(ShopText.text(single ? "equippedAttributes" : "comparison"),
                label(ShopText.format("current", details.equipped().name()), "column-title"),
                single ? null : label(ShopText.format("selected", details.selected().name()), "column-title"), true);
        heading.getStyleClass().add("shop-heading");
        getChildren().add(heading);

        for (var row : details.rows()) {
            var current = value(row.current(), row.currentMeter(), single ? "standalone" : "baseline");
            HBox selected = null;
            if (!single) {
                String arrow = switch (row.change()) {
                    case BETTER -> " ↑";
                    case WORSE -> " ↓";
                    case SAME, DIFFERENT -> "";
                };
                selected = value(row.selected() + arrow, row.selectedMeter(), row.change().name().toLowerCase(Locale.ROOT));
            }
            var entry = line(row.attribute().label(), current, selected, false);
            entry.getStyleClass().add("attribute-row");
            entry.setMinHeight(Region.USE_PREF_SIZE);
            entry.setPrefHeight(details.rows().size() >= 6 ? 19 : 22);
            getChildren().add(entry);
        }
    }

    private HBox line(String name, Region current, Node selected, boolean header) {
        var key = label(name, "attribute-name");
        key.setPrefWidth(132);
        current.setPrefWidth(238);
        var line = new HBox(key, current);
        line.setAlignment(Pos.CENTER_LEFT);
        if (selected != null) {
            var separator = label(header ? "" : "→", "attribute-arrow");
            separator.setPrefWidth(46);
            line.getChildren().addAll(separator, selected);
        }
        return line;
    }

    private HBox value(String text, ToolComparison.Meter meter, String style) {
        var cell = new HBox(8);
        cell.setAlignment(Pos.CENTER_LEFT);
        cell.getStyleClass().addAll("attribute-value", style);
        if (meter.total() > 0) {
            var bar = new HBox(3);
            bar.setAlignment(Pos.CENTER_LEFT);
            for (int i = 0; i < meter.total(); i++) {
                var block = new Region();
                block.getStyleClass().add(i < meter.filled() ? "meter-filled" : "meter-empty");
                bar.getChildren().add(block);
            }
            cell.getChildren().add(bar);
        }
        cell.getChildren().add(label(text, "attribute-text"));
        return cell;
    }
}
