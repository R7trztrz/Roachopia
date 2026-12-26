package com.r7trztrz.roachopia.desktop.shop;

import com.r7trztrz.roachopia.desktop.i18n.I18n;

import java.util.Locale;

/**
 * Localized labels shared by the catalog and comparison rows.
 *
 * @author Simon Tian
 */
final class ShopText {
    private ShopText() {
    }

    static String label(String group, Enum<?> key) {
        return text(group + "." + key.name().toLowerCase(Locale.ROOT));
    }

    static String format(String key, Object... values) {
        return I18n.SHOP.format(key, values);
    }

    static String text(String key) {
        return I18n.SHOP.text(key);
    }
}
