package com.leaklens.controller;

import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;

import com.leaklens.model.AuditEntry;
import com.leaklens.model.FindingStatus;
import com.leaklens.model.ResolutionStats;
import com.leaklens.model.ScannedFinding;
import com.leaklens.model.TrackedFinding;
import com.leaklens.service.HistoryService;
import com.leaklens.util.Formats;

import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.collections.transformation.SortedList;
import javafx.fxml.FXML;
import javafx.scene.Parent;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.SplitPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.HBox;

/**
 * Follows every exposure until it is dealt with. Unlike the findings screen, which shows single
 * scans, each exposure appears here once with what all scans together say about it.
 */
class RemediationController implements Screen {

    private static final Choice<Predicate<TrackedFinding>> TO_FIX = new Choice<>("To fix",
            item -> item.finding().getStatus().needsAction() || item.foundAfterResolving());

    private static final int DECISIONS = 200;

    /** Everything on this screen, loaded together so that both views match. */
    private record Content(List<TrackedFinding> findings, List<AuditEntry> decisions) {
    }

    private final HistoryService history;
    private final Background background;
    private final FindingDetailsController details;
    /** A decision that was saved, until the list has been loaded again. */
    private ScannedFinding lastSaved;
    private final ObservableList<TrackedFinding> findings = FXCollections.observableArrayList();
    private final FilteredList<TrackedFinding> filtered = new FilteredList<>(findings);

    @FXML
    private Label toFixCount;
    @FXML
    private Label foundAgainCount;
    @FXML
    private Label goneCount;
    @FXML
    private Label resolvedCount;
    @FXML
    private Label resolvedPercentage;
    @FXML
    private ComboBox<Choice<Predicate<TrackedFinding>>> viewChoice;
    @FXML
    private TextField searchField;
    @FXML
    private Label message;
    @FXML
    private SplitPane splitPane;
    @FXML
    private TableView<TrackedFinding> table;
    @FXML
    private HBox filterBar;
    @FXML
    private ToggleGroup views;
    @FXML
    private ToggleButton activityButton;
    @FXML
    private TableView<AuditEntry> activityTable;

    RemediationController(HistoryService history, Background background,
            Notifications notifications) {
        this.history = history;
        this.background = background;
        this.details = new FindingDetailsController(history, background, notifications,
                saved -> {
            lastSaved = saved;
            refresh();
        });
    }

    @FXML
    private void initialize() {
        Views.hideWhenEmpty(message);
        viewChoice.getItems().addAll(List.of(TO_FIX,
                new Choice<>("Found after resolving", TrackedFinding::foundAfterResolving),
                new Choice<>("Gone, but not closed", TrackedFinding::goneButOpen)));
        for (FindingStatus status : FindingStatus.values()) {
            viewChoice.getItems().add(new Choice<>("Status: " + status.displayName(),
                    item -> item.finding().getStatus() == status));
        }
        viewChoice.getItems().add(new Choice<>("Everything", item -> true));
        viewChoice.setValue(TO_FIX);
        viewChoice.valueProperty().addListener(observable -> applyFilter());
        searchField.textProperty().addListener(observable -> applyFilter());
        setUpTable();
        setUpActivity();

        Parent detailsView = Views.load("finding-details", details);
        SplitPane.setResizableWithParent(detailsView, false);
        splitPane.getItems().add(detailsView);
        splitPane.setDividerPositions(0.6);
        details.show(null);
    }

    boolean hasUnsavedChanges() {
        return details.hasUnsavedChanges();
    }

    @Override
    public void refresh() {
        background.run(() -> new Content(history.findTrackedFindings(),
                history.findDecisions(DECISIONS)), this::show,
                failure -> message.setText(ErrorText.describe(failure)));
    }

    private void setUpTable() {
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_ALL_COLUMNS);
        TableColumn<TrackedFinding, Integer> score =
                TableColumns.addFindingColumns(table, TrackedFinding::finding);
        table.getColumns().add(TableColumns.status(TrackedFinding::finding));
        TableColumn<TrackedFinding, String> newest = TableColumns.fixWidth(TableColumns.text(
                "Newest scan", 100, item -> item.stillDetected() ? "Detected" : "Gone"));
        // In a narrow window the details panel still says this.
        newest.visibleProperty().bind(table.widthProperty().greaterThan(570));
        table.getColumns().add(newest);
        SortedList<TrackedFinding> sorted = new SortedList<>(filtered);
        sorted.comparatorProperty().bind(table.comparatorProperty());
        table.setItems(sorted);
        table.getSortOrder().add(score);
        table.getSelectionModel().selectedItemProperty().addListener((observable, before, after) ->
                details.show(after == null ? null : after.latest(),
                        after == null ? "" : describeTimeline(after)));
    }

    private void setUpActivity() {
        Views.keepOneSelected(views);
        activityTable.visibleProperty().bind(activityButton.selectedProperty());
        splitPane.visibleProperty().bind(activityButton.selectedProperty().not());
        filterBar.visibleProperty().bind(splitPane.visibleProperty());
        activityTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_ALL_COLUMNS);
        activityTable.getColumns().add(TableColumns.time("When", AuditEntry::createdAt));
        TableColumn<AuditEntry, String> project =
                TableColumns.text("Project", 180, AuditEntry::project);
        project.setMaxWidth(260);
        activityTable.getColumns().add(project);
        activityTable.getColumns().add(TableColumns.text("Decision", 500, AuditEntry::detail));
    }

    private void show(Content content) {
        message.setText("");
        activityTable.getItems().setAll(content.decisions());
        List<TrackedFinding> loaded = content.findings();
        ResolutionStats stats = ResolutionStats.of(
                loaded.stream().map(TrackedFinding::finding).toList());
        toFixCount.setText(count(loaded, TO_FIX.value()));
        foundAgainCount.setText(count(loaded, TrackedFinding::foundAfterResolving));
        goneCount.setText(count(loaded, TrackedFinding::goneButOpen));
        resolvedCount.setText(Formats.number(stats.count(FindingStatus.RESOLVED)));
        resolvedPercentage.setText(stats.resolvedPercentage().isPresent()
                ? stats.resolvedPercentage().getAsInt() + "%" : "-");

        TrackedFinding previous = table.getSelectionModel().getSelectedItem();
        findings.setAll(loaded);
        applyFilter();
        // The loaded objects are new, so the earlier selection is found by its content.
        table.getSelectionModel().clearSelection();
        if (previous != null) {
            table.getItems().stream()
                    .filter(item -> item.latest().sharesDecisionWith(previous.latest()))
                    .findFirst()
                    .ifPresent(item -> table.getSelectionModel().select(item));
        }
        ScannedFinding saved = lastSaved;
        lastSaved = null;
        if (saved != null && table.getItems().stream()
                .noneMatch(item -> item.latest().sharesDecisionWith(saved))) {
            details.notifyHidden(saved);
        }
    }

    private void applyFilter() {
        String search = searchField.getText().strip().toLowerCase(Locale.ROOT);
        filtered.setPredicate(item -> viewChoice.getValue().value().test(item)
                && TableColumns.matches(item.latest(), search));
        table.setPlaceholder(new Label(findings.isEmpty()
                ? "No findings to track yet" : "Nothing matches this view"));
    }

    private static String count(List<TrackedFinding> items, Predicate<TrackedFinding> condition) {
        return Formats.number(items.stream().filter(condition).count());
    }

    /** Explains what the scans say, and what that means for the next step. */
    private static String describeTimeline(TrackedFinding item) {
        String times = "Found by " + Formats.count(item.sightings().scans(), "scan")
                + ", first on " + Formats.dateTime(item.sightings().firstSeen()) + ".";
        if (item.foundAfterResolving()) {
            return times + " A scan found it again after you marked it as resolved. Remove it from "
                    + "the file, and check that the old value no longer works.";
        }
        if (item.goneButOpen()) {
            return times + " The newest scan did not find it. If the old value no longer works "
                    + "either, set the status to Resolved.";
        }
        if (!item.stillDetected()) {
            return times + " The newest scan did not find it.";
        }
        return item.finding().getStatus() == FindingStatus.RESOLVED
                ? times + " Scan the project again to confirm that it is gone." : times;
    }
}
