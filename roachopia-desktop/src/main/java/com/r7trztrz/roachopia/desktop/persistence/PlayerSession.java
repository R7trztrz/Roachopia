package com.r7trztrz.roachopia.desktop.persistence;

import com.r7trztrz.roachopia.core.economy.DeveloperProgress;
import com.r7trztrz.roachopia.core.economy.PlayerState;
import com.r7trztrz.roachopia.core.tool.ToolCatalog;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * Owns a single progress slot from before recovery through the last background write.
 *
 * @author Simon Tian
 */
public final class PlayerSession implements AutoCloseable {
    private final SaveLock lock;
    private final DeveloperProgress sandbox;
    private final PlayerState player;
    private final AutoSave saves;
    private final boolean recovered;
    private boolean closed;

    /**
     * A second process must never read, repair or write an active slot.
     *
     * @author Simon Tian
     */
    public static final class BusyException extends IOException {
        BusyException() {
            super("Player save already in use");
        }
    }

    private PlayerSession(SaveLock lock, PlayerSaveStore store, PlayerSaveStore.Loaded loaded,
                          ToolCatalog catalog, boolean developer, Consumer<IOException> status) {
        this.lock = lock;
        recovered = loaded.source() == PlayerSaveStore.Source.BACKUP;
        var mapper = new PlayerSaveMapper(catalog);
        var restored = mapper.restore(loaded.save());
        sandbox = developer ? DeveloperProgress.restore(catalog, restored) : null;
        player = developer ? sandbox.player() : restored;
        saves = new AutoSave(mapper, player, store, status);
    }

    /** An empty result means the player explicitly declined recovery. */
    public static Optional<PlayerSession> open(Path root, boolean developer, ToolCatalog catalog,
                                               BooleanSupplier confirm, Consumer<IOException> status)
            throws IOException {
        var store = new PlayerSaveStore(root, developer, catalog);
        var lock = store.lock();
        try {
            PlayerSaveStore.Loaded loaded;
            try {
                loaded = store.loadOrCreate();
            } catch (PlayerSaveStore.RecoveryRequiredException damaged) {
                if (!confirm.getAsBoolean()) {
                    lock.close();
                    return Optional.empty();
                }
                loaded = store.createAfterConfirmation();
            }
            return Optional.of(new PlayerSession(lock, store, loaded, catalog, developer, status));
        } catch (IOException | RuntimeException failure) {
            lock.close();
            throw failure;
        }
    }

    public PlayerState player() {
        return player;
    }

    public Optional<DeveloperProgress> sandbox() {
        return Optional.ofNullable(sandbox);
    }

    public boolean recovered() {
        return recovered;
    }

    public void tick(long now) {
        if (!closed) {
            saves.tick(now);
        }
    }

    @Override
    public void close() throws IOException {
        if (!closed) {
            closed = true;
            try (lock) {
                saves.close();
            }
        }
    }
}
