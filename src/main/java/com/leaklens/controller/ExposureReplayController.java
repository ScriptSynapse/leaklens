package com.leaklens.controller;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import com.leaklens.model.CaseFile;
import com.leaklens.model.ExposureEvent;
import com.leaklens.model.ExposureTimeline;
import com.leaklens.util.Formats;

import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.util.Duration;

/** Goes through the history of a credential one event at a time. */
class ExposureReplayController extends ForensicsScreen {

    private static final Duration PAUSE = Duration.seconds(1.4);

    private final Timeline player = new Timeline(new KeyFrame(PAUSE, event -> advance()));
    private final EventStrip strip = new EventStrip(this::select);
    private Long shownCase;
    private List<ExposureEvent> events = List.of();

    @FXML
    private Button firstButton;
    @FXML
    private Button previousButton;
    @FXML
    private Button playButton;
    @FXML
    private Button nextButton;
    @FXML
    private Button lastButton;
    @FXML
    private Label stepLabel;
    @FXML
    private VBox stripBox;
    @FXML
    private TableView<ExposureEvent> table;
    @FXML
    private VBox eventPanel;
    @FXML
    private Label eventLabel;
    @FXML
    private Label reachedLabel;
    @FXML
    private GridPane facts;
    @FXML
    private Label nowLabel;

    ExposureReplayController(ForensicsContext context, Navigator navigator) {
        super(context, navigator, true);
    }

    @Override
    void setUp() {
        player.setCycleCount(Timeline.INDEFINITE);
        stripBox.getChildren().addFirst(strip);
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_ALL_COLUMNS);
        TableColumn<ExposureEvent, ExposureEvent> event = TableColumns.create("Event", 210,
                item -> item, (cell, item) -> {
                    Region dot = new Region();
                    dot.getStyleClass().addAll("dot", EventStrip.colourOf(item.kind()));
                    cell.setGraphic(dot);
                    cell.setText(item.kind().displayName());
                    cell.setTooltip(new Tooltip(item.kind().displayName()));
                });
        TableColumn<ExposureEvent, String> file =
                TableColumns.text("File", 200, ExposureEvent::relativePath);
        file.setMinWidth(90);
        table.getColumns().add(event);
        table.getColumns().add(file);
        table.getColumns().add(TableColumns.fixWidth(TableColumns.text("Commit date", 140,
                ExposureReplayController::describeDate)));
        // Sorting would break the order that the replay depends on.
        table.getColumns().forEach(column -> column.setSortable(false));
        table.setPlaceholder(new Label("This credential was never committed"));
        table.getSelectionModel().selectedIndexProperty().addListener(
                (observable, before, position) -> showEvent(position.intValue()));
        table.visibleProperty().addListener(observable -> stop());
    }

    @Override
    void show(CaseFile file) {
        List<ExposureEvent> loaded =
                file.timeline().map(ExposureTimeline::events).orElse(List.of());
        nowLabel.setText(describeNow(file));
        if (shownCase != null && shownCase == file.exposureCase().id() && loaded.equals(events)) {
            return; // Keeps the place in the replay when the screen is opened again.
        }
        stop();
        shownCase = file.exposureCase().id();
        events = loaded;
        strip.show(events);
        table.getItems().setAll(events);
        select(0);
        showEvent(table.getSelectionModel().getSelectedIndex());
    }

    @FXML
    private void goToFirst() {
        stop();
        select(0);
    }

    @FXML
    private void goBack() {
        stop();
        select(position() - 1);
    }

    @FXML
    private void goOn() {
        stop();
        select(position() + 1);
    }

    @FXML
    private void goToLast() {
        stop();
        select(events.size() - 1);
    }

    /** Plays from the current event, or from the start if that is the last one. */
    @FXML
    private void playOrPause() {
        if (isPlaying()) {
            stop();
            return;
        }
        if (position() == events.size() - 1) {
            select(0);
        }
        player.playFromStart();
        playButton.setText("Pause");
    }

    /** Shows the next event. It also stops the replay when the user leaves the screen. */
    void advance() {
        if (!Views.isShown(table)) {
            stop();
            return;
        }
        select(position() + 1);
        if (position() >= events.size() - 1) {
            stop();
        }
    }

    boolean isPlaying() {
        return player.getStatus() == Timeline.Status.RUNNING;
    }

    private void stop() {
        player.stop();
        playButton.setText("Play");
    }

    private int position() {
        return table.getSelectionModel().getSelectedIndex();
    }

    private void select(int position) {
        if (position >= 0 && position < events.size()) {
            table.getSelectionModel().clearAndSelect(position);
            table.scrollTo(Math.max(0, position - 2));
        }
    }

    private void showEvent(int position) {
        boolean chosen = position >= 0 && position < events.size();
        eventPanel.setVisible(chosen);
        firstButton.setDisable(position <= 0);
        previousButton.setDisable(position <= 0);
        nextButton.setDisable(!chosen || position == events.size() - 1);
        lastButton.setDisable(nextButton.isDisabled());
        playButton.setDisable(events.size() < 2);
        stepLabel.setText(chosen ? "Event " + (position + 1) + " of " + events.size() : "");
        strip.select(position);
        if (!chosen) {
            return;
        }
        ExposureEvent event = events.get(position);
        List<ExposureEvent> soFar = events.subList(0, position + 1);
        eventLabel.setText(event.kind().displayName());
        reachedLabel.setText("Up to this event it was seen in "
                + Formats.count(soFar.stream().map(ExposureEvent::relativePath).distinct().count(),
                        "file") + ". " + Formats.count(soFar.stream()
                        .map(item -> item.commit().hash()).distinct().count(), "commit")
                + " changed where it is.");
        Views.fillFacts(facts, describe(event));
    }

    private static Map<String, String> describe(ExposureEvent event) {
        Map<String, String> facts = new LinkedHashMap<>();
        facts.put("File", event.relativePath()
                + (event.lineNumber() == 0 ? "" : ", line " + event.lineNumber()));
        if (!event.previousPath().isEmpty()) {
            facts.put("From", event.previousPath());
        }
        if (event.occurrences() > 1) {
            facts.put("Places", Formats.number(event.occurrences()) + " in this file");
        }
        if (event.byValue()) {
            facts.put("Found by", "Its value. The name beside it looks harmless.");
        }
        facts.put("Date", describeDate(event));
        String author = event.commit().authorName();
        facts.put("Author", author.isEmpty() ? "Not given" : author);
        facts.put("Commit", event.commit().hash());
        if (!event.blob().isEmpty()) {
            facts.put("File version", event.blob());
        }
        return facts;
    }

    private static String describeDate(ExposureEvent event) {
        return event.commit().committedAt().map(Formats::dateTime).orElse("No date");
    }

    private static String describeNow(CaseFile file) {
        if (!file.stillFound()) {
            return "The newest investigation did not find this credential. These events come from "
                    + "the investigation of " + Formats.dateTime(file.evidence().orElseThrow()
                            .investigation().finishedAt()) + ".";
        }
        ExposureTimeline timeline = file.timeline().orElseThrow();
        return timeline.inCurrentFiles() ? "Now: in the current files, " + timeline.current()
                .stream().limit(3).map(place -> place.relativePath() + ":" + place.lineNumber())
                .collect(Collectors.joining(", ")) + (timeline.current().size() > 3
                        ? " and " + (timeline.current().size() - 3) + " more" : "") + "."
                : "Now: not found in the current files, but old commits still contain it.";
    }
}
