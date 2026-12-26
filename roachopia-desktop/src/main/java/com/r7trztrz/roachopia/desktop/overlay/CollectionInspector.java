package com.r7trztrz.roachopia.desktop.overlay;

import com.r7trztrz.roachopia.core.entity.Corpse;
import com.r7trztrz.roachopia.core.tool.ToolCatalog;
import com.r7trztrz.roachopia.core.tool.ToolController;
import com.r7trztrz.roachopia.core.tool.ToolId;
import com.r7trztrz.roachopia.core.tool.ToolSpec;
import com.r7trztrz.roachopia.core.world.GameWorld;
import com.r7trztrz.roachopia.desktop.i18n.I18n;
import com.r7trztrz.roachopia.desktop.i18n.ToolMessages;
import javafx.geometry.HPos;
import javafx.scene.control.Label;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Priority;

import java.math.BigInteger;
import java.util.List;

/**
 * Read-only session inventory. A dragged canister is counted once, outside ground stock.
 *
 * @author Simon Tian
 */
final class CollectionInspector extends GridPane {
    private final Label held = row(I18n.DEVELOPER.text("cargo.held"), "dev-held");
    private final Label hand = row(ToolMessages.name(ToolId.HAND_VACUUM), "dev-hand-load");
    private final Label power = row(ToolMessages.name(ToolId.POWER_VACUUM), "dev-power-load");
    private final Label ground = row(I18n.DEVELOPER.text("cargo.ground"), "dev-ground");
    private final ToolCatalog catalog;

    CollectionInspector(ToolCatalog catalog) {
        this.catalog = catalog;
        setId("dev-inventory");
        setVgap(3);
        setHgap(12);
    }

    private Label row(String title, String id) {
        var name = new Label(title);
        var value = new Label();
        value.setId(id);
        setHgrow(value, Priority.ALWAYS);
        setHalignment(value, HPos.RIGHT);
        addRow(getRowCount(), name, value);
        return value;
    }

    void refresh(GameWorld world, ToolController tools) {
        var drag = tools.canisterDrag().orElse(null);
        long count = 0;
        int jars = 0;
        // A diagnostic sum across independent batches may exceed the wallet limit.
        var total = BigInteger.ZERO;
        for (var can : world.canisters()) {
            if (drag != null && drag.id().equals(can.id())) {
                held.setText(I18n.DEVELOPER.format("cargo.drag", can.count(), can.totalSaleValue()));
            } else {
                jars++;
                count += can.count();
                total = total.add(BigInteger.valueOf(can.totalSaleValue()));
            }
        }
        if (drag == null) {
            var cargo = tools.carriedCorpses();
            held.setText(cargo.isEmpty() ? I18n.DEVELOPER.text("cargo.empty")
                    : I18n.DEVELOPER.format("cargo.value", cargo.size(), value(cargo)));
        }
        ground.setText(I18n.DEVELOPER.format("cargo.jars", jars, count, total));
        showLoad(hand, tools, ToolId.HAND_VACUUM);
        showLoad(power, tools, ToolId.POWER_VACUUM);
    }

    private void showLoad(Label label, ToolController tools, ToolId id) {
        var load = tools.vacuumLoad(id);
        var spec = (ToolSpec.VacuumSpec) catalog.get(id).spec();
        label.setText(I18n.DEVELOPER.format("cargo.load", load.size(), spec.capacity(), value(load)));
    }

    private static BigInteger value(List<Corpse> cargo) {
        var sum = BigInteger.ZERO;
        for (var body : cargo) {
            sum = sum.add(BigInteger.valueOf(body.saleValue()));
        }
        return sum;
    }
}
