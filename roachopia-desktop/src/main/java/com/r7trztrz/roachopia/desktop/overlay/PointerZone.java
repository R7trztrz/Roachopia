package com.r7trztrz.roachopia.desktop.overlay;

/**
 * Identifies the destination under the pointer independently of the equipped tool.
 *
 * @author Simon Tian
 */
enum PointerZone {
    PLAYFIELD("游戏区域"), TOOLBAR("工具栏"), SHOP("商店"), CONTROL("其他控件"), OUTSIDE("窗口外");

    final String label;

    PointerZone(String label) {
        this.label = label;
    }
}
