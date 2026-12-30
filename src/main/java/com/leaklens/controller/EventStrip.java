package com.leaklens.controller;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import com.leaklens.model.ExposureEvent;
import com.leaklens.model.ExposureEventKind;
import com.leaklens.util.Formats;

import javafx.scene.Node;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;

/** Shows the events of a timeline as a row of marks that can be clicked. */
final class EventStrip extends Pane {

    /** More marks than this could not be told apart. The table still has every event. */
    static final int MAXIMUM = 200;

    private static final double HEIGHT = 34;
    private static final double LARGEST_MARK = 11;

    private final Region line = new Region();
    private final List<StackPane> marks = new ArrayList<>();
    private final Consumer<Integer> onChoose;

    /** @param onChoose receives the position of an event the user clicks */
    EventStrip(Consumer<Integer> onChoose) {
        this.onChoose = onChoose;
        line.getStyleClass().add("event-line");
        getStyleClass().add("event-strip");
        setMinHeight(HEIGHT);
        setPrefHeight(HEIGHT);
    }

    void show(List<ExposureEvent> events) {
        marks.clear();
        getChildren().setAll(line);
        setVisible(!events.isEmpty() && events.size() <= MAXIMUM);
        if (!isVisible()) {
            return;
        }
        for (ExposureEvent event : events) {
            Region dot = new Region();
            dot.getStyleClass().addAll("event-mark", colourOf(event.kind()));
            StackPane mark = new StackPane(dot); // Easier to click than the dot itself.
            int position = marks.size();
            mark.setOnMouseClicked(click -> onChoose.accept(position));
            Tooltip.install(mark, new Tooltip((position + 1) + ". " + event.kind().displayName()
                    + "\n" + event.relativePath() + "\n" + event.commit().committedAt()
                            .map(Formats::dateTime).orElse("No date")));
            marks.add(mark);
        }
        getChildren().addAll(marks);
    }

    void select(int position) {
        for (int i = 0; i < marks.size(); i++) {
            Node dot = marks.get(i).getChildren().getFirst();
            dot.getStyleClass().remove("event-selected");
            if (i == position) {
                dot.getStyleClass().add("event-selected");
            }
        }
    }

    /** Red where the credential spread, green where it was removed, and grey for the rest. */
    static String colourOf(ExposureEventKind kind) {
        return switch (kind) {
            case INTRODUCED, ALREADY_PRESENT, COPIED, REINTRODUCED, MERGED -> "severity-critical";
            case REMOVED, MERGED_REMOVAL -> "resolved";
            case MOVED, CHANGED, UNCHECKED -> "severity-informational";
        };
    }

    @Override
    protected void layoutChildren() {
        double step = getWidth() / Math.max(1, marks.size());
        double size = Math.min(LARGEST_MARK, Math.max(3, step - 2));
        line.resizeRelocate(step / 2, HEIGHT / 2 - 1, Math.max(0, getWidth() - step), 2);
        for (int i = 0; i < marks.size(); i++) {
            Region dot = (Region) marks.get(i).getChildren().getFirst();
            dot.setMinSize(size, size);
            dot.setPrefSize(size, size);
            dot.setMaxSize(size, size);
            marks.get(i).resizeRelocate(i * step, 0, step, HEIGHT);
        }
    }
}
