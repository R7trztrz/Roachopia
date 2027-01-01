package com.r7trztrz.roachopia.bilibili.auth.account;

import com.r7trztrz.roachopia.bilibili.http.LimitedBodySubscriber;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.time.Duration;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Anonymous avatar download. Inspect dimensions in memory before handing bytes to JavaFX.
 * No redirects, cookies, file cache or user-supplied destinations.
 *
 * @author Simon Tian
 */
public final class AvatarLoader {
    private static final int MAX_BYTES = 2 * 1024 * 1024;
    private static final int MAX_SIDE = 2048;
    private static final Set<String> HOSTS = Set.of("i0.hdslb.com", "i1.hdslb.com", "i2.hdslb.com");
    private final HttpClient client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER)
            .connectTimeout(Duration.ofSeconds(5)).build();

    static Optional<URI> source(String value) {
        if (value == null || value.length() > 1024) return Optional.empty();
        try {
            String normalized = value.startsWith("//") ? "https:" + value : value.replaceFirst("^http:", "https:");
            var uri = URI.create(normalized);
            if (!"https".equals(uri.getScheme()) || uri.getHost() == null || !HOSTS.contains(uri.getHost())
                    || !uri.getHost().equals(uri.getRawAuthority()) || uri.getRawQuery() != null
                    || uri.getRawFragment() != null || !uri.getRawPath().matches("/bfs/(face|member)/[A-Za-z0-9_-]+[.](jpg|jpeg|png)")) {
                return Optional.empty();
            }
            return Optional.of(uri);
        } catch (IllegalArgumentException invalid) {
            return Optional.empty();
        }
    }

    public Optional<byte[]> load(URI uri) throws InterruptedException {
        if (source(uri.toString()).filter(uri::equals).isEmpty()) return Optional.empty();
        var request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(8)).build();
        var pending = client.sendAsync(request, info -> new LimitedBodySubscriber(info, MAX_BYTES));
        try {
            byte[] bytes = pending.get(8, TimeUnit.SECONDS).body();
            return supported(bytes) ? Optional.of(bytes) : Optional.empty();
        } catch (InterruptedException interrupted) {
            pending.cancel(true);
            throw interrupted;
        } catch (TimeoutException | ExecutionException failed) {
            pending.cancel(true);
            return Optional.empty();
        }
    }

    static boolean supported(byte[] content) {
        if (content.length > MAX_BYTES) return false;
        try (var input = new MemoryCacheImageInputStream(new ByteArrayInputStream(content))) {
            var readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) return false;
            var reader = readers.next();
            try {
                if (!Set.of("PNG", "JPEG").contains(reader.getFormatName().toUpperCase(java.util.Locale.ROOT))) return false;
                reader.setInput(input, true, true);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                return width > 0 && width <= MAX_SIDE && height > 0 && height <= MAX_SIDE;
            } finally {
                reader.dispose();
            }
        } catch (IOException | RuntimeException invalid) {
            return false;
        }
    }
}
