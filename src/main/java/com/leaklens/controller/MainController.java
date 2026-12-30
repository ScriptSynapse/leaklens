package com.leaklens.controller;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import com.leaklens.config.AppInfo;
import com.leaklens.config.Theme;
import com.leaklens.database.DatabaseProbe;
import com.leaklens.model.ScanSummary;
import com.leaklens.model.ScannedFinding;
import com.leaklens.model.Severity;
import com.leaklens.model.SystemCheck;
import com.leaklens.service.ApplicationServices;
import com.leaklens.service.DataFolder;
import com.leaklens.service.SystemCheckService;
import com.leaklens.util.ErrorDetails;

import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.control.Tooltip;
import javafx.scene.input.KeyCombination;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

/** Controls the window: it starts the services and switches between screens. */
public final class MainController implements Navigator {

    private final DataFolder dataFolder;
    private final DataFolder earlierFolder;
    private final Background background = new Background(this::reportUnexpected);
    private final Questions questions;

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
    private Label version;
    @FXML
    private StackPane content;
    @FXML
    private VBox startupPanel;
    @FXML
    private Label startupMessage;
    @FXML
    private VBox startupActions;
    @FXML
    private ProgressIndicator startupProgress;
    @FXML
    private Notifications notifications;

    /**
     * @param dataFolder    folder that holds the database and the fingerprint key
     * @param earlierFolder folder of an earlier version, which is copied the first time
     */
    public MainController(DataFolder dataFolder, DataFolder earlierFolder) {
        this.dataFolder = dataFolder;
        this.earlierFolder = earlierFolder;
        this.questions = (question, explanation, action, cancel) -> Dialogs.confirm(
                content.getScene().getWindow(), question, explanation, action, cancel);
    }

    /** Lets tests answer the questions. */
    MainController(DataFolder dataFolder, DataFolder earlierFolder, Questions questions) {
        this.dataFolder = dataFolder;
        this.earlierFolder = earlierFolder;
        this.questions = questions;
    }

    @FXML
    private void initialize() {
        Views.keepOneSelected(screens);
        version.setText("Version " + AppInfo.version());
        background.run(() -> new SystemCheckService(new DatabaseProbe()).runChecks(),
                this::showSystemChecks, failure -> systemStatus.setText("System check failed"));
        start();
    }

    /** Opens the database. Also used by the Try again button if that fails. */
    @FXML
    private void start() {
        startupMessage.setText("Opening LEAKLENS...");
        startupActions.setVisible(false);
        startupProgress.setVisible(true);
        background.run(() -> ApplicationServices.open(dataFolder, earlierFolder),
                this::createScreens, failure -> {
            startupMessage.setText(ErrorText.describe(failure));
            startupActions.setVisible(true);
            startupProgress.setVisible(false);
        });
    }

    private void createScreens(ApplicationServices services) {
        dashboard = new DashboardController(services.history(), background, this);
        newScan = new NewScanController(services, this, notifications,
                this::reportUnexpected);
        findings = new FindingsController(services.history(), background, notifications);
        history = new HistoryController(services.history(), background, this, questions,
                notifications);
        remediation = new RemediationController(services.history(), background, notifications);
        comparison = new ComparisonController(services.history(), background, this);
        reports = new ReportsController(services, background, notifications);
        settings = new SettingsController(services, background, questions, notifications,
                theme -> Appearance.apply(content.getScene(), theme));
        addScreen("dashboard", dashboard, dashboardButton);
        addScreen("new-scan", newScan, newScanButton);
        addScreen("findings", findings, findingsButton);
        addScreen("history", history, historyButton);
        addScreen("remediation", remediation, remediationButton);
        addScreen("comparison", comparison, comparisonButton);
        addScreen("reports", reports, reportsButton);
        addScreen("settings", settings, settingsButton);
        // Settings copied from an earlier version were not there yet when the window opened.
        Appearance.apply(content.getScene(), services.settings().current().theme());
        content.getChildren().remove(startupPanel);
        addShortcuts();
        navigation.setDisable(false);
        dashboardButton.fire();
        services.settings().problem().ifPresent(problem -> notifications.show(
                Notifications.Kind.ERROR, problem, "Open settings", settingsButton::fire));
    }

    /** Ctrl+1 to Ctrl+8 open the screens in the order of the sidebar. F5 loads one again. */
    private void addShortcuts() {
        var shortcuts = content.getScene().getAccelerators();
        int number = 1;
        for (Node button : navigation.getChildren()) {
            String key = String.valueOf(number++);
            shortcuts.put(KeyCombination.valueOf("Shortcut+" + key), ((ToggleButton) button)::fire);
            ((ToggleButton) button).setTooltip(new Tooltip("Ctrl+" + key));
        }
        shortcuts.put(KeyCombination.valueOf("Shortcut+N"), this::openNewScan);
        shortcuts.put(KeyCombination.valueOf("F5"),
                () -> ((ToggleButton) screens.getSelectedToggle()).fire());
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
    public void openFinding(ScannedFinding finding) {
        findings.selectFinding(finding);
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

    /** The theme to open the window with. */
    public Theme savedTheme() {
        return ApplicationServices.openSettings(dataFolder).current().theme();
    }

    /** Asks before closing if something would be lost. Returns true if the window may close. */
    public boolean confirmClose() {
        List<String> losses = findLosses();
        return losses.isEmpty() || questions.confirm("Close LEAKLENS?",
                String.join("\n", losses), "Close anyway", "Keep open");
    }

    /** Explains what closing now would lose. */
    List<String> findLosses() {
        List<String> losses = new ArrayList<>();
        if (newScan == null) {
            return losses; // The screens do not exist yet.
        }
        if (newScan.isScanning()) {
            losses.add("A scan is still running. It will stop, and its results are not saved.");
        }
        if (findings.hasUnsavedChanges() || remediation.hasUnsavedChanges()) {
            losses.add("You have changed a finding's status or note without saving it.");
        }
        if (settings.hasUnsavedChanges()) {
            losses.add("You have changed the settings without saving them.");
        }
        return losses;
    }

    /**
     * Tells the user about a defect in LEAKLENS. Can be called from any thread.
     *
     * <p>The window stays open, because an error on one screen rarely affects the others, and
     * closing would lose unsaved text.
     */
    public void reportUnexpected(Throwable error) {
        String details = ErrorDetails.describe(error);
        System.err.println(details);
        Platform.runLater(() -> {
            try {
                notifications.show(Notifications.Kind.ERROR, "Something unexpected went wrong. "
                        + "If it happens again, restart LEAKLENS.", "Details",
                        () -> showDetails(details));
            } catch (RuntimeException e) {
                // Reporting this as well could go on forever.
                System.err.println(ErrorDetails.describe(e));
            }
        });
    }

    private void showDetails(String details) {
        Dialogs.createDetails(content.getScene().getWindow(), "Something unexpected went wrong",
                "These details help to find the cause. They contain no file contents, detected "
                        + "values or messages, and are not sent anywhere.",
                "LEAKLENS " + AppInfo.version() + ", Java " + System.getProperty("java.version")
                        + ", " + System.getProperty("os.name") + "\n\n" + details).showAndWait();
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
