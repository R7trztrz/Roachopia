package com.r7trztrz.roachopia.desktop.persistence;

import com.r7trztrz.roachopia.core.economy.DeveloperProgress;
import com.r7trztrz.roachopia.core.economy.PlayerState;
import com.r7trztrz.roachopia.core.tool.ToolCatalog;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.Arrays;
import java.util.UUID;

/**
 * Synchronous storage for one portable player slot. The caller owns the instance lock
 * and serializes writes. No operation reads mutable gameplay state from another thread.
 *
 * @author Simon Tian
 */
public final class PlayerSaveStore {
    private final Path primary;
    private final Path backup;
    private final boolean developer;
    private final ToolCatalog catalog;
    private final PlayerSaveCodec codec;

    public PlayerSaveStore(Path gameRoot, boolean developer, ToolCatalog catalog) {
        var saves = gameRoot.resolve("saves");
        var folder = developer ? saves.resolve("dev") : saves;
        primary = folder.resolve("player.json");
        backup = folder.resolve("player.json.bak");
        this.developer = developer;
        this.catalog = catalog;
        codec = new PlayerSaveCodec(catalog);
    }

    /**
     * Distinguishes a new identity from a normal load and a repaired primary file.
     *
     * @author Simon Tian
     */
    public enum Source {
        NEW, PRIMARY, BACKUP
    }

    /**
     * A validated snapshot ready for the session coordinator.
     *
     * @author Simon Tian
     */
    public record Loaded(PlayerSave save, Source source) {
    }

    /**
     * No valid copy exists. Only a confirmed user decision may create a new identity.
     *
     * @author Simon Tian
     */
    public static final class RecoveryRequiredException extends IOException {
        private RecoveryRequiredException(Path path, Document main, Document previous) {
            super("No valid player save or backup at " + path);
            if (main.invalid != null) {
                addSuppressed(main.invalid);
            }
            if (previous.invalid != null) {
                addSuppressed(previous.invalid);
            }
        }
    }

    /**
     * Keep exact original bytes for backup rotation, including unreadable JSON.
     * A missing file has neither bytes nor a parsing failure.
     *
     * @author Simon Tian
     */
    private record Document(byte[] bytes, PlayerSave save, IOException invalid) {
        boolean missing() {
            return bytes == null;
        }
    }

    /** Lock a stable sibling because publishing replaces the primary file itself. */
    SaveLock lock() throws IOException {
        return SaveLock.acquire(primary.resolveSibling("player.lock"));
    }

    public Loaded loadOrCreate() throws IOException {
        var main = read(primary);
        if (main.save != null) {
            return new Loaded(main.save, Source.PRIMARY);
        }
        var previous = read(backup);
        if (previous.save != null) {
            archiveInvalid(primary, main);
            publish(primary, previous.bytes, !main.missing());
            return new Loaded(previous.save, Source.BACKUP);
        }
        if (main.missing() && previous.missing()) {
            return create(false);
        }
        throw new RecoveryRequiredException(primary, main, previous);
    }

    /** Recheck the slot after the confirmation dialog. Never discard a newly recovered copy. */
    public Loaded createAfterConfirmation() throws IOException {
        var main = read(primary);
        var previous = read(backup);
        if (main.save != null || previous.save != null || (main.missing() && previous.missing())) {
            throw new IOException("Save slot changed; reload before proceeding");
        }
        archiveInvalid(primary, main);
        archiveInvalid(backup, previous);
        return create(true);
    }

    private Loaded create(boolean replace) throws IOException {
        var player = developer ? new DeveloperProgress(catalog).player() : new PlayerState(catalog);
        var save = new PlayerSaveMapper(catalog).snapshot(player, Instant.now());
        var bytes = codec.encode(save);
        publish(primary, bytes, replace);
        publish(backup, bytes, replace);
        return new Loaded(save, Source.NEW);
    }

    /** Rotate only a verified primary. A failed second move leaves a complete previous generation. */
    public void save(PlayerSave snapshot) throws IOException {
        byte[] bytes = codec.encode(snapshot);
        var main = read(primary);
        if (main.save == null) {
            throw new IOException("Load or recover the player slot before saving: " + primary, main.invalid);
        }
        if (!main.save.playerId().equals(snapshot.playerId())
                || !main.save.createdAt().equals(snapshot.createdAt())) {
            throw new IOException("Cannot replace a different player identity");
        }
        var previous = read(backup);
        archiveInvalid(backup, previous);
        publish(backup, main.bytes, !previous.missing());
        publish(primary, bytes, true);
    }

    private Document read(Path path) throws IOException {
        byte[] bytes;
        try {
            bytes = Files.readAllBytes(path);
        } catch (NoSuchFileException missing) {
            return new Document(null, null, null);
        }
        // Only decoding errors count as corruption. Access and device failures propagate.
        try {
            return new Document(bytes, codec.decode(bytes), null);
        } catch (SaveMigration.UnsupportedVersionException unsupported) {
            throw unsupported;
        } catch (IOException invalid) {
            return new Document(bytes, null, new IOException("Cannot decode " + path, invalid));
        }
    }

    private static void archiveInvalid(Path path, Document document) throws IOException {
        if (document.invalid != null) {
            var archive = path.resolveSibling(path.getFileName() + ".corrupt-" + UUID.randomUUID());
            publish(archive, document.bytes, false);
        }
    }

    private static void publish(Path target, byte[] bytes, boolean replace) throws IOException {
        var directory = Files.createDirectories(target.getParent());
        var temp = Files.createTempFile(directory, "player-", ".tmp");
        try {
            try (var file = FileChannel.open(temp, StandardOpenOption.WRITE)) {
                var buffer = ByteBuffer.wrap(bytes);
                while (buffer.hasRemaining()) {
                    file.write(buffer);
                }
                file.force(true);
            }
            if (!Arrays.equals(bytes, Files.readAllBytes(temp))) {
                throw new IOException("Incomplete write: " + temp);
            }
            if (!replace) {
                Files.move(temp, target);
                return;
            }
            try {
                Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException unsupported) {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }
}
