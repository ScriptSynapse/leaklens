package com.leaklens.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.leaklens.LeakLensApp;

import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.control.Label;

/** Loads the real FXML and controller, without opening a window. */
class MainViewTest {

    private static final int TIMEOUT_SECONDS = 20;

    @BeforeAll
    static void startJavaFx() throws Exception {
        CompletableFuture<Void> started = new CompletableFuture<>();
        Platform.startup(() -> started.complete(null));
        started.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
    }

    @AfterAll
    static void stopJavaFx() {
        Platform.exit();
    }

    @Test
    void showsAllComponentsReady() throws Exception {
        CompletableFuture<String> summary = new CompletableFuture<>();

        Platform.runLater(() -> {
            try {
                Scene scene = LeakLensApp.createMainScene();
                Label label = (Label) scene.lookup("#summaryLabel");
                // The checks finish later on another thread, so wait for the text to change.
                label.textProperty().addListener((observable, before, after) -> summary.complete(after));
            } catch (Exception e) {
                summary.completeExceptionally(e);
            }
        });

        assertEquals("All components ready", summary.get(TIMEOUT_SECONDS, TimeUnit.SECONDS));
    }
}
