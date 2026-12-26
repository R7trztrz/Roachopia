package com.r7trztrz.roachopia.desktop.persistence;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/**
 * Holds the operating system lock until all writes finish. The file stays in place
 * so concurrent processes always contend for the same file, even after a crash.
 *
 * @author Simon Tian
 */
final class SaveLock implements AutoCloseable {
    private final FileChannel channel;

    private SaveLock(FileChannel channel) {
        this.channel = channel;
    }

    static SaveLock acquire(Path path) throws IOException {
        Files.createDirectories(path.getParent());
        var channel = FileChannel.open(path, StandardOpenOption.CREATE, StandardOpenOption.WRITE);
        try {
            if (channel.tryLock() != null) {
                return new SaveLock(channel);
            }
        } catch (OverlappingFileLockException busy) {
            // Another application window in this JVM already owns the slot.
        } catch (IOException | RuntimeException failure) {
            channel.close();
            throw failure;
        }
        channel.close();
        throw new PlayerSession.BusyException();
    }

    @Override
    public void close() throws IOException {
        channel.close();
    }
}
