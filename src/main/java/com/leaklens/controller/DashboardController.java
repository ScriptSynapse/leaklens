package com.leaklens.controller;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import com.leaklens.exception.DatabaseException;
import com.leaklens.model.Overview;
import com.leaklens.model.ScanSummary;
import com.leaklens.model.Severity;
import com.leaklens.model.TrackedFinding;
import com.leaklens.service.HistoryService;
import com.leaklens.util.Formats;

import javafx.fxml.FXML;
import javafx.scene.chart.BarChart;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.XYChart;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/** Shows the current state of all scanned projects. */
class DashboardController implements Screen {

    private static final int RECENT_SCANS = 8;
    private static final int TREND_SCANS = 12;
    private static final int RECENT_EXPOSURES = 20;

    private final HistoryService history;
    private final Background background;
    private final Navigator navigator;

    @FXML
    private Label message;
    @FXML
    private VBox emptyPanel;
    @FXML
    private VBox overviewPanel;
    @FXML
    private Label scope;
    @FXML
    private Label securityStatus;
    @FXML
    private Label totalScans;
    @FXML
    private Label filesScanned;
    @FXML
    private Label totalFindings;
    @FXML
    private Label criticalFindings;
    @FXML
    private Label highFindings;
    @FXML
    private Label mediumFindings;
    @FXML
    private Label lowFindings;
    @FXML
    private Label resolvedFindings;
    @FXML
    private Label chartSummary;
    @FXML
    private SeverityChart severityChart;
    @FXML
    private Label trendTitle;
    @FXML
    private Label trendHint;
    @FXML
    private BarChart<String, Number> trendChart;
    @FXML
    private NumberAxis trendAxis;
    @FXML
    private TableView<ScanSummary> recentScans;
    @FXML
    private TableView<TrackedFinding> recentExposures;
    @FXML
    private Button viewButton;
    @FXML
    private Button viewExposureButton;

    DashboardController(HistoryService history, Background background, Navigator navigator) {
        this.history = history;
        this.background = background;
        this.navigator = navigator;
    }

    /** Everything on this screen, loaded together so that its numbers always match. */
    private record Content(Overview overview, int scans, List<ScanSummary> recent,
            List<ScanSummary> trend, List<TrackedFinding> exposures) {
    }

    @FXML
    private void initialize() {
        Views.hideWhenEmpty(message);
        severityChart.setOnSelected(navigator::openFindingsNeedingAction);
        Views.hideWhenEmpty(securityStatus);
        Views.hideWhenEmpty(scope);
        setUpTables();
        viewButton.disableProperty().bind(
                recentScans.getSelectionModel().selectedItemProperty().isNull());
        viewExposureButton.disableProperty().bind(
                recentExposures.getSelectionModel().selectedItemProperty().isNull());
    }

    @Override
    public void refresh() {
        background.run(this::loadContent, this::show,
                failure -> message.setText(ErrorText.describe(failure)));
    }

    @FXML
    private void openNewScan() {
        navigator.openNewScan();
    }

    @FXML
    private void openHistory() {
        navigator.openHistory();
    }

    @FXML
    private void openSelectedScan() {
        ScanSummary selected = recentScans.getSelectionModel().getSelectedItem();
        if (selected != null) {
            navigator.openFindings(selected);
        }
    }

    @FXML
    private void openSelectedExposure() {
        TrackedFinding selected = recentExposures.getSelectionModel().getSelectedItem();
        if (selected != null) {
            navigator.openFinding(selected.latest());
        }
    }

    private void setUpTables() {
        TableColumns.setOnOpen(recentScans, this::openSelectedScan);
        recentScans.getColumns().add(TableColumns.project());
        recentScans.getColumns().add(TableColumns.time("Finished", ScanSummary::finishedAt));
        recentScans.getColumns().add(
                TableColumns.findings("Findings", 80, ScanSummary::totalFindings));

        TableColumns.setOnOpen(recentExposures, this::openSelectedExposure);
        recentExposures.getColumns().add(TableColumns.fixWidth(TableColumns.create("Severity", 90,
                item -> item.finding().getSeverity(),
                (cell, severity) -> cell.setGraphic(SeverityStyle.createLabel(severity)))));
        recentExposures.getColumns().add(TableColumns.text("Type", 120,
                item -> item.finding().getType().displayName()));
        TableColumn<TrackedFinding, Instant> firstSeen =
                TableColumns.time("First found", item -> item.sightings().firstSeen());
        firstSeen.visibleProperty().bind(recentExposures.widthProperty().greaterThan(560));
        recentExposures.getColumns().add(TableColumns.location(TrackedFinding::finding));
        recentExposures.getColumns().add(firstSeen);
        recentExposures.setPlaceholder(new Label("Nothing needs action"));
    }

    private Content loadContent() throws DatabaseException {
        List<ScanSummary> latest = history.findLatestScans();
        List<ScanSummary> recent = history.findRecentScans(RECENT_SCANS);
        List<ScanSummary> trend = recent.isEmpty()
                ? List.of()
                : history.findScans(recent.getFirst().projectId()).stream()
                        .limit(TREND_SCANS).toList().reversed();
        // The list is sorted by risk, and sorting again by time keeps that order for equal times.
        List<TrackedFinding> exposures = history.findTrackedFindings().stream()
                .filter(item -> item.stillDetected() && item.finding().getStatus().needsAction())
                .sorted(Comparator.comparing(
                        (TrackedFinding item) -> item.sightings().firstSeen()).reversed())
                .limit(RECENT_EXPOSURES).toList();
        return new Content(Overview.of(latest, history.findFindings(latest)), history.countScans(),
                recent, trend, exposures);
    }

    private void show(Content content) {
        message.setText("");
        boolean hasScans = !content.recent().isEmpty();
        emptyPanel.setVisible(!hasScans);
        overviewPanel.setVisible(hasScans);
        if (!hasScans) {
            scope.setText("");
            securityStatus.setText("");
        } else {
            showOverview(content.overview());
            showTrend(content.trend());
        }
        totalScans.setText(Formats.number(content.scans()));
        recentScans.getItems().setAll(content.recent());
        recentExposures.getItems().setAll(content.exposures());
    }

    private void showOverview(Overview overview) {
        scope.setText("Latest scan of " + (overview.projects() == 1
                ? "your project" : "each of your " + overview.projects() + " projects")
                + ". Severities count what still needs action.");
        showSecurityStatus(overview);
        filesScanned.setText(Formats.number(overview.filesScanned()));
        totalFindings.setText(Formats.number(overview.totalFindings()));
        criticalFindings.setText(Formats.number(overview.needsAction().get(Severity.CRITICAL)));
        highFindings.setText(Formats.number(overview.needsAction().get(Severity.HIGH)));
        mediumFindings.setText(Formats.number(overview.needsAction().get(Severity.MEDIUM)));
        lowFindings.setText(Formats.number(overview.needsAction().get(Severity.LOW)));
        resolvedFindings.setText(Formats.number(overview.resolved()));
        chartSummary.setText(overview.totalNeedingAction() == 0
                ? "Nothing needs action"
                : Formats.count(overview.totalNeedingAction(), "finding") + " open or under review");
        severityChart.show(overview.needsAction());
    }

    /** Sums up the situation in one sentence, coloured by the most serious open finding. */
    private void showSecurityStatus(Overview overview) {
        Region dot = new Region();
        dot.getStyleClass().add("dot");
        Optional<Severity> worst = overview.worstOpenSeverity();
        if (worst.isPresent()) {
            Severity severity = worst.get();
            SeverityStyle.apply(dot, severity);
            int count = overview.needsAction().get(severity);
            securityStatus.setText((severity.compareTo(Severity.HIGH) <= 0
                    ? "Action needed: " : "No urgent findings: ")
                    + Formats.count(count, severity.displayName().toLowerCase(Locale.ROOT)
                    + " finding") + " to fix");
        } else {
            dot.getStyleClass().add("resolved");
            securityStatus.setText("No known exposures need action");
        }
        securityStatus.setGraphic(dot);
    }

    /** One bar for each scan of the most recently scanned project, from oldest to newest. */
    private void showTrend(List<ScanSummary> scans) {
        trendTitle.setText("Findings per scan: " + scans.getLast().projectName());
        boolean enoughScans = scans.size() > 1;
        trendHint.setText(enoughScans
                ? "Oldest to newest" : "Scan this project again to see how its findings change");
        trendChart.setVisible(enoughScans);

        XYChart.Series<String, Number> series = new XYChart.Series<>();
        for (int i = 0; i < scans.size(); i++) {
            series.getData().add(new XYChart.Data<>(String.valueOf(i + 1), scans.get(i).totalFindings()));
        }
        // JavaFX would choose steps such as 2.5, but there is no half finding.
        int most = scans.stream().mapToInt(ScanSummary::totalFindings).max().orElse(0);
        int step = wholeStep(most);
        trendAxis.setTickUnit(step);
        trendAxis.setUpperBound(step * Math.max(1, Math.ceilDiv(most, step)));
        trendChart.getData().setAll(List.of(series));
        // The chart creates the bars when the data is added, so tooltips are attached afterwards.
        for (int i = 0; i < scans.size(); i++) {
            ScanSummary scan = scans.get(i);
            Tooltip.install(series.getData().get(i).getNode(), new Tooltip(
                    Formats.dateTime(scan.finishedAt()) + "\n"
                            + Formats.count(scan.totalFindings(), "finding")));
        }
    }

    /** Finds a round step (1, 2, 5, 10, 20, 50...) that divides the axis into at most five parts. */
    static int wholeStep(int largest) {
        for (int power = 1;; power *= 10) {
            for (int factor : new int[] {1, 2, 5}) {
                if ((long) factor * power * 5 >= largest) {
                    return factor * power;
                }
            }
        }
    }
}
