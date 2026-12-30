package com.leaklens.controller;

import static org.junit.jupiter.api.Assertions.fail;

import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import javafx.application.Platform;

/** Lets tests use JavaFX, which only allows its controls to be used on its own thread. */
final class FxTestSupport {

    /** The first window can take long to open while the computer is busy with something else. */
    private static final int TIMEOUT_SECONDS = 60;
    private static boolean started;

    private FxTestSupport() {
    }

    /** Starts JavaFX once. It cannot be restarted, so it stays running for all test classes. */
    static synchronized void start() throws Exception {
        if (!started) {
            CompletableFuture<Void> ready = new CompletableFuture<>();
            Platform.startup(() -> ready.complete(null));
            ready.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            Platform.setImplicitExit(false);
            started = true;
        }
    }

    /** Runs an action on the JavaFX thread and returns its result. */
    static <T> T onFx(Callable<T> action) throws Exception {
        CompletableFuture<T> result = new CompletableFuture<>();
        Platform.runLater(() -> {
            try {
                result.complete(action.call());
            } catch (Throwable e) {
                result.completeExceptionally(e);
            }
        });
        return result.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
    }

    /** Waits until background work has changed the screen in the expected way. */
    static void waitUntil(String expectation, Callable<Boolean> condition) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(TIMEOUT_SECONDS);
        while (!onFx(condition)) {
            if (System.nanoTime() > deadline) {
                fail("Timed out waiting until " + expectation);
            }
            Thread.sleep(20);
        }
    }
}
