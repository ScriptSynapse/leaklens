package com.leaklens.controller;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Predicate;

import com.leaklens.exception.DatabaseException;
import com.leaklens.model.CredentialType;
import com.leaklens.model.Finding;
import com.leaklens.model.FindingKey;
import com.leaklens.model.FindingStatus;
import com.leaklens.model.ScanSummary;
import com.leaklens.model.ScannedFinding;
import com.leaklens.model.Severity;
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

/** Lists findings with filters, and shows the details of the selected one. */
class FindingsController implements Screen {

    private static final int SCAN_CHOICES = 200;
    private static final Choice<ScanSummary> LATEST =
            new Choice<>("Latest scan of every project", null);
    private static final Choice<CredentialType> ALL_TYPES = new Choice<>("All types", null);
    private static final Choice<Severity> ALL_SEVERITIES = new Choice<>("All severities", null);
    private static final Choice<Predicate<Finding>> ALL_STATUSES =
            new Choice<>("All statuses", finding -> true);
    private static final Choice<Predicate<Finding>> NEEDS_ACTION =
            new Choice<>("Needs action", finding -> finding.getStatus().needsAction());

    private final HistoryService history;
    private final Background background;
    private final FindingDetailsController details;

    /** All loaded findings. The table shows a filtered and sorted view of this list. */
    private final ObservableList<ScannedFinding> findings = FXCollections.observableArrayList();
    private final FilteredList<ScannedFinding> filtered = new FilteredList<>(findings);

    /** Scan to show, or null for the latest scan of every project. */
    private Long selectedScanId;
    /** A finding to select once the scan it belongs to is loaded. */
    private ScannedFinding findingToSelect;
    /** True while the list of scans is being replaced, which is not a choice by the user. */
    private boolean updatingScans;

    @FXML
    private ComboBox<Choice<ScanSummary>> scanChoice;
    @FXML
    private ComboBox<Choice<CredentialType>> typeChoice;
    @FXML
    private ComboBox<Choice<Severity>> severityChoice;
    @FXML
    private ComboBox<Choice<Predicate<Finding>>> statusChoice;
    @FXML
    private TextField searchField;
    @FXML
    private Label countLabel;
    @FXML
    private Label message;
    @FXML
    private SplitPane splitPane;
    @FXML
    private TableView<ScannedFinding> table;

    FindingsController(HistoryService history, Background background,
            Notifications notifications) {
        this.history = history;
        this.background = background;
        this.details = new FindingDetailsController(history, background, notifications,
                this::showDecision);
    }

    @FXML
    private void initialize() {
        Views.hideWhenEmpty(message);
        typeChoice.getItems().add(ALL_TYPES);
        for (CredentialType type : CredentialType.values()) {
            typeChoice.getItems().add(new Choice<>(type.displayName(), type));
        }
        typeChoice.setValue(ALL_TYPES);
        typeChoice.valueProperty().addListener(observable -> applyFilter());
        severityChoice.getItems().add(ALL_SEVERITIES);
        for (Severity severity : Severity.values()) {
            severityChoice.getItems().add(choiceOf(severity));
        }
        severityChoice.setValue(ALL_SEVERITIES);
        statusChoice.getItems().addAll(List.of(ALL_STATUSES, NEEDS_ACTION));
        for (FindingStatus status : FindingStatus.values()) {
            statusChoice.getItems().add(
                    new Choice<>(status.displayName(), finding -> finding.getStatus() == status));
        }
        statusChoice.setValue(ALL_STATUSES);

        severityChoice.valueProperty().addListener(observable -> applyFilter());
        statusChoice.valueProperty().addListener(observable -> applyFilter());
        searchField.textProperty().addListener(observable -> applyFilter());
        scanChoice.valueProperty().addListener((observable, before, after) -> {
            if (!updatingScans && after != null) {
                selectedScanId = after.value() == null ? null : after.value().id();
                loadFindings();
            }
        });
        setUpTable();

        Parent detailsView = Views.load("finding-details", details);
        SplitPane.setResizableWithParent(detailsView, false);
        splitPane.getItems().add(detailsView);
        splitPane.setDividerPositions(0.6);
        details.show(null);
    }

    /** Chooses what the next refresh will show. */
    void selectScan(ScanSummary scan) {
        selectedScanId = scan.id();
        clearFilter();
    }

    /** Shows a finding in its scan, whatever was filtered before. */
    void selectFinding(ScannedFinding finding) {
        selectScan(finding.scan());
        findingToSelect = finding;
    }

    /** Chooses what the next refresh will show. */
    void selectNeedingAction(Severity severity) {
        selectedScanId = null;
        clearFilter();
        severityChoice.setValue(choiceOf(severity));
        statusChoice.setValue(NEEDS_ACTION);
    }

    boolean hasUnsavedChanges() {
        return details.hasUnsavedChanges();
    }

    @Override
    public void refresh() {
        background.run(() -> history.findRecentScans(SCAN_CHOICES), this::showScans, this::showError);
    }

    @FXML
    private void clearFilter() {
        typeChoice.setValue(ALL_TYPES);
        severityChoice.setValue(ALL_SEVERITIES);
        statusChoice.setValue(ALL_STATUSES);
        searchField.clear();
    }

    private void setUpTable() {
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_ALL_COLUMNS);
        TableColumn<ScannedFinding, Integer> score =
                TableColumns.addFindingColumns(table, ScannedFinding::finding);
        TableColumn<ScannedFinding, String> project =
                TableColumns.text("Project", 95, item -> item.scan().projectName());
        // In a narrow window the details panel still shows the values that are left out here.
        project.setMinWidth(98);
        project.visibleProperty().bind(table.widthProperty().greaterThan(740));
        TableColumn<ScannedFinding, Integer> confidence =
                TableColumns.confidence(ScannedFinding::finding);
        confidence.visibleProperty().bind(table.widthProperty().greaterThan(580));
        table.getColumns().add(2, confidence);
        table.getColumns().add(project);
        table.getColumns().add(TableColumns.status(ScannedFinding::finding));
        TableColumn<ScannedFinding, String> id = TableColumns.fixWidth(TableColumns.text("ID", 88,
                item -> FindingKey.of(item.finding()).reference()));
        id.visibleProperty().bind(table.widthProperty().greaterThan(840));
        table.getColumns().add(0, id);

        SortedList<ScannedFinding> sorted = new SortedList<>(filtered);
        sorted.comparatorProperty().bind(table.comparatorProperty());
        table.setItems(sorted);
        table.getSortOrder().add(score);
        table.getSelectionModel().selectedItemProperty().addListener(
                (observable, before, after) -> details.show(after));
    }

    private void showScans(List<ScanSummary> scans) {
        updatingScans = true;
        scanChoice.getItems().setAll(List.of(LATEST));
        for (ScanSummary scan : scans) {
            scanChoice.getItems().add(ScanChoices.choiceOf(scan));
        }
        // A deleted scan is no longer in the list, so the latest scans are shown instead.
        Optional<Choice<ScanSummary>> selected = scanChoice.getItems().stream()
                .filter(choice -> choice.value() != null
                        && Long.valueOf(choice.value().id()).equals(selectedScanId))
                .findFirst();
        selectedScanId = selected.map(choice -> choice.value().id()).orElse(null);
        scanChoice.setValue(selected.orElse(LATEST));
        updatingScans = false;
        loadFindings();
    }

    private void loadFindings() {
        ScanSummary scan = scanChoice.getValue().value();
        background.run(() -> loadFindings(scan), this::showFindings, this::showError);
    }

    private List<ScannedFinding> loadFindings(ScanSummary scan) throws DatabaseException {
        return history.findFindings(scan == null ? history.findLatestScans() : List.of(scan));
    }

    private void showFindings(List<ScannedFinding> loaded) {
        message.setText("");
        ScannedFinding previous = findingToSelect != null
                ? findingToSelect : table.getSelectionModel().getSelectedItem();
        findingToSelect = null;
        findings.setAll(loaded);
        applyFilter();
        // The loaded objects are new, so the earlier selection is found by its content.
        table.getSelectionModel().clearSelection();
        if (previous != null) {
            table.getItems().stream()
                    .filter(item -> item.sharesDecisionWith(previous)
                            && item.finding().getLineNumber() == previous.finding().getLineNumber())
                    .findFirst()
                    .ifPresent(item -> {
                        table.getSelectionModel().select(item);
                        table.scrollTo(item);
                    });
        }
    }

    private void showError(Throwable failure) {
        message.setText(ErrorText.describe(failure));
    }

    private void applyFilter() {
        CredentialType type = typeChoice.getValue().value();
        Severity severity = severityChoice.getValue().value();
        Predicate<Finding> status = statusChoice.getValue().value();
        String search = searchField.getText().strip().toLowerCase(Locale.ROOT);
        filtered.setPredicate(item -> (type == null || item.finding().getType() == type)
                && (severity == null || item.finding().getSeverity() == severity)
                && status.test(item.finding())
                && TableColumns.matches(item, search));
        countLabel.setText(filtered.size() == findings.size()
                ? Formats.count(findings.size(), "finding")
                : Formats.number(filtered.size()) + " of " + Formats.count(findings.size(), "finding"));
        boolean noScans = scanChoice.getItems().size() <= 1; // Only "Latest scan" is there.
        table.setPlaceholder(new Label(noScans ? "No scans yet. Scan a folder to see its findings."
                : findings.isEmpty() ? "No findings in this scan"
                : "No findings match these filters"));
    }

    /** Called after a decision is saved. One decision can cover several rows. */
    private void showDecision(ScannedFinding saved) {
        for (ScannedFinding item : findings) {
            if (item.sharesDecisionWith(saved)) {
                item.finding().setStatus(saved.finding().getStatus());
                item.finding().setRemediationNote(saved.finding().getRemediationNote());
            }
        }
        applyFilter();
        table.refresh();
        if (table.getItems().stream().noneMatch(item -> item.sharesDecisionWith(saved))) {
            details.notifyHidden(saved);
        }
    }

    private static Choice<Severity> choiceOf(Severity severity) {
        return new Choice<>(severity.displayName(), severity);
    }
}
