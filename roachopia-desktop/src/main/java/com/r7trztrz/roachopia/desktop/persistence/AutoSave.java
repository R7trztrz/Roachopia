package com.r7trztrz.roachopia.desktop.persistence;

import com.r7trztrz.roachopia.core.economy.PlayerState;

import java.io.IOException;
import java.time.Instant;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * Observes complete transactions on the game thread. Only immutable snapshots reach
 * the writer. At most one write runs while later changes coalesce on the game thread.
 *
 * @author Simon Tian
 */
final class AutoSave implements AutoCloseable {
    private static final long SECOND = 1_000_000_000L;
    private final ExecutorService writer = Executors.newSingleThreadExecutor(task ->
            new Thread(task, "roachopia-save"));
    private final PlayerSaveMapper mapper;
    private final PlayerState player;
    private final PlayerSaveStore store;
    private final Consumer<IOException> status;
    private CompletableFuture<IOException> pending;
    private long walletRevision;
    private long equipment;
    private long storage;
    private boolean dirty;
    private boolean urgent;
    private boolean failed;
    private long firstChange;
    private long lastChange;

    AutoSave(PlayerSaveMapper mapper, PlayerState player, PlayerSaveStore store, Consumer<IOException> status) {
        this.mapper = mapper;
        this.player = player;
        this.store = store;
        this.status = status;
        remember();
    }

    private void remember() {
        walletRevision = player.wallet().revision();
        equipment = player.equipment().progressRevision();
        storage = player.vacuums().revision();
    }

    private void observe(long now) {
        boolean transaction = player.wallet().revision() != walletRevision;
        if (transaction || equipment != player.equipment().progressRevision()
                || storage != player.vacuums().revision()) {
            if (!dirty) {
                firstChange = now;
            }
            dirty = true;
            urgent |= transaction;
            lastChange = now;
            remember();
        }
    }

    /** Called once per JavaFX pulse, independently of overlay visibility. */
    void tick(long now) {
        observe(now);
        if (pending != null) {
            if (!pending.isDone()) {
                return;
            }
            var error = finish();
            if (error != null) {
                firstChange = lastChange = now;
                dirty = true;
                urgent = false;
            }
        }
        if (dirty && (urgent || now - lastChange >= SECOND || now - firstChange >= 5 * SECOND)) {
            submit();
        }
    }

    private void submit() {
        var snapshot = mapper.snapshot(player, Instant.now());
        pending = CompletableFuture.supplyAsync(() -> {
            try {
                store.save(snapshot);
                return null;
            } catch (IOException | RuntimeException error) {
                return new IOException("Failed to save player progress", error);
            }
        }, writer);
        dirty = urgent = false;
    }

    private IOException finish() {
        var error = pending.join();
        pending = null;
        if (failed != (error != null)) {
            failed = error != null;
            status.accept(error);
        }
        return error;
    }

    /** Wait for the active write, then flush any newer progress or retry a failed write. */
    @Override
    public void close() throws IOException {
        try {
            observe(System.nanoTime());
            if (pending != null && finish() != null) {
                dirty = true;
            }
            if (dirty) {
                submit();
                var failure = finish();
                if (failure != null) {
                    throw failure;
                }
            }
        } finally {
            writer.shutdown();
        }
    }
}
