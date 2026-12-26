package com.r7trztrz.roachopia.desktop.shop;

import java.text.MessageFormat;
import java.util.Locale;
import java.util.ResourceBundle;

/**
 * Localized labels shared by the catalog and comparison rows.
 *
 * @author Simon Tian
 */
final class ShopText {
    private static final ResourceBundle TEXT = ResourceBundle.getBundle("i18n.shop", Locale.SIMPLIFIED_CHINESE);

    private ShopText() {
    }

    static String label(String group, Enum<?> key) {
        return text(group + "." + key.name().toLowerCase(Locale.ROOT));
    }

    static String format(String key, Object... values) {
        return new MessageFormat(text(key), TEXT.getLocale()).format(values);
    }

    static String text(String key) {
        return TEXT.getString(key);
    }
}
