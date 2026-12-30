package com.leaklens.controller;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.leaklens.model.ScanStatus;
import com.leaklens.model.ScanSummary;
import com.leaklens.model.Severity;
import com.leaklens.service.HistoryService;
import com.leaklens.util.Formats;

import javafx.beans.binding.Bindings;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;

/** Lists earlier scans, which can be opened or deleted. */
class HistoryController implements Screen {

    private static final int MAXIMUM_SCANS = 200;

    private final HistoryService history;
    private final Background background;
    private final Navigator navigator;
    /** The scan the user was asked about. The selection could change before they answer. */
    private ScanSummary scanToDelete;
    /** The change in the number of findings, by scan. */
    private Map<Long, Integer> changes = Map.of();

    @FXML
    private TableView<ScanSummary> table;
    @FXML
    private Button viewButton;
    @FXML
    private Button reportButton;
    @FXML
    private Button compareButton;
    @FXML
    private Button deleteButton;
    @FXML
    private HBox confirmPanel;
    @FXML
    private Label confirmLabel;
    @FXML
    private Label message;

    HistoryController(HistoryService history, Background background, Navigator navigator) {
        this.history = history;
        this.background = background;
        this.navigator = navigator;
    }

    @FXML
    private void initialize() {
        Views.hideWhenEmpty(message);
        Views.collapseWhenHidden(confirmPanel);
        setUpTable();
        var selected = table.getSelectionModel().selectedItemProperty();
        deleteButton.disableProperty().bind(selected.isNull());
        // A scan that did not complete has nothing to show, compare or report.
        var notCompleted = Bindings.createBooleanBinding(() -> selected.get() == null
                || selected.get().status() != ScanStatus.COMPLETED, selected);
        for (Button button : List.of(viewButton, compareButton, reportButton)) {
            button.disableProperty().bind(notCompleted);
        }
    }

    private void setUpTable() {
        TableColumns.setOnOpen(table, this::openSelectedScan);
        TableColumn<ScanSummary, Long> id = TableColumns.fixWidth(TableColumns.create("ID", 52,
                ScanSummary::id, (cell, value) -> cell.setText(String.valueOf(value))));
        id.getStyleClass().add("number-column");
        table.getColumns().add(id);
        table.getColumns().add(TableColumns.project());
        table.getColumns().add(TableColumns.fixWidth(TableColumns.create("Status", 104,
                ScanSummary::status, (cell, status) -> cell.setGraphic(createStatus(status)))));
        table.getColumns().add(TableColumns.time("Started", ScanSummary::startedAt));
        table.getColumns().add(TableColumns.time("Finished", ScanSummary::finishedAt));
        table.getColumns().add(TableColumns.fixWidth(
                TableColumns.number("Files", 66, ScanSummary::filesScanned)));
        table.getColumns().add(TableColumns.findings("Findings", 80, ScanSummary::totalFindings));
        TableColumn<ScanSummary, Integer> critical = TableColumns.findings("Critical", 76,
                scan -> scan.findingsBySeverity().get(Severity.CRITICAL));
        // The findings screen shows this too, so a narrow window can do without it.
        critical.visibleProperty().bind(table.widthProperty().greaterThan(880));
        table.getColumns().add(critical);
        TableColumn<ScanSummary, Integer> change = TableColumns.fixWidth(TableColumns.create(
                "Change", 78, scan -> changes.get(scan.id()), HistoryController::showChange));
        change.getStyleClass().add("number-column");
        table.getColumns().add(change);
    }

    /** Finds how many findings each scan has more, or fewer, than the project's scan before it. */
    static Map<Long, Integer> findChanges(List<ScanSummary> newestFirst) {
        Map<Long, Integer> changes = new HashMap<>();
        Map<Long, ScanSummary> later = new HashMap<>();
        for (ScanSummary scan : newestFirst) {
            if (scan.status() == ScanStatus.COMPLETED) {
                ScanSummary next = later.put(scan.projectId(), scan);
                if (next != null) {
                    changes.put(next.id(), next.totalFindings() - scan.totalFindings());
                }
            }
        }
        return changes;
    }

    private static void showChange(TableCell<ScanSummary, Integer> cell, int change) {
        Label label = new Label(change == 0 ? "=" : change > 0
                ? "\u25B2 " + Formats.number(change) : "\u25BC " + Formats.number(-change));
        label.getStyleClass().add(change == 0 ? "muted"
                : change > 0 ? "status-failed" : "status-ok");
        cell.setGraphic(label);
        cell.setTooltip(new Tooltip(change == 0 ? "As many findings as the scan before"
                : Formats.count(Math.abs(change), change > 0 ? "more finding" : "fewer finding")
                        + " than the scan before"));
    }

    private static Label createStatus(ScanStatus status) {
        Region dot = new Region();
        dot.getStyleClass().addAll("dot", switch (status) {
            case COMPLETED -> "resolved";
            case CANCELLED -> "severity-informational";
            case FAILED -> "severity-critical";
        });
        Label label = new Label(status.displayName(), dot);
        label.getStyleClass().add("severity-label");
        return label;
    }

    @Override
    public void refresh() {
        closeConfirmation();
        background.run(() -> history.findScanLog(MAXIMUM_SCANS), this::showScans, this::showError);
    }

    @FXML
    private void openSelectedScan() {
        ScanSummary selected = table.getSelectionModel().getSelectedItem();
        if (selected != null && selected.status() == ScanStatus.COMPLETED) {
            navigator.openFindings(selected);
        }
    }

    @FXML
    private void compareWithPrevious() {
        navigator.openComparison(table.getSelectionModel().getSelectedItem());
    }

    @FXML
    private void createReport() {
        navigator.openReport(table.getSelectionModel().getSelectedItem());
    }

    @FXML
    private void askToDelete() {
        scanToDelete = table.getSelectionModel().getSelectedItem();
        confirmLabel.setText("Delete the scan of " + scanToDelete.projectName() + " from "
                + Formats.dateTime(scanToDelete.finishedAt())
                + "? This cannot be undone. Your project files are not affected.");
        confirmPanel.setVisible(true);
    }

    @FXML
    private void closeConfirmation() {
        confirmPanel.setVisible(false);
    }

    @FXML
    private void deleteScan() {
        long id = scanToDelete.id();
        background.run(() -> history.deleteScan(id), deleted -> refresh(), this::showError);
    }

    private void showScans(List<ScanSummary> scans) {
        message.setText("");
        changes = findChanges(scans);
        table.getItems().setAll(scans);
    }

    private void showError(Throwable failure) {
        message.setText(ErrorText.describe(failure));
    }
}
