package com.leaklens.controller;

import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import javafx.concurrent.Task;

/**
 * Runs database work away from the JavaFX thread, so the window never freezes.
 *
 * <p>There is a single worker thread, so results arrive in the order the work was requested and
 * an old result cannot replace a newer one.
 */
class Background {

    private final ExecutorService executor = Executors.newSingleThreadExecutor(work -> {
        Thread thread = new Thread(work, "leaklens-background");
        thread.setDaemon(true); // Never keeps the application running after its window closes.
        return thread;
    });

    private final Consumer<Throwable> onUnexpected;

    /** @param onUnexpected is also told about failures that are defects in LEAKLENS */
    Background(Consumer<Throwable> onUnexpected) {
        this.onUnexpected = onUnexpected;
    }

    /** Runs the work, then calls one of the two handlers on the JavaFX thread. */
    <T> void run(Callable<T> work, Consumer<T> onSuccess, Consumer<Throwable> onFailure) {
        Task<T> task = new Task<>() {
            @Override
            protected T call() throws Exception {
                return work.call();
            }
        };
        task.setOnSucceeded(event -> onSuccess.accept(task.getValue()));
        task.setOnFailed(event -> {
            Throwable failure = task.getException();
            onFailure.accept(failure);
            if (ErrorText.isUnexpected(failure)) {
                onUnexpected.accept(failure);
            }
        });
        executor.execute(task);
    }

    /** Waits until all work requested so far is done. Used by tests. */
    void waitUntilIdle() throws InterruptedException {
        try {
            executor.submit(() -> { }).get();
        } catch (ExecutionException e) {
            throw new IllegalStateException(e); // Doing nothing cannot fail.
        }
    }

    /** Gives work that already started, such as saving a note, a few seconds to finish. */
    void shutdown() {
        executor.shutdown();
        try {
            executor.awaitTermination(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
