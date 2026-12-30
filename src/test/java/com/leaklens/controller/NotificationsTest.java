package com.leaklens.controller;

import static com.leaklens.controller.FxTestSupport.onFx;
import static com.leaklens.controller.FxTestSupport.waitUntil;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.leaklens.controller.Notifications.Kind;

import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.Pane;
import javafx.util.Duration;

class NotificationsTest {

    private Notifications notifications;

    @BeforeAll
    static void startJavaFx() throws Exception {
        FxTestSupport.start();
    }

    @BeforeEach
    void create() throws Exception {
        notifications = onFx(Notifications::new);
    }

    @Test
    void removesAMessageAfterAWhileButKeepsAnError() throws Exception {
        onFx(() -> {
            notifications.setVisibleTime(Duration.millis(50));
            notifications.show(Kind.ERROR, "failed");
            notifications.show(Kind.SUCCESS, "finished");
            return null;
        });

        waitUntil("the message is gone", () -> texts().equals(List.of("failed")));
        onFx(() -> {
            buttons().getLast().fire();
            return null;
        });
        assertEquals(List.of(), onFx(this::texts));
    }

    @Test
    void doesNotRepeatAMessageOrFillTheWindow() throws Exception {
        onFx(() -> {
            for (String text : List.of("a", "a", "b", "c", "a", "d")) {
                notifications.show(Kind.ERROR, text);
            }
            return null;
        });

        assertEquals(List.of("b", "c", "d"), onFx(this::texts));
    }

    @Test
    void runsItsActionOnceAndCloses() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        onFx(() -> {
            notifications.show(Kind.SUCCESS, "saved", "Open", calls::incrementAndGet);
            Button action = buttons().getFirst();
            assertEquals("Open", action.getText());
            action.fire();
            return null;
        });

        assertEquals(1, calls.get());
        assertTrue(onFx(this::texts).isEmpty());
    }

    private List<String> texts() {
        return notifications.getChildren().stream()
                .flatMap(message -> ((Pane) message).getChildren().stream())
                .filter(Label.class::isInstance).map(node -> ((Label) node).getText()).toList();
    }

    private List<Button> buttons() {
        return ((Pane) notifications.getChildren().getLast()).getChildren().stream()
                .filter(Button.class::isInstance).map(Button.class::cast).toList();
    }
}
