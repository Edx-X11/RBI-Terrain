// RBI Terrain, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain.app;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import xyz.etworks.rbiterrain.Exports;
import xyz.etworks.rbiterrain.TerrainModel;

/**
 * Keeps a copy of unsaved land, in case the app or the computer stops without warning. Each window holds a lock while
 * it's open, so a copy with nobody holding its lock was left behind by one that stopped.
 */
final class Recovery {
    private final Path dir, mine, lockFile;
    private FileChannel channel;
    private FileLock lock;
    private Thread writing;

    Recovery(Path dir) {
        this.dir = dir;
        String id = Long.toString(System.currentTimeMillis(), 36) + "-" + Long.toString(System.nanoTime() & 0xffffff, 36);
        mine = dir.resolve(id + ".rbiterrain");
        lockFile = dir.resolve(id + ".lock");
        try {
            Files.createDirectories(dir);
            // Locks left by windows that stopped with nothing to bring back.
            try (DirectoryStream<Path> all = Files.newDirectoryStream(dir, "*.lock")) {
                for (Path p : all) { Path land = p.resolveSibling(p.getFileName().toString().replaceFirst("\\.lock$", ".rbiterrain")); if (!Files.exists(land) && !held(land)) Files.deleteIfExists(p); }
            }
            channel = FileChannel.open(lockFile, StandardOpenOption.CREATE, StandardOpenOption.WRITE);
            lock = channel.tryLock();
        } catch (IOException | OverlappingFileLockException e) {
            lock = null;   // no copies then, rather than no app
        }
    }

    /** Takes a copy now and writes it in the background. */
    synchronized void keep(TerrainModel m) {
        if (lock == null || writing != null && writing.isAlive()) return;
        TerrainModel copy = m.copy();
        writing = new Thread(() -> {
            Path tmp = dir.resolve(mine.getFileName() + ".part");
            try {
                Exports.writePackage(copy, tmp);
                Files.move(tmp, mine, StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException e) {
                System.err.println("couldn't keep a recovery copy: " + e);
            }
        }, "recovery");
        writing.setDaemon(true);
        writing.start();
    }

    /** The newest copy left by a window that stopped, or null. */
    Path left() {
        Path best = null;
        try (DirectoryStream<Path> all = Files.newDirectoryStream(dir, "*.rbiterrain")) {
            for (Path p : all) if (!p.equals(mine) && !held(p) && (best == null || Files.getLastModifiedTime(p).compareTo(Files.getLastModifiedTime(best)) > 0)) best = p;
        } catch (IOException e) {
            return null;
        }
        return best;
    }

    private static Path lockOf(Path p) { return p.resolveSibling(p.getFileName().toString().replaceFirst("\\.rbiterrain$", ".lock")); }

    private static boolean held(Path p) {
        if (!Files.exists(lockOf(p))) return false;
        try (FileChannel c = FileChannel.open(lockOf(p), StandardOpenOption.WRITE); FileLock l = c.tryLock()) {
            return l == null;
        } catch (IOException | OverlappingFileLockException e) {
            return true;
        }
    }

    void forget(Path p) throws IOException {
        Files.deleteIfExists(p);
        Files.deleteIfExists(lockOf(p));
    }

    /** The land is saved: the copy isn't needed. */
    void clear() {
        Thread t = writing;
        try {
            if (t != null) t.join(5000);
            Files.deleteIfExists(mine);
        } catch (InterruptedException | IOException e) {
            System.err.println("couldn't clear the recovery copy: " + e);
        }
    }

    /** Closing properly leaves nothing behind. */
    void done() {
        clear();
        try {
            if (lock != null) lock.release();
            if (channel != null) channel.close();
            Files.deleteIfExists(lockFile);
        } catch (IOException e) {
            System.err.println("couldn't clear the recovery lock: " + e);
        }
    }
}
