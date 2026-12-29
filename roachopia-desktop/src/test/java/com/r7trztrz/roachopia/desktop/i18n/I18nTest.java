package com.r7trztrz.roachopia.desktop.i18n;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.MessageFormat;
import java.util.ArrayList;
import java.util.Locale;
import java.util.ResourceBundle;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Guards desktop source against embedded Chinese and broken resource references.
 *
 * @author Simon Tian
 */
class I18nTest {
    private static final Pattern HAN = Pattern.compile("\\p{IsHan}");
    private static final Pattern ESCAPE = Pattern.compile("\\\\u+([0-9a-fA-F]{4})");
    private static final Pattern KEY = Pattern.compile(
            "I18n\\.(\\w+)\\.(text|format)\\(\\s*\"([^\"]+)\"\\s*[,)]");

    @Test
    void productionTextBelongsInBundles() throws IOException {
        Path root = Path.of("src/main/java");
        if (!Files.isDirectory(root)) {
            root = Path.of("roachopia-desktop").resolve(root);
        }
        var violations = new ArrayList<String>();
        try (var paths = Files.walk(root)) {
            var sources = paths.filter(path -> path.toString().endsWith(".java")).toList();
            assertFalse(sources.isEmpty());
            for (var path : sources) {
                String source = Files.readString(path);
                int line = 0;
                for (var value : source.lines().toList()) {
                    line++;
                    if (containsHan(value)) {
                        violations.add(path.getFileName() + ":" + line);
                    }
                }
                var reference = KEY.matcher(source);
                while (reference.find()) {
                    var bundle = I18n.valueOf(reference.group(1));
                    var key = reference.group(3);
                    assertFalse(bundle.text(key).isBlank(), reference.group());
                    if (reference.group(2).equals("format")) {
                        assertDoesNotThrow(() -> new MessageFormat(bundle.text(key), Locale.SIMPLIFIED_CHINESE), key);
                    }
                }
            }
        }
        assertTrue(violations.isEmpty(), () -> "Move Chinese text into i18n resources: " + violations);
    }

    private static boolean containsHan(String line) {
        if (HAN.matcher(line).find()) {
            return true;
        }
        var escape = ESCAPE.matcher(line);
        while (escape.find()) {
            if (Character.UnicodeScript.of(Integer.parseInt(escape.group(1), 16)) == Character.UnicodeScript.HAN) {
                return true;
            }
        }
        return false;
    }

    @Test
    void detectsLiteralAndEscapedText() {
        assertTrue(containsHan("中文"));
        assertTrue(containsHan("\\u4e2d"));
        assertFalse(containsHan("I18n.DESKTOP.text(\"title\")"));
    }

    @Test
    void everyDomainHasSimplifiedChineseResources() {
        for (var domain : I18n.values()) {
            String base = "i18n." + domain.name().toLowerCase(Locale.ROOT);
            var bundle = ResourceBundle.getBundle(base, Locale.SIMPLIFIED_CHINESE);
            assertEquals(Locale.SIMPLIFIED_CHINESE, bundle.getLocale(), base);
            assertFalse(bundle.keySet().isEmpty(), base);
            for (var key : bundle.keySet()) {
                assertFalse(domain.text(key).isBlank(), base + "." + key);
            }
        }
        assertEquals("待投放  100000", I18n.INTERACTION.format("queue.pending", 100_000));
        assertEquals("金币余额  " + Long.MAX_VALUE, I18n.DEVELOPER.format("balance", Long.MAX_VALUE));
    }
}
