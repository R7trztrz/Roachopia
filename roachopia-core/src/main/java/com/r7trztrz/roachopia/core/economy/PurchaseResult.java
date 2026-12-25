package com.r7trztrz.roachopia.core.economy;

import com.r7trztrz.roachopia.core.tool.ToolId;

import java.util.Objects;

/**
 * Immutable receipt. Rejections always report zero charged and the unchanged balance.
 *
 * @author Simon Tian
 */
public record PurchaseResult(ToolId toolId, PurchaseStatus status, long charged, long balanceAfter) {
    public PurchaseResult {
        Objects.requireNonNull(toolId);
        Objects.requireNonNull(status);
        if (charged < 0 || balanceAfter < 0 || (status != PurchaseStatus.SUCCESS && charged != 0)) {
            throw new IllegalArgumentException("Invalid purchase receipt");
        }
    }

    public boolean successful() {
        return status == PurchaseStatus.SUCCESS;
    }
}
