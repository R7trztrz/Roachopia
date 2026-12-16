package com.r7trztrz.roachopia.desktop;

import javafx.application.Platform;
import org.junit.jupiter.api.extension.BeforeAllCallback;
import org.junit.jupiter.api.extension.ExtensionContext;

/**
 * Shares the single JavaFX toolkit across all opt-in graphics tests in this JVM.
 *
 * @author Simon Tian
 */
public final class JavaFxExtension implements BeforeAllCallback {
    @Override
    public void beforeAll(ExtensionContext context) {
        var store = context.getRoot().getStore(ExtensionContext.Namespace.create(JavaFxExtension.class));
        store.getOrComputeIfAbsent("toolkit", key -> {
            Platform.startup(() -> Platform.setImplicitExit(false));
            return (AutoCloseable) Platform::exit;
        }, AutoCloseable.class);
    }
}
