package com.leaklens.controller;

import java.util.List;

import com.leaklens.model.ScanSummary;
import com.leaklens.service.HistoryService;
import com.leaklens.util.Formats;

import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;
import javafx.scene.layout.HBox;

/** Lists earlier scans, which can be opened or deleted. */
class HistoryController implements Screen {

    private static final int MAXIMUM_SCANS = 200;

    private final HistoryService history;
    private final Background background;
    private final Navigator navigator;
    /** The scan the user was asked about. The selection could change before they answer. */
    private ScanSummary scanToDelete;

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
        TableColumns.setUpScanTable(table, this::openSelectedScan);
        var nothingSelected = table.getSelectionModel().selectedItemProperty().isNull();
        for (Button button : List.of(viewButton, compareButton, reportButton, deleteButton)) {
            button.disableProperty().bind(nothingSelected);
        }
    }

    @Override
    public void refresh() {
        closeConfirmation();
        background.run(() -> history.findRecentScans(MAXIMUM_SCANS), this::showScans, this::showError);
    }

    @FXML
    private void openSelectedScan() {
        ScanSummary selected = table.getSelectionModel().getSelectedItem();
        if (selected != null) {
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
        table.getItems().setAll(scans);
    }

    private void showError(Throwable failure) {
        message.setText(ErrorText.describe(failure));
    }
}
