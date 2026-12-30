package com.leaklens.controller;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import com.leaklens.model.ComparedFinding;
import com.leaklens.model.ScanChange;
import com.leaklens.model.ScanComparison;
import com.leaklens.model.ScanSummary;
import com.leaklens.service.HistoryService;
import com.leaklens.util.Formats;

import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.collections.transformation.SortedList;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableView;
import javafx.scene.control.Tooltip;

/** Shows what changed between two scans of one project. */
class ComparisonController implements Screen {

    private static final Choice<ScanChange> ALL_CHANGES = new Choice<>("All changes", null);

    private final HistoryService history;
    private final Background background;
    private final Navigator navigator;
    private final ObservableList<ComparedFinding> findings = FXCollections.observableArrayList();
    private final FilteredList<ComparedFinding> filtered = new FilteredList<>(findings);
    private final Map<ScanChange, Label> counts = new EnumMap<>(ScanChange.class);

    private Long selectedScanId;
    private Long comparedScanId;
    /** True while the lists are being filled, which is not a choice by the user. */
    private boolean updating;

    @FXML
    private ComboBox<Choice<ScanSummary>> currentChoice;
    @FXML
    private ComboBox<Choice<ScanSummary>> baselineChoice;
    @FXML
    private ComboBox<Choice<ScanChange>> changeChoice;
    @FXML
    private Label message;
    @FXML
    private Label hint;
    @FXML
    private Label newCount;
    @FXML
    private Label recurringCount;
    @FXML
    private Label unchangedCount;
    @FXML
    private Label notDetectedCount;
    @FXML
    private Button viewButton;
    @FXML
    private TableView<ComparedFinding> table;

    ComparisonController(HistoryService history, Background background, Navigator navigator) {
        this.history = history;
        this.background = background;
        this.navigator = navigator;
    }

    @FXML
    private void initialize() {
        Views.hideWhenEmpty(message);
        Views.hideWhenEmpty(hint);
        counts.put(ScanChange.NEW, newCount);
        counts.put(ScanChange.RECURRING, recurringCount);
        counts.put(ScanChange.UNCHANGED, unchangedCount);
        counts.put(ScanChange.NOT_DETECTED, notDetectedCount);
        counts.forEach((change, label) -> Tooltip.install(
                label.getParent(), new Tooltip(change.explanation())));

        changeChoice.getItems().add(ALL_CHANGES);
        for (ScanChange change : ScanChange.values()) {
            changeChoice.getItems().add(new Choice<>(change.displayName(), change));
        }
        changeChoice.setValue(ALL_CHANGES);
        changeChoice.valueProperty().addListener(observable -> applyFilter());
        currentChoice.valueProperty().addListener(observable -> {
            if (!updating) {
                loadBaselines();
            }
        });
        baselineChoice.valueProperty().addListener(observable -> {
            if (!updating) {
                compare();
            }
        });
        viewButton.disableProperty().bind(currentChoice.valueProperty().isNull());

        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_ALL_COLUMNS);
        table.getColumns().add(TableColumns.fixWidth(TableColumns.create("Change", 156,
                ComparedFinding::change, ComparisonController::showChange)));
        TableColumns.addFindingColumns(table, row -> row.item().finding());
        table.getColumns().add(TableColumns.status(row -> row.item().finding()));
        SortedList<ComparedFinding> sorted = new SortedList<>(filtered);
        sorted.comparatorProperty().bind(table.comparatorProperty());
        table.setItems(sorted);
    }

    /** Only exposures that need a look are coloured. "Gone" is not green, as it may not be safe. */
    private static void showChange(TableCell<ComparedFinding, ScanChange> cell, ScanChange change) {
        Label symbol = new Label(change.symbol());
        symbol.setMinWidth(16);
        symbol.getStyleClass().addAll("change-symbol",
                change == ScanChange.NEW || change == ScanChange.RECURRING
                        ? "status-failed" : "muted");
        cell.setGraphic(symbol);
        cell.setText(change.displayName());
    }

    /** Chooses what the next refresh will show. */
    void selectScan(ScanSummary scan) {
        selectedScanId = scan.id();
        comparedScanId = null;
    }

    @Override
    public void refresh() {
        background.run(() -> history.findRecentScans(ScanChoices.LIMIT), this::showScans,
                this::showError);
    }

    @FXML
    private void openFindings() {
        navigator.openFindings(ScanChoices.selected(currentChoice));
    }

    private void showScans(List<ScanSummary> scans) {
        message.setText("");
        updating = true;
        ScanChoices.fill(currentChoice, scans, selectedScanId);
        updating = false;
        loadBaselines();
    }

    /** Offers the older scans of the same project, with the one just before selected. */
    private void loadBaselines() {
        ScanSummary current = ScanChoices.selected(currentChoice);
        if (current == null) {
            showNothing("Scan a project twice to see what changed.");
            return;
        }
        // A refresh keeps the chosen baseline. Another scan starts with the one just before it.
        ScanSummary baseline = ScanChoices.selected(baselineChoice);
        Long baselineId = baseline != null && Objects.equals(comparedScanId, current.id())
                ? baseline.id() : null;
        selectedScanId = current.id();
        comparedScanId = current.id();
        background.run(() -> history.findScans(current.projectId()), scans -> {
            if (current != ScanChoices.selected(currentChoice)) {
                return; // The user has chosen another scan in the meantime.
            }
            List<ScanSummary> older = scans.stream()
                    .dropWhile(scan -> scan.id() != current.id()).skip(1).toList();
            updating = true;
            ScanChoices.fill(baselineChoice, older, baselineId);
            updating = false;
            compare();
        }, this::showError);
    }

    private void compare() {
        ScanSummary current = ScanChoices.selected(currentChoice);
        ScanSummary baseline = ScanChoices.selected(baselineChoice);
        if (baseline == null) {
            showNothing("This is the oldest saved scan of " + current.projectName()
                    + ", so there is nothing to compare it with.");
            return;
        }
        background.run(() -> history.compare(baseline, current), this::show, this::showError);
    }

    private void show(ScanComparison comparison) {
        if (!comparison.current().equals(ScanChoices.selected(currentChoice))
                || !comparison.baseline().equals(ScanChoices.selected(baselineChoice))) {
            return; // A newer choice is still loading.
        }
        message.setText("");
        counts.forEach((change, label) ->
                label.setText(Formats.number(comparison.count(change))));
        hint.setText(comparison.count(ScanChange.NOT_DETECTED) == 0 ? ""
                : "No longer detected does not mean safe. The file may have been skipped, and a "
                        + "credential that was exposed still has to be replaced.");
        findings.setAll(comparison.findings());
        applyFilter();
    }

    private void showNothing(String explanation) {
        updating = true;
        baselineChoice.getItems().clear();
        baselineChoice.setValue(null);
        updating = false;
        counts.values().forEach(label -> label.setText("0"));
        hint.setText("");
        findings.clear();
        table.setPlaceholder(new Label(explanation));
    }

    private void applyFilter() {
        ScanChange change = changeChoice.getValue().value();
        filtered.setPredicate(row -> change == null || row.change() == change);
        table.setPlaceholder(new Label(findings.isEmpty()
                ? "Neither scan has findings" : "No findings with this change"));
    }

    private void showError(Throwable failure) {
        message.setText(ErrorText.describe(failure));
    }
}
