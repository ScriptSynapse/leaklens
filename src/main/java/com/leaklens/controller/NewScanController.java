package com.leaklens.controller;

import java.io.File;
import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import com.leaklens.config.Settings;
import com.leaklens.exception.SettingsException;
import com.leaklens.model.Coverage;
import com.leaklens.model.ScanChange;
import com.leaklens.model.ScanComparison;
import com.leaklens.model.ScanResult;
import com.leaklens.model.ScanSummary;
import com.leaklens.model.Severity;
import com.leaklens.model.SkipReason;
import com.leaklens.scanner.ScanOptions;
import com.leaklens.service.ApplicationServices;
import com.leaklens.service.ScanRunner;
import com.leaklens.util.Formats;

import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.DirectoryChooser;

/** Lets the user choose a folder, scan it and see a summary. */
class NewScanController implements Screen {

    private static final int SHUTDOWN_TIMEOUT_MS = 3000;

    private final ApplicationServices services;
    private final Navigator navigator;
    private final Notifications notifications;
    private final Consumer<Throwable> onUnexpected;
    private ScanTask task;
    private Thread scanThread;
    private ScanSummary lastScan;

    @FXML
    private TextField folderField;
    @FXML
    private Button browseButton;
    @FXML
    private Button startButton;
    @FXML
    private Label message;
    @FXML
    private VBox progressPanel;
    @FXML
    private ProgressBar progressBar;
    @FXML
    private Label progressLabel;
    @FXML
    private Label filesCount;
    @FXML
    private Label filesLabel;
    @FXML
    private Label findingsCount;
    @FXML
    private CheckBox optionsBox;
    @FXML
    private VBox optionsPanel;
    @FXML
    private TextArea extensionsField;
    @FXML
    private TextArea foldersField;
    @FXML
    private TextField sizeField;
    @FXML
    private Button cancelButton;
    @FXML
    private VBox resultPanel;
    @FXML
    private Label resultTitle;
    @FXML
    private Label resultSummary;
    @FXML
    private FlowPane resultSeverities;
    @FXML
    private Label resultChanges;
    @FXML
    private Button compareButton;
    @FXML
    private Label resultTypes;
    @FXML
    private Label resultIgnored;
    @FXML
    private Label resultSkipped;
    @FXML
    private Button viewFindingsButton;

    /** @param onUnexpected is told about failures that are defects in LEAKLENS */
    NewScanController(ApplicationServices services, Navigator navigator,
            Notifications notifications, Consumer<Throwable> onUnexpected) {
        this.services = services;
        this.navigator = navigator;
        this.notifications = notifications;
        this.onUnexpected = onUnexpected;
    }

    @FXML
    private void initialize() {
        Views.hideWhenEmpty(message);
        Views.collapseWhenHidden(optionsPanel);
        optionsPanel.visibleProperty().bind(optionsBox.selectedProperty());
        optionsBox.selectedProperty().addListener((observable, before, selected) -> {
            if (selected) {
                fillOptions(services.settings().current());
            }
        });
    }

    /** The screen keeps its state, because a scan may still be running. */
    @Override
    public void refresh() {
        folderField.requestFocus();
    }

    @FXML
    private void chooseFolder() {
        DirectoryChooser chooser = new DirectoryChooser();
        chooser.setTitle("Choose a project folder to scan");
        File current = new File(folderField.getText().strip());
        if (current.isDirectory()) {
            chooser.setInitialDirectory(current);
        }
        File chosen = chooser.showDialog(folderField.getScene().getWindow());
        if (chosen != null) {
            folderField.setText(chosen.getPath());
            message.setText("");
        }
    }

    @FXML
    private void startScan() {
        if (isScanning()) {
            return;
        }
        ScanOptions options;
        try {
            options = chosenOptions();
        } catch (SettingsException e) {
            message.setText(ErrorText.describe(e));
            return;
        }
        message.setText("");
        resultPanel.setVisible(false);
        showRunning(true);
        cancelButton.setDisable(false);

        showProgress(new ScanTask.Progress(ScanTask.Step.FINDING_FILES, 0, 0, 0));
        task = new ScanTask(services.scanRunner(options), folderField.getText(),
                this::showProgress);
        task.setOnSucceeded(event -> {
            showRunning(false);
            showResult(task.getValue());
            boolean complete = isComplete(task.getValue().result());
            notifyIfHidden(complete ? Notifications.Kind.SUCCESS : Notifications.Kind.ERROR,
                    "Scan of " + lastScan.projectName()
                    + (complete ? " finished: " : " is incomplete: ") + Formats.count(lastScan.totalFindings(),
                    "potential credential") + " found", "View results");
        });
        task.setOnCancelled(event -> {
            showRunning(false);
            message.setText("The scan was cancelled.");
        });
        task.setOnFailed(event -> {
            showRunning(false);
            Throwable failure = task.getException();
            message.setText(ErrorText.describe(failure));
            if (ErrorText.isUnexpected(failure)) {
                onUnexpected.accept(failure);
            } else {
                notifyIfHidden(Notifications.Kind.ERROR, "The scan could not be completed.",
                        "Show why");
            }
        });
        scanThread = new Thread(task, "leaklens-scan");
        scanThread.setDaemon(true);
        scanThread.start();
    }

    @FXML
    private void cancelScan() {
        task.cancel();
    }

    @FXML
    private void openFindings() {
        navigator.openFindings(lastScan);
    }

    @FXML
    private void openComparison() {
        navigator.openComparison(lastScan);
    }

    /** A scan can take minutes, so the user may be on another screen when it ends. */
    private void notifyIfHidden(Notifications.Kind kind, String text, String action) {
        if (!Views.isShown(folderField)) {
            notifications.show(kind, text, action, navigator::openNewScan);
        }
    }

    /** Not the same as isRunning, which is still false for a moment after the scan was started. */
    boolean isScanning() {
        return task != null && !task.isDone();
    }

    void shutdown() {
        if (scanThread == null) {
            return;
        }
        task.cancel();
        try {
            // The thread may still be recording that the scan was cancelled, even if the user
            // cancelled it before closing the window.
            scanThread.join(SHUTDOWN_TIMEOUT_MS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** Uses the settings, unless the user chose other options for this scan. */
    private ScanOptions chosenOptions() throws SettingsException {
        return optionsBox.isSelected()
                ? Settings.parseScanOptions(extensionsField.getText(), foldersField.getText(),
                        sizeField.getText())
                : services.settings().current().scanOptions();
    }

    private void fillOptions(Settings settings) {
        extensionsField.setText(settings.extensionsText());
        foldersField.setText(settings.foldersText());
        sizeField.setText(settings.megabytesText());
    }

    private void showProgress(ScanTask.Progress progress) {
        boolean findingFiles = progress.step() == ScanTask.Step.FINDING_FILES;
        progressLabel.setText(switch (progress.step()) {
            case FINDING_FILES -> "Finding files...";
            case ANALYSING -> "Analysing files...";
            case SAVING -> "Saving the results...";
        });
        filesCount.setText(findingFiles ? Formats.number(progress.files())
                : Formats.number(progress.files()) + " of " + Formats.number(progress.total()));
        filesLabel.setText(findingFiles ? "Files examined" : "Files scanned");
        findingsCount.setText(Formats.number(progress.findings()));
        progressBar.setProgress(findingFiles || progress.total() == 0
                ? ProgressIndicator.INDETERMINATE_PROGRESS
                : (double) progress.files() / progress.total());
        if (progress.step() == ScanTask.Step.SAVING) {
            cancelButton.setDisable(true);
        }
    }

    private void showRunning(boolean running) {
        progressPanel.setVisible(running);
        folderField.setDisable(running);
        browseButton.setDisable(running);
        startButton.setDisable(running);
        optionsBox.setDisable(running);
        optionsPanel.setDisable(running);
    }

    private void showResult(ScanRunner.Outcome outcome) {
        ScanResult result = outcome.result();
        lastScan = outcome.saved();
        int files = lastScan.filesScanned();
        int total = lastScan.totalFindings();

        boolean complete = isComplete(result);
        resultTitle.setText(total > 0 ? Formats.count(total, "potential credential") + " found"
                + (complete ? "" : ", but the scan is incomplete")
                : complete ? "No potential credentials found"
                : files > 0 ? "Incomplete: nothing found in the files that were scanned"
                : result.discovery().skipped().stream().anyMatch(path -> path.reason().leavesGap())
                        ? "Incomplete: no file could be scanned" : "No supported files found");
        resultSummary.setText(lastScan.projectName() + ": " + Formats.count(files, "file")
                + " scanned in " + Formats.duration(lastScan.duration()));

        resultSeverities.getChildren().clear();
        for (Map.Entry<Severity, Integer> entry : lastScan.findingsBySeverity().entrySet()) {
            Label count = new Label(Formats.number(entry.getValue()));
            count.getStyleClass().add("chart-value");
            HBox item = new HBox(8, SeverityStyle.createLabel(entry.getKey()), count);
            resultSeverities.getChildren().add(item);
        }
        resultTypes.setText(describeTypes(result.discovery().countByExtension()));
        resultIgnored.setText(Formats.count(result.ignoredCandidates(), "harmless value")
                + " dismissed, such as placeholders and references");
        resultSkipped.setText(describeSkipped(result.discovery().countBySkipReason()));
        resultChanges.setText(outcome.changes().map(NewScanController::describeChanges)
                .orElse("This is the first scan of this project."));
        compareButton.setDisable(outcome.changes().isEmpty());
        viewFindingsButton.setDisable(total == 0);
        resultPanel.setVisible(true);
    }

    /** Whether nothing that should have been scanned is missing. */
    private static boolean isComplete(ScanResult result) {
        return Coverage.of(result.discovery()).isComplete();
    }

    private static String describeTypes(Map<String, Integer> counts) {
        return counts.isEmpty() ? "No files of a supported type" : counts.entrySet().stream()
                .map(entry -> entry.getKey() + " (" + Formats.number(entry.getValue()) + ")")
                .collect(Collectors.joining(", ", "Scanned file types: ", ""));
    }

    private static String describeChanges(ScanComparison changes) {
        return "Since the previous scan: " + Arrays.stream(ScanChange.values())
                .map(change -> Formats.number(changes.count(change)) + " "
                        + change.displayName().toLowerCase(Locale.ROOT))
                .collect(Collectors.joining(", "));
    }

    /** Shows what was not scanned, so the user knows where a secret could still be hidden. */
    private static String describeSkipped(Map<SkipReason, Integer> counts) {
        if (counts.isEmpty()) {
            return "Nothing was skipped";
        }
        return "Not scanned: " + counts.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .map(entry -> entry.getKey().displayName().toLowerCase() + " ("
                        + Formats.number(entry.getValue()) + ")")
                .collect(Collectors.joining(", "));
    }
}
