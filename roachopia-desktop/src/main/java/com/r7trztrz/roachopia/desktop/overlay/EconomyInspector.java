package com.r7trztrz.roachopia.desktop.overlay;

import com.r7trztrz.roachopia.core.economy.DeveloperProgress;
import com.r7trztrz.roachopia.core.tool.ToolId;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.util.Locale;

/**
 * Sandbox-only wallet and ownership controls. Progress changes use the same
 * overlay refresh path as developer equipment switches.
 *
 * @author Simon Tian
 */
final class EconomyInspector extends VBox {
    private final DeveloperProgress sandbox;
    private final OverlayWindow overlay;
    private final Label summary = new Label();
    private final Label error = new Label();
    private long revision = -1;

    EconomyInspector(DeveloperProgress sandbox, OverlayWindow overlay, Runnable reload) {
        super(5);
        this.sandbox = sandbox;
        this.overlay = overlay;
        summary.setId("dev-upgrade-cost");
        var input = new TextField();
        input.setId("dev-amount");
        input.setPromptText("输入非负整数");
        input.setPrefColumnCount(10);
        HBox.setHgrow(input, Priority.ALWAYS);
        var set = command("设置余额", "dev-set-balance", () -> {
            String value = input.getText().strip();
            if (!value.matches("[0-9]+")) {
                throw new NumberFormatException();
            }
            long amount = Long.parseLong(value);
            change(() -> sandbox.setBalance(amount));
        });
        input.setOnAction(event -> set.fire());
        var unlock = command("全部解锁", "dev-unlock", () -> {
            change(sandbox::unlockAll);
            reload.run();
        });
        var reset = command("重置进度", "dev-reset-progress", () -> {
            overlay.applyDeveloperChange(sandbox::reset, true);
            reload.run();
        });
        reset.getStyleClass().add("clear");
        reset.setTooltip(new Tooltip("仅重置测试金币、装备和机内装载，保留桌面内容"));
        var fund = command("补足试购金币", "dev-fund", () -> {
            change(sandbox::fundRemaining);
            overlay.showFundingNotice();
        });
        error.setId("dev-economy-error");
        error.setVisible(false);
        error.managedProperty().bind(error.visibleProperty());
        getChildren().addAll(summary, new HBox(5, increment(1000, "dev-add-coins"),
                        increment(10000, "dev-add-10k"), increment(100000, "dev-add-100k")),
                new HBox(5, input, set, command("清空金币", "dev-clear-coins", () -> change(() -> sandbox.setBalance(0)))),
                new HBox(5, fund, unlock, reset), error);
        refresh();
    }

    void refresh() {
        var gear = sandbox.player().equipment();
        if (gear.progressRevision() != revision) {
            revision = gear.progressRevision();
            summary.setText(String.format(Locale.CHINA, "已拥有 %d / %d     剩余升级成本 %,d",
                    gear.ownedTools().size(), ToolId.values().length, sandbox.remainingCost()));
        }
    }

    private void change(Runnable command) {
        overlay.applyDeveloperChange(command, false);
    }

    private Button increment(long amount, String id) {
        return command(String.format(Locale.CHINA, "+%,d", amount), id, () -> {
            Math.addExact(sandbox.player().wallet().balance(), amount);
            change(() -> sandbox.addCoins(amount));
        });
    }

    private Button command(String name, String id, Runnable action) {
        var button = new Button(name);
        button.setId(id);
        button.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(button, Priority.ALWAYS);
        button.setOnAction(event -> {
            error.setVisible(false);
            try {
                action.run();
            } catch (NumberFormatException | ArithmeticException invalid) {
                error.setText("请输入有效的非负整数，余额不能溢出");
                error.setVisible(true);
            }
        });
        return button;
    }
}
