package com.leaklens;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.ClosedWatchServiceException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.StandardWatchEventKinds;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;
import java.util.Optional;

/**
 * Lets only one copy of LEAKLENS use a data folder, so two copies cannot overwrite each other's
 * settings.
 *
 * <p>The first copy locks a file. The operating system releases the lock when that copy ends,
 * even after a crash. A second copy asks the first to show its window by creating a small file,
 * which needs no network port.
 */
final class SingleInstance implements AutoCloseable {

    private static final String LOCK_FILE = "leaklens.lock";
    private static final String REQUEST_FILE = "show-window.request";
    private static final int ANSWER_TIMEOUT_MS = 3000;

    private final Path request;
    private final FileChannel lockedFile;
    private final WatchService watcher;

    private SingleInstance(Path request, FileChannel lockedFile, WatchService watcher) {
        this.request = request;
        this.lockedFile = lockedFile;
        this.watcher = watcher;
    }

    /** Claims the folder. Returns nothing if another copy already uses it. */
    static Optional<SingleInstance> claim(Path folder) throws IOException {
        Files.createDirectories(folder);
        FileChannel file = FileChannel.open(folder.resolve(LOCK_FILE),
                StandardOpenOption.CREATE, StandardOpenOption.WRITE);
        try {
            if (!lock(file)) {
                file.close();
                return Optional.empty();
            }
            WatchService watcher = folder.getFileSystem().newWatchService();
            folder.register(watcher, StandardWatchEventKinds.ENTRY_CREATE);
            return Optional.of(new SingleInstance(folder.resolve(REQUEST_FILE), file, watcher));
        } catch (IOException e) {
            file.close();
            throw e;
        }
    }

    /** Runs the action, on another thread, whenever a second copy is started. */
    void onSecondStart(Runnable action) {
        Thread thread = new Thread(() -> answerRequests(action), "leaklens-second-start");
        thread.setDaemon(true);
        thread.start();
    }

    /** Asks the running copy to show its window. Returns false if it does not answer. */
    static boolean askToShowWindow(Path folder) {
        Path request = folder.resolve(REQUEST_FILE);
        try {
            try {
                Files.createFile(request);
            } catch (FileAlreadyExistsException e) {
                // Another copy is asking the same thing.
            }
            long deadline = System.nanoTime() + ANSWER_TIMEOUT_MS * 1_000_000L;
            while (System.nanoTime() < deadline) {
                if (!Files.exists(request)) {
                    return true; // The running copy deletes the file as its answer.
                }
                Thread.sleep(50);
            }
            Files.deleteIfExists(request);
        } catch (IOException e) {
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return false;
    }

    @Override
    public void close() throws IOException {
        watcher.close();
        lockedFile.close(); // Also releases the lock.
    }

    private void answerRequests(Runnable action) {
        try {
            while (true) {
                // Checked before waiting too, in case the request came first.
                if (Files.deleteIfExists(request)) {
                    action.run();
                }
                WatchKey key = watcher.take();
                key.pollEvents();
                key.reset();
            }
        } catch (IOException | ClosedWatchServiceException e) {
            // LEAKLENS is closing, or a second copy will explain that this one is running.
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static boolean lock(FileChannel file) throws IOException {
        try {
            FileLock lock = file.tryLock();
            return lock != null;
        } catch (OverlappingFileLockException e) {
            return false; // Locked by this same program, which happens in tests.
        }
    }
}
