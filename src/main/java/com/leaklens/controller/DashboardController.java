package com.leaklens.controller;

import java.util.List;

import com.leaklens.exception.DatabaseException;
import com.leaklens.model.Overview;
import com.leaklens.model.ScanSummary;
import com.leaklens.model.Severity;
import com.leaklens.service.HistoryService;
import com.leaklens.util.Formats;

import javafx.fxml.FXML;
import javafx.scene.chart.BarChart;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.XYChart;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.VBox;

/** Shows the current state of all scanned projects. */
class DashboardController implements Screen {

    private static final int RECENT_SCANS = 8;
    private static final int TREND_SCANS = 12;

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
    private Label filesScanned;
    @FXML
    private Label totalFindings;
    @FXML
    private Label criticalFindings;
    @FXML
    private Label highFindings;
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
    private Button viewButton;

    DashboardController(HistoryService history, Background background, Navigator navigator) {
        this.history = history;
        this.background = background;
        this.navigator = navigator;
    }

    /** Everything on this screen, loaded together so that its numbers always match. */
    private record Content(Overview overview, List<ScanSummary> recent, List<ScanSummary> trend) {
    }

    @FXML
    private void initialize() {
        Views.hideWhenEmpty(message);
        severityChart.setOnSelected(navigator::openFindingsNeedingAction);
        TableColumns.setUpScanTable(recentScans, this::openSelectedScan);
        viewButton.disableProperty().bind(
                recentScans.getSelectionModel().selectedItemProperty().isNull());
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

    private Content loadContent() throws DatabaseException {
        List<ScanSummary> latest = history.findLatestScans();
        List<ScanSummary> recent = history.findRecentScans(RECENT_SCANS);
        List<ScanSummary> trend = recent.isEmpty()
                ? List.of()
                : history.findScans(recent.getFirst().projectId()).stream()
                        .limit(TREND_SCANS).toList().reversed();
        return new Content(Overview.of(latest, history.findFindings(latest)), recent, trend);
    }

    private void show(Content content) {
        message.setText("");
        boolean hasScans = !content.recent().isEmpty();
        emptyPanel.setVisible(!hasScans);
        overviewPanel.setVisible(hasScans);
        if (hasScans) {
            showOverview(content.overview());
            showTrend(content.trend());
        }
        recentScans.getItems().setAll(content.recent());
    }

    private void showOverview(Overview overview) {
        scope.setText("Latest scan of " + (overview.projects() == 1
                ? "your project" : "each of your " + overview.projects() + " projects"));
        filesScanned.setText(Formats.number(overview.filesScanned()));
        totalFindings.setText(Formats.number(overview.totalFindings()));
        criticalFindings.setText(Formats.number(overview.needsAction().get(Severity.CRITICAL)));
        highFindings.setText(Formats.number(overview.needsAction().get(Severity.HIGH)));
        resolvedFindings.setText(Formats.number(overview.resolved()));
        chartSummary.setText(overview.totalNeedingAction() == 0
                ? "Nothing needs action"
                : Formats.count(overview.totalNeedingAction(), "finding") + " open or under review");
        severityChart.show(overview.needsAction());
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
