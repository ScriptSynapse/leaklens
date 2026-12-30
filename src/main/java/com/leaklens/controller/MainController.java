package com.leaklens.controller;

import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;

import com.leaklens.database.DatabaseProbe;
import com.leaklens.model.ScanSummary;
import com.leaklens.model.Severity;
import com.leaklens.model.SystemCheck;
import com.leaklens.service.ApplicationServices;
import com.leaklens.service.SystemCheckService;

import javafx.fxml.FXML;
import javafx.scene.Parent;
import javafx.scene.control.Label;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

/** Controls the window: it starts the services and switches between screens. */
public class MainController implements Navigator {

    private final Path dataFolder;
    private final Background background = new Background();

    private DashboardController dashboard;
    private NewScanController newScan;
    private FindingsController findings;
    private HistoryController history;
    private RemediationController remediation;
    private ComparisonController comparison;
    private ReportsController reports;
    private SettingsController settings;

    @FXML
    private VBox navigation;
    @FXML
    private ToggleGroup screens;
    @FXML
    private ToggleButton dashboardButton;
    @FXML
    private ToggleButton newScanButton;
    @FXML
    private ToggleButton findingsButton;
    @FXML
    private ToggleButton historyButton;
    @FXML
    private ToggleButton remediationButton;
    @FXML
    private ToggleButton comparisonButton;
    @FXML
    private ToggleButton reportsButton;
    @FXML
    private ToggleButton settingsButton;
    @FXML
    private Label systemStatus;
    @FXML
    private StackPane content;
    @FXML
    private VBox startupPanel;
    @FXML
    private Label startupMessage;
    @FXML
    private VBox startupActions;

    /** @param dataFolder folder that holds the database and the fingerprint key */
    public MainController(Path dataFolder) {
        this.dataFolder = dataFolder;
    }

    @FXML
    private void initialize() {
        // Selecting the current screen again would otherwise leave no button selected.
        screens.selectedToggleProperty().addListener((observable, before, after) -> {
            if (after == null) {
                before.setSelected(true);
            }
        });
        background.run(() -> new SystemCheckService(new DatabaseProbe()).runChecks(),
                this::showSystemChecks, failure -> systemStatus.setText("System check failed"));
        start();
    }

    /** Opens the database. Also used by the Try again button if that fails. */
    @FXML
    private void start() {
        startupMessage.setText("Opening LEAKLENS...");
        startupActions.setVisible(false);
        background.run(() -> ApplicationServices.open(dataFolder), this::createScreens, failure -> {
            startupMessage.setText(ErrorText.describe(failure));
            startupActions.setVisible(true);
        });
    }

    private void createScreens(ApplicationServices services) {
        dashboard = new DashboardController(services.history(), background, this);
        newScan = new NewScanController(services, this);
        findings = new FindingsController(services.history(), background);
        history = new HistoryController(services.history(), background, this);
        remediation = new RemediationController(services.history(), background);
        comparison = new ComparisonController(services.history(), background, this);
        reports = new ReportsController(services, background);
        settings = new SettingsController(services, background);
        addScreen("dashboard", dashboard, dashboardButton);
        addScreen("new-scan", newScan, newScanButton);
        addScreen("findings", findings, findingsButton);
        addScreen("history", history, historyButton);
        addScreen("remediation", remediation, remediationButton);
        addScreen("comparison", comparison, comparisonButton);
        addScreen("reports", reports, reportsButton);
        addScreen("settings", settings, settingsButton);
        content.getChildren().remove(startupPanel);
        navigation.setDisable(false);
        dashboardButton.fire();
    }

    /** Screens stay loaded, so a running scan or an unsaved note survives switching away. */
    private void addScreen(String name, Screen controller, ToggleButton button) {
        Parent view = Views.load(name, controller);
        view.visibleProperty().bind(button.selectedProperty());
        view.managedProperty().bind(button.selectedProperty());
        content.getChildren().add(view);
        button.setOnAction(event -> controller.refresh());
    }

    @Override
    public void openNewScan() {
        newScanButton.fire();
    }

    @Override
    public void openHistory() {
        historyButton.fire();
    }

    @Override
    public void openComparison(ScanSummary scan) {
        comparison.selectScan(scan);
        comparisonButton.fire();
    }

    @Override
    public void openReport(ScanSummary scan) {
        reports.selectScan(scan);
        reportsButton.fire();
    }

    @Override
    public void openFindings(ScanSummary scan) {
        findings.selectScan(scan);
        findingsButton.fire();
    }

    @Override
    public void openFindingsNeedingAction(Severity severity) {
        findings.selectNeedingAction(severity);
        findingsButton.fire();
    }

    /** Lets tests save a report without the file dialog of the operating system. */
    ReportsController reports() {
        return reports;
    }

    /** Stops a running scan and waits briefly for unfinished saving. */
    public void shutdown() {
        if (newScan != null) {
            newScan.shutdown();
        }
        background.shutdown();
    }

    private void showSystemChecks(List<SystemCheck> checks) {
        boolean ready = checks.stream().allMatch(SystemCheck::passed);
        systemStatus.setText(ready ? "All components ready" : "A component is unavailable");
        systemStatus.getStyleClass().add(ready ? "status-ok" : "status-failed");
        systemStatus.setTooltip(new Tooltip(checks.stream()
                .map(check -> check.name() + ": " + check.detail())
                .collect(Collectors.joining("\n"))));
    }
}
