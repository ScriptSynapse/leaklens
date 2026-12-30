package com.leaklens.controller;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.stream.Collectors;

import com.leaklens.config.AppInfo;
import com.leaklens.config.Theme;
import com.leaklens.database.DatabaseProbe;
import com.leaklens.exception.HistoryUnusableException;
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
import javafx.geometry.Bounds;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.ScrollPane;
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
    private ExposureOverviewController exposureOverview;
    private RemediationClosureController closure;
    private CasebookController casebook;
    private DeveloperController developer;

    @FXML
    private ScrollPane navigationScroll;
    @FXML
    private VBox navigation;
    @FXML
    private VBox forensicsSection;
    @FXML
    private ToggleButton forensicsToggle;
    @FXML
    private VBox forensicsNavigation;
    @FXML
    private ToggleButton overviewButton;
    @FXML
    private ToggleButton replayButton;
    @FXML
    private ToggleButton lineageButton;
    @FXML
    private ToggleButton radiusButton;
    @FXML
    private ToggleButton closureButton;
    @FXML
    private ToggleButton casebookButton;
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
    private ToggleButton developerButton;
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
    private Button newHistoryButton;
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
        forensicsNavigation.visibleProperty().bind(forensicsToggle.selectedProperty());
        Views.collapseWhenHidden(forensicsNavigation);
        // An open screen must stay visible in the sidebar, however it was opened.
        screens.selectedToggleProperty().addListener((observable, before, selected) -> {
            if (forensicsNavigation.getChildren().contains(selected)) {
                forensicsToggle.setSelected(true);
            }
            showInSidebar((Node) selected);
        });
        version.setText("Version " + AppInfo.version());
        background.run(() -> new SystemCheckService(new DatabaseProbe()).runChecks(),
                this::showSystemChecks, failure -> systemStatus.setText("System check failed"));
        start();
    }

    /** Opens the database. Also used by the Try again button if that fails. */
    @FXML
    private void start() {
        open(() -> ApplicationServices.open(dataFolder, earlierFolder));
    }

    /** Offered if the history is damaged or its key is missing. Nothing is deleted. */
    @FXML
    private void startNewHistory() {
        if (questions.confirm("Start a new history?", "Your earlier scans, decisions and cases "
                + "will no longer be shown. Their files are kept in a folder whose name starts "
                + "with set-aside, in " + dataFolder.path() + ".", "Start a new history",
                "Cancel")) {
            open(() -> ApplicationServices.startNewHistory(dataFolder));
        }
    }

    private void open(Callable<ApplicationServices> action) {
        startupMessage.setText("Opening LEAKLENS...");
        startupActions.setVisible(false);
        startupProgress.setVisible(true);
        background.run(action, this::createScreens, failure -> {
            newHistoryButton.setVisible(failure instanceof HistoryUnusableException);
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
        addForensicScreens(services);
        // Settings copied from an earlier version were not there yet when the window opened.
        Appearance.apply(content.getScene(), services.settings().current().theme());
        content.getChildren().remove(startupPanel);
        addShortcuts();
        forensicsSection.setDisable(false);
        navigation.setDisable(false);
        dashboardButton.fire();
        services.settings().problem().ifPresent(problem -> notifications.show(
                Notifications.Kind.ERROR, problem, "Open settings", settingsButton::fire));
    }

    /** Scrolls the sidebar if a button is outside the visible part of a small window. */
    private void showInSidebar(Node button) {
        if (button == null || button.getScene() == null) {
            return;
        }
        Node list = navigationScroll.getContent();
        // Opening the forensic section has just changed the positions.
        navigationScroll.applyCss();
        navigationScroll.layout();
        double hidden = list.getLayoutBounds().getHeight()
                - navigationScroll.getViewportBounds().getHeight();
        if (hidden <= 0) {
            return;
        }
        Bounds place = list.sceneToLocal(button.localToScene(button.getLayoutBounds()));
        double top = navigationScroll.getVvalue() * hidden;
        double visible = navigationScroll.getViewportBounds().getHeight();
        if (place.getMinY() < top) {
            navigationScroll.setVvalue(place.getMinY() / hidden);
        } else if (place.getMaxY() > top + visible) {
            navigationScroll.setVvalue((place.getMaxY() - visible) / hidden);
        }
    }

    private void addForensicScreens(ApplicationServices services) {
        ForensicsContext context = new ForensicsContext(services.cases(), background);
        exposureOverview = new ExposureOverviewController(services, context, this, notifications,
                this::reportUnexpected);
        closure = new RemediationClosureController(services.cases(), background, notifications,
                context, this);
        casebook = new CasebookController(services, background, notifications, context, this);
        addScreen("exposure-overview", exposureOverview, overviewButton);
        addScreen("exposure-replay", new ExposureReplayController(context, this), replayButton);
        addScreen("secret-lineage", new SecretLineageController(context, this), lineageButton);
        addScreen("blast-radius", new BlastRadiusController(context, this), radiusButton);
        addScreen("remediation-closure", closure, closureButton);
        addScreen("casebook", casebook, casebookButton);
        developer = new DeveloperController(services, context, background, this, questions,
                notifications, this::reportUnexpected);
        addScreen("developer", developer, developerButton);
    }

    /**
     * Ctrl+1 to Ctrl+9 open the screens in the order of the sidebar, and Ctrl+Shift+1 to
     * Ctrl+Shift+6 the forensic ones. F5 loads one again.
     */
    private void addShortcuts() {
        var shortcuts = content.getScene().getAccelerators();
        addShortcuts(navigation, "Shortcut+", "Ctrl+");
        addShortcuts(forensicsNavigation, "Shortcut+Shift+", "Ctrl+Shift+");
        shortcuts.put(KeyCombination.valueOf("Shortcut+N"), this::openNewScan);
        shortcuts.put(KeyCombination.valueOf("F5"),
                () -> ((ToggleButton) screens.getSelectedToggle()).fire());
    }

    private void addShortcuts(VBox buttons, String keys, String shownKeys) {
        int number = 1;
        for (Node button : buttons.getChildren()) {
            content.getScene().getAccelerators().put(KeyCombination.valueOf(keys + number),
                    ((ToggleButton) button)::fire);
            ((ToggleButton) button).setTooltip(new Tooltip(shownKeys + number));
            button.focusedProperty().addListener((observable, before, focused) -> {
                if (focused) {
                    showInSidebar(button);
                }
            });
            number++;
        }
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
    public void openDeveloperMode() {
        developerButton.fire();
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

    @Override
    public void openExposureOverview() {
        overviewButton.fire();
    }

    @Override
    public void openExposureReplay() {
        replayButton.fire();
    }

    @Override
    public void openClosure() {
        closureButton.fire();
    }

    @Override
    public void openCasebook() {
        casebookButton.fire();
    }

    @Override
    public void investigate(Path folder) {
        overviewButton.fire();
        exposureOverview.investigate(folder);
    }

    /** Lets tests save a report without the file dialog of the operating system. */
    CasebookController casebook() {
        return casebook;
    }

    /** Lets tests save a report without the file dialog of the operating system. */
    ReportsController reports() {
        return reports;
    }

    /** Lets tests wait for data. */
    void waitForBackground() throws InterruptedException {
        background.waitUntilIdle();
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
        if (exposureOverview.isInvestigating()) {
            losses.add("An investigation is still running. It will stop, and nothing of it is "
                    + "saved.");
        }
        if (developer.isRunning()) {
            losses.add("Developer Mode is still checking a project. It will stop.");
        }
        if (closure.hasUnsavedChanges() || casebook.hasUnsavedChanges()) {
            losses.add("You have typed a note or reason for a case without saving it.");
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
            exposureOverview.shutdown();
            developer.shutdown();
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
