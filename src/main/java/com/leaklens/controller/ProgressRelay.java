package com.leaklens.controller;

import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import javafx.application.Platform;

/**
 * Brings progress from a working thread to the screen.
 *
 * <p>Thousands of files a second would flood the JavaFX thread. A new update is only sent once
 * the one before it is on the screen, and it then shows the newest numbers.
 */
final class ProgressRelay<T> {

    private final Consumer<T> receiver;
    /** The newest progress that is not on the screen yet. */
    private final AtomicReference<T> waiting = new AtomicReference<>();

    /** @param receiver called on the JavaFX thread */
    ProgressRelay(Consumer<T> receiver) {
        this.receiver = receiver;
    }

    void send(T progress) {
        if (waiting.getAndSet(progress) == null) {
            Platform.runLater(() -> receiver.accept(waiting.getAndSet(null)));
        }
    }
}
