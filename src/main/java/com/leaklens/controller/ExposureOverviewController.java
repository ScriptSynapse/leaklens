package com.leaklens.controller;

import java.io.File;
import java.nio.file.Path;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import com.leaklens.model.BlastRadius;
import com.leaklens.model.CaseProgress;
import com.leaklens.model.CheckResult;
import com.leaklens.model.ExposureCase;
import com.leaklens.model.HistoryGap;
import com.leaklens.model.Investigation;
import com.leaklens.model.ProjectExposures;
import com.leaklens.model.SavedInvestigation;
import com.leaklens.service.ApplicationServices;
import com.leaklens.util.Formats;

import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.DirectoryChooser;

/** Starts investigations, and lists the credentials that they found in a project. */
class ExposureOverviewController implements Screen {

    private static final int SHUTDOWN_TIMEOUT_MS = 3000;

    private final ApplicationServices services;
    private final ForensicsContext context;
    private final Navigator navigator;
    private final Notifications notifications;
    private final Consumer<Throwable> onUnexpected;
    private InvestigationTask task;
    private Thread thread;
    /** Showing the shared choice in the table must not count as a new choice. */
    private boolean updating;

    @FXML
    private TextField folderField;
    @FXML
    private Button browseButton;
    @FXML
    private Button startButton;
    @FXML
    private HBox progressPanel;
    @FXML
    private Label progressLabel;
    @FXML
    private ProgressBar progressBar;
    @FXML
    private Button cancelButton;
    @FXML
    private Label message;
    @FXML
    private Label problem;
    @FXML
    private VBox emptyPanel;
    @FXML
    private VBox contentPanel;
    @FXML
    private VBox pickerBox;
    @FXML
    private Label totalCount;
    @FXML
    private Label currentCount;
    @FXML
    private Label historyCount;
    @FXML
    private Label openCount;
    @FXML
    private Label closedCount;
    @FXML
    private Label scopeLabel;
    @FXML
    private Label gapsLabel;
    @FXML
    private TableView<ExposureCase> table;
    @FXML
    private Button replayButton;
    @FXML
    private Button caseButton;

    /** @param onUnexpected is told about failures that are defects in LEAKLENS */
    ExposureOverviewController(ApplicationServices services, ForensicsContext context,
            Navigator navigator, Notifications notifications, Consumer<Throwable> onUnexpected) {
        this.services = services;
        this.context = context;
        this.navigator = navigator;
        this.notifications = notifications;
        this.onUnexpected = onUnexpected;
    }

    @FXML
    private void initialize() {
        Views.hideWhenEmpty(message);
        Views.hideWhenEmpty(problem);
        Views.hideWhenEmpty(gapsLabel);
        Views.collapseWhenHidden(progressPanel);
        problem.textProperty().bind(context.problemProperty());
        pickerBox.getChildren().add(new ExposurePicker(context, false));
        setUpTable();
        context.snapshotProperty().addListener(observable -> update());
        update();
    }

    private void setUpTable() {
        table.getColumns().add(TableColumns.fixWidth(
                TableColumns.text("Case", 92, ExposureCase::number)));
        TableColumn<ExposureCase, String> type = TableColumns.text("Credential", 140,
                item -> item.type().displayName());
        type.setMinWidth(90);
        table.getColumns().add(type);
        table.getColumns().add(TableColumns.fixWidth(TableColumns.text("ID", 82,
                item -> item.fingerprint().substring(0, 8))));
        table.getColumns().add(TableColumns.fixWidth(TableColumns.text("Current files", 112,
                item -> item.progress().current().map(CheckResult::displayName).orElse("-"))));
        table.getColumns().add(TableColumns.fixWidth(TableColumns.text("Git history", 112,
                item -> item.progress().history().map(CheckResult::displayName).orElse("-"))));
        TableColumn<ExposureCase, Integer> radius = TableColumns.fixWidth(TableColumns.number(
                "Blast radius", 102, item -> context.snapshot().exposures()
                        .map(found -> found.radii().get(item.id())).map(BlastRadius::score)
                        .orElse(null)));
        radius.setSortType(TableColumn.SortType.DESCENDING);
        table.getColumns().add(radius);
        TableColumn<ExposureCase, String> state = TableColumns.text("State", 180,
                item -> item.progress().describe());
        state.setMinWidth(110);
        table.getColumns().add(state);
        table.getSortOrder().add(radius);
        table.getSelectionModel().selectedItemProperty().addListener(
                (observable, before, item) -> {
            if (!updating && item != null) {
                context.chooseCase(item.id());
            }
        });
        TableColumns.setOnOpen(table, this::openReplay);
        replayButton.disableProperty().bind(
                table.getSelectionModel().selectedItemProperty().isNull());
        caseButton.disableProperty().bind(replayButton.disableProperty());
    }

    @Override
    public void refresh() {
        context.refresh();
    }

    @FXML
    private void chooseFolder() {
        DirectoryChooser chooser = new DirectoryChooser();
        chooser.setTitle("Choose the top folder of a Git repository");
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

    /** Investigates a project again. Does nothing if an investigation is already running. */
    void investigate(Path folder) {
        if (!isInvestigating()) {
            folderField.setText(folder.toString());
            start();
        }
    }

    @FXML
    private void start() {
        if (isInvestigating()) {
            return;
        }
        message.setText("");
        showRunning(true);
        InvestigationTask started = new InvestigationTask(
                services.timelines(services.settings().current().scanOptions()),
                folderField.getText(), this::showProgress);
        task = started;
        started.setOnSucceeded(event -> showFinished(started.getValue()));
        started.setOnCancelled(event -> {
            showRunning(false);
            message.setText("The investigation was cancelled. Nothing was saved.");
        });
        started.setOnFailed(event -> {
            showRunning(false);
            Throwable failure = started.getException();
            message.setText(ErrorText.describe(failure));
            if (ErrorText.isUnexpected(failure)) {
                onUnexpected.accept(failure);
            } else if (!Views.isShown(folderField)) {
                notifications.show(Notifications.Kind.ERROR,
                        "The investigation could not be completed.", "Show why",
                        navigator::openExposureOverview);
            }
        });
        thread = new Thread(started, "leaklens-investigation");
        thread.setDaemon(true);
        thread.start();
    }

    private void showFinished(SavedInvestigation saved) {
        showRunning(false);
        Investigation investigation = saved.investigation();
        context.showProject(investigation.project().rootDirectory());
        if (!Views.isShown(folderField)) {
            notifications.show(Notifications.Kind.SUCCESS, "Investigation of "
                    + investigation.project().name() + " finished: "
                    + Formats.count(investigation.timelines().size(), "credential") + " found",
                    "View results", navigator::openExposureOverview);
        }
    }

    @FXML
    private void cancel() {
        task.cancel();
    }

    @FXML
    private void openReplay() {
        if (table.getSelectionModel().getSelectedItem() != null) {
            navigator.openExposureReplay();
        }
    }

    @FXML
    private void openCase() {
        navigator.openCasebook();
    }

    boolean isInvestigating() {
        return task != null && !task.isDone();
    }

    void shutdown() {
        if (thread == null) {
            return;
        }
        task.cancel();
        try {
            // Git has to be stopped and its temporary folder removed.
            thread.join(SHUTDOWN_TIMEOUT_MS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void showRunning(boolean running) {
        progressPanel.setVisible(running);
        cancelButton.setDisable(false);
        folderField.setDisable(running);
        browseButton.setDisable(running);
        startButton.setDisable(running);
    }

    private void showProgress(InvestigationTask.Progress progress) {
        progressLabel.setText(progress.text());
        progressBar.setProgress(progress.share());
        if (progress.last()) {
            cancelButton.setDisable(true);
        }
    }

    private void update() {
        ForensicsContext.Snapshot snapshot = context.snapshot();
        contentPanel.setVisible(snapshot.exposures().isPresent());
        emptyPanel.setVisible(snapshot.exposures().isEmpty());
        if (snapshot.exposures().isEmpty()) {
            return;
        }
        ProjectExposures exposures = snapshot.exposures().get();
        Optional<CheckResult> present = Optional.of(CheckResult.PRESENT);
        totalCount.setText(Formats.number(exposures.cases().size()));
        currentCount.setText(Formats.number(
                exposures.count(progress -> progress.current().equals(present))));
        historyCount.setText(Formats.number(
                exposures.count(progress -> progress.history().equals(present))));
        long open = exposures.count(CaseProgress::isOpen);
        openCount.setText(Formats.number(open));
        closedCount.setText(Formats.number(exposures.cases().size() - open));
        exposures.latest().map(SavedInvestigation::investigation).ifPresent(this::showScope);
        if (folderField.getText().isBlank()) {
            folderField.setText(exposures.project().project().rootDirectory().toString());
        }

        updating = true;
        table.getItems().setAll(exposures.cases());
        table.sort();
        table.getSelectionModel().clearSelection();
        snapshot.file().ifPresent(file -> table.getItems().stream()
                .filter(item -> item.id() == file.exposureCase().id()).findFirst()
                .ifPresent(item -> table.getSelectionModel().select(item)));
        updating = false;
    }

    private void showScope(Investigation investigation) {
        scopeLabel.setText("Investigated on " + Formats.dateTime(investigation.finishedAt()) + ": "
                + Formats.count(investigation.commits(), "commit") + ", "
                + Formats.count(investigation.versions(), "file version")
                + (investigation.headBranch().isEmpty() ? ""
                        : ", branch " + investigation.headBranch()));
        gapsLabel.setText(investigation.complete() ? ""
                : investigation.gaps().keySet().stream().map(HistoryGap::description)
                        .collect(Collectors.joining(". ", "Not everything was examined, so "
                                + "nothing found there does not mean it is clean. ", ".")));
    }
}
