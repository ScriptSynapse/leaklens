package com.leaklens.controller;

import java.util.Optional;

import javafx.animation.PauseTransition;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Window;
import javafx.util.Duration;

/**
 * Short messages in the corner of the window. They tell the user what the screen they are looking
 * at does not show, such as a scan that finished while they were reading findings.
 */
public final class Notifications extends VBox {

    /** What a message is about. An error stays until the user closes it. */
    enum Kind {
        SUCCESS("resolved"), INFORMATION("severity-informational"), ERROR("severity-critical");

        private final String styleClass;

        Kind(String styleClass) {
            this.styleClass = styleClass;
        }
    }

    private static final int MAXIMUM_SHOWN = 3;

    private Duration visibleTime = Duration.seconds(7);

    public Notifications() {
        getStyleClass().add("notifications");
        setPickOnBounds(false); // Lets clicks between the messages reach the screen below.
        setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
    }

    void setVisibleTime(Duration visibleTime) {
        this.visibleTime = visibleTime;
    }

    void show(Kind kind, String text) {
        add(new Message(kind, text, Optional.empty()));
    }

    /** Shows a message with a button that helps the user continue. */
    void show(Kind kind, String text, String action, Runnable onAction) {
        Button button = new Button(action);
        button.setMinWidth(Region.USE_PREF_SIZE);
        Message message = new Message(kind, text, Optional.of(button));
        button.setOnAction(event -> {
            getChildren().remove(message);
            onAction.run();
        });
        add(message);
    }

    private void add(Message message) {
        // An error that keeps happening must not fill the window.
        if (getChildren().stream().anyMatch(shown -> ((Message) shown).text.equals(message.text))) {
            return;
        }
        getChildren().add(message);
        if (getChildren().size() > MAXIMUM_SHOWN) {
            getChildren().removeFirst();
        }
    }

    /** One message. */
    private final class Message extends HBox {

        private final String text;

        Message(Kind kind, String text, Optional<Button> action) {
            this.text = text;
            getStyleClass().add("notification");
            Region dot = new Region();
            dot.getStyleClass().addAll("dot", kind.styleClass);
            Label label = new Label(text);
            label.setWrapText(true);
            label.setMinHeight(Region.USE_PREF_SIZE);
            label.setMaxWidth(Double.MAX_VALUE);
            HBox.setHgrow(label, Priority.ALWAYS);
            Button close = new Button("\u2715");
            close.getStyleClass().add("notification-close");
            close.setMinWidth(Region.USE_PREF_SIZE);
            close.setAccessibleText("Dismiss");
            close.setOnAction(event -> Notifications.this.getChildren().remove(this));
            getChildren().addAll(dot, label);
            action.ifPresent(getChildren()::add);
            getChildren().add(close);
            if (kind != Kind.ERROR) {
                PauseTransition timer = new PauseTransition(visibleTime);
                timer.setOnFinished(event -> {
                    if (isInUse()) {
                        timer.playFromStart();
                    } else {
                        Notifications.this.getChildren().remove(this);
                    }
                });
                timer.play();
            }
        }

        /** Keeps a message while the user is reaching for it, or is working in another program. */
        private boolean isInUse() {
            Window window = getScene() == null ? null : getScene().getWindow();
            return isHover() || isFocusWithin() || window != null && !window.isFocused();
        }
    }
}
