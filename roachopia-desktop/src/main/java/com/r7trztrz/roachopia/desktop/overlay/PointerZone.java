package com.r7trztrz.roachopia.desktop.overlay;

import com.r7trztrz.roachopia.desktop.i18n.I18n;

/**
 * Identifies the destination under the pointer independently of the equipped tool.
 *
 * @author Simon Tian
 */
enum PointerZone {
    PLAYFIELD(I18n.DEVELOPER.text("zone.playfield")),
    TOOLBAR(I18n.DEVELOPER.text("zone.toolbar")),
    SHOP(I18n.DEVELOPER.text("zone.shop")),
    CONTROL(I18n.DEVELOPER.text("zone.control")),
    OUTSIDE(I18n.DEVELOPER.text("zone.outside"));

    final String label;

    PointerZone(String label) {
        this.label = label;
    }
}
