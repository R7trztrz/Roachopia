package com.r7trztrz.roachopia.desktop.i18n;

import java.text.MessageFormat;
import java.util.Locale;
import java.util.ResourceBundle;

/**
 * Shared desktop bundles. Keep display language independent of the OS locale.
 *
 * @author Simon Tian
 */
public enum I18n {
    COMMON, DESKTOP, MESSAGES, SHOP, INTERACTION, DEVELOPER;

    private final ResourceBundle bundle;

    I18n() {
        String path = "i18n." + name().toLowerCase(Locale.ROOT);
        bundle = ResourceBundle.getBundle(path, Locale.SIMPLIFIED_CHINESE);
    }

    public String text(String key) {
        return bundle.getString(key);
    }

    public String format(String key, Object... arguments) {
        return new MessageFormat(text(key), bundle.getLocale()).format(arguments);
    }
}
