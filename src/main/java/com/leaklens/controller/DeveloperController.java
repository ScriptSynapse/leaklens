package com.leaklens.controller;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import com.leaklens.analysis.Fingerprinter;
import com.leaklens.controller.DeveloperRow.State;
import com.leaklens.exception.DatabaseException;
import com.leaklens.exception.SecretInNoteException;
import com.leaklens.git.GitText;
import com.leaklens.model.CheckResult;
import com.leaklens.model.Coverage;
import com.leaklens.model.Finding;
import com.leaklens.model.ProjectExposures;
import com.leaklens.model.SavedProject;
import com.leaklens.model.Severity;
import com.leaklens.output.BaselineUpdate;
import com.leaklens.project.Baseline;
import com.leaklens.project.CheckReport;
import com.leaklens.project.ConfigReader;
import com.leaklens.project.ProjectCheck;
import com.leaklens.project.ProjectConfig;
import com.leaklens.project.Suppression;
import com.leaklens.project.SuppressionText;
import com.leaklens.remediation.RemediationAdvisor;
import com.leaklens.scanner.DirectoryValidator;
import com.leaklens.scanner.PathExclusions;
import com.leaklens.service.ApplicationServices;
import com.leaklens.service.CleanFiles;
import com.leaklens.util.Formats;

import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.collections.transformation.SortedList;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.DirectoryChooser;

/**
 * Developer Mode: checks a project with its own configuration and baseline, exactly like the
 * command line, and shows what is new, old, resolved or suppressed.
 */
class DeveloperController implements Screen {

    private static final int SHUTDOWN_TIMEOUT_MS = 3000;
    /** More names would not help, and could fill the screen. */
    private static final int SHOWN_GAPS = 3;

    /**
     * A finished check.
     *
     * @param folder    real path of the project
     * @param exposures what is known about its Git history, if it was investigated
     */
    private record Result(Path folder, ProjectConfig config, CheckReport report,
            Optional<ProjectExposures> exposures) {
    }

    private final ApplicationServices services;
    private final ForensicsContext forensics;
    private final Background background;
    private final Navigator navigator;
    private final Questions questions;
    private final Notifications notifications;
    private final Consumer<Throwable> onUnexpected;
    private final RemediationAdvisor advisor = new RemediationAdvisor();
    private final ObservableList<DeveloperRow> rows = FXCollections.observableArrayList();
    private final FilteredList<DeveloperRow> filtered = new FilteredList<>(rows);
    private CheckTask<?> task;
    private Thread thread;
    private Result result;
    /** Only in memory. It makes "Check again" faster. */
    private Optional<CleanFiles> cleanFiles = CleanFiles.empty();

    @FXML
    private TextField folderField;
    @FXML
    private Button browseButton;
    @FXML
    private Button checkButton;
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
    private VBox emptyPanel;
    @FXML
    private VBox contentPanel;
    @FXML
    private Label newCount;
    @FXML
    private Label existingCount;
    @FXML
    private Label resolvedCount;
    @FXML
    private Label suppressedCount;
    @FXML
    private Label historyCount;
    @FXML
    private Label coverageLabel;
    @FXML
    private Label noticeLabel;
    @FXML
    private Label historyLabel;
    @FXML
    private ComboBox<Choice<Predicate<DeveloperRow>>> stateChoice;
    @FXML
    private TextField searchField;
    @FXML
    private Button investigateButton;
    @FXML
    private TableView<DeveloperRow> table;
    @FXML
    private VBox nothingSelected;
    @FXML
    private ScrollPane detailsPanel;
    @FXML
    private Label titleLabel;
    @FXML
    private Label locationLabel;
    @FXML
    private Button openButton;
    @FXML
    private Button folderButton;
    @FXML
    private Button forensicsButton;
    @FXML
    private GridPane facts;
    @FXML
    private VBox stepsPanel;
    @FXML
    private VBox stepList;
    @FXML
    private VBox suppressPanel;
    @FXML
    private TextField reasonField;
    @FXML
    private DatePicker expiryPicker;
    @FXML
    private VBox suppressedPanel;
    @FXML
    private Label suppressionLabel;
    @FXML
    private Button configButton;
    @FXML
    private Label actionMessage;

    /** @param onUnexpected is told about failures that are defects in LEAKLENS */
    DeveloperController(ApplicationServices services, ForensicsContext forensics,
            Background background, Navigator navigator, Questions questions,
            Notifications notifications, Consumer<Throwable> onUnexpected) {
        this.services = services;
        this.forensics = forensics;
        this.background = background;
        this.navigator = navigator;
        this.questions = questions;
        this.notifications = notifications;
        this.onUnexpected = onUnexpected;
    }

    @FXML
    private void initialize() {
        for (Label label : List.of(message, noticeLabel, actionMessage)) {
            Views.hideWhenEmpty(label);
        }
        for (var node : List.of(progressPanel, stepsPanel, suppressPanel, suppressedPanel,
                configButton)) {
            Views.collapseWhenHidden(node);
        }
        stateChoice.getItems().add(new Choice<>("All states", row -> true));
        for (State state : State.values()) {
            stateChoice.getItems().add(
                    new Choice<>(state.displayName(), row -> row.state() == state));
        }
        stateChoice.getItems().add(new Choice<>("In Git history", DeveloperRow::isInGitHistory));
        stateChoice.getSelectionModel().selectFirst();
        stateChoice.valueProperty().addListener(observable -> applyFilter());
        searchField.textProperty().addListener(observable -> applyFilter());
        setUpTable();
        showDetails(null);
    }

    private void setUpTable() {
        TableColumn<DeveloperRow, State> state = TableColumns.fixWidth(TableColumns.create(
                "State", 104, DeveloperRow::state, (cell, value) -> cell.setText(value.displayName())));
        TableColumn<DeveloperRow, Severity> severity = TableColumns.fixWidth(TableColumns.create(
                "Severity", 112, row -> row.severity().orElse(null),
                (cell, value) -> cell.setGraphic(SeverityStyle.createLabel(value))));
        TableColumn<DeveloperRow, String> location =
                TableColumns.text("Location", 220, DeveloperRow::location);
        location.setMinWidth(110);
        TableColumn<DeveloperRow, String> history = TableColumns.fixWidth(TableColumns.text(
                "Git history", 104, row -> row.history().map(DeveloperController::describe)
                        .orElse(row.finding().isPresent() ? "Unknown" : "")));
        TableColumn<DeveloperRow, String> id =
                TableColumns.fixWidth(TableColumns.text("ID", 138, DeveloperRow::id));
        id.visibleProperty().bind(table.widthProperty().greaterThan(720));
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_ALL_COLUMNS);
        table.getColumns().add(state);
        table.getColumns().add(severity);
        table.getColumns().add(location);
        table.getColumns().add(history);
        table.getColumns().add(id);
        SortedList<DeveloperRow> sorted = new SortedList<>(filtered);
        sorted.comparatorProperty().bind(table.comparatorProperty());
        table.setItems(sorted);
        table.getSelectionModel().selectedItemProperty().addListener(
                (observable, before, after) -> showDetails(after));
    }

    private static String describe(CheckResult history) {
        return switch (history) {
            case PRESENT -> "Yes";
            case ABSENT -> "Not found";
            case INCONCLUSIVE -> "Unknown";
        };
    }

    /** The project may have been investigated on another screen since the check. */
    @Override
    public void refresh() {
        Result shown = result;
        if (shown == null) {
            folderField.requestFocus();
            return;
        }
        background.run(() -> findExposures(shown.folder()), found -> {
            if (result == shown) {
                show(new Result(shown.folder(), shown.config(), shown.report(), found));
            }
        }, failure -> message.setText(ErrorText.describe(failure)));
    }

    @FXML
    private void chooseFolder() {
        DirectoryChooser chooser = new DirectoryChooser();
        chooser.setTitle("Choose a project folder to check");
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
    private void check() {
        if (isRunning()) {
            return;
        }
        String text = folderField.getText();
        Fingerprinter fingerprinter = services.fingerprinter();
        // Old results could be mistaken for the new ones, above all if this check fails.
        clear();
        Optional<CleanFiles> known = cleanFiles;
        start(new CheckTask<>(listener -> {
            Path folder = new DirectoryValidator().validate(text);
            ProjectConfig config = ConfigReader.read(folder);
            CheckReport report = new ProjectCheck(config.scanOptions(Optional.empty()),
                    PathExclusions.NONE, config, today(), fingerprinter)
                    .run(folder, listener, known);
            return new Result(folder, config, report, findExposures(folder));
        }, this::showProgress), checked -> {
            cleanFiles = known.map(CleanFiles::forNextScan);
            show(checked);
            int found = checked.report().findings().size();
            notifyIfHidden(checked.report().coverage().isComplete()
                    ? Notifications.Kind.SUCCESS : Notifications.Kind.ERROR,
                    checked.report().coverage().isComplete()
                            ? "Check finished: " + Formats.count(found, "new finding")
                            : "The check is incomplete: " + Formats.count(found, "new finding")
                                    + " so far");
        });
    }

    /** Runs the work on a thread of its own, because it can take minutes. */
    private <T> void start(CheckTask<T> work, Consumer<T> onSuccess) {
        message.setText("");
        showRunning(true);
        showProgress(new ScanTask.Progress(ScanTask.Step.FINDING_FILES, 0, 0, 0));
        task = work;
        work.setOnSucceeded(event -> {
            showRunning(false);
            onSuccess.accept(work.getValue());
        });
        work.setOnCancelled(event -> {
            showRunning(false);
            message.setText("The check was cancelled, so there is no result.");
        });
        work.setOnFailed(event -> {
            showRunning(false);
            Throwable failure = work.getException();
            message.setText(failure instanceof IOException ? "The baseline could not be saved.\n"
                    + "Make sure that you may write to this folder." : ErrorText.describe(failure));
            if (ErrorText.isUnexpected(failure)) {
                onUnexpected.accept(failure);
            } else {
                notifyIfHidden(Notifications.Kind.ERROR, "The check could not be completed.");
            }
        });
        thread = new Thread(work, "leaklens-check");
        thread.setDaemon(true);
        thread.start();
    }

    private void notifyIfHidden(Notifications.Kind kind, String text) {
        if (!Views.isShown(folderField)) {
            notifications.show(kind, text, "Show", navigator::openDeveloperMode);
        }
    }

    @FXML
    private void cancel() {
        task.cancel();
    }

    /** Not the same as isRunning of the task, which is still false for a moment. */
    boolean isRunning() {
        return task != null && !task.isDone();
    }

    void shutdown() {
        if (thread == null) {
            return;
        }
        task.cancel();
        try {
            thread.join(SHUTDOWN_TIMEOUT_MS); // It may just be saving a baseline.
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private Optional<ProjectExposures> findExposures(Path folder) throws DatabaseException {
        for (SavedProject project : services.cases().findInvestigatedProjects()) {
            if (project.project().rootDirectory().equals(folder)) {
                return services.cases().findExposures(project.id());
            }
        }
        return Optional.empty();
    }

    /** The same day as on the command line. */
    private static LocalDate today() {
        return LocalDate.now(ZoneOffset.UTC);
    }

    private void showRunning(boolean running) {
        progressPanel.setVisible(running);
        folderField.setDisable(running);
        browseButton.setDisable(running);
        checkButton.setDisable(running);
        contentPanel.setDisable(running);
        cancelButton.setDisable(!running);
    }

    private void showProgress(ScanTask.Progress progress) {
        boolean findingFiles = progress.step() == ScanTask.Step.FINDING_FILES;
        progressLabel.setText(findingFiles
                ? "Finding files: " + Formats.number(progress.files())
                : "Files: " + Formats.number(progress.files()) + " of "
                        + Formats.number(progress.total()));
        progressBar.setProgress(findingFiles || progress.total() == 0
                ? ProgressIndicator.INDETERMINATE_PROGRESS
                : (double) progress.files() / progress.total());
    }

    private void clear() {
        result = null;
        rows.clear();
        contentPanel.setVisible(false);
        emptyPanel.setVisible(true);
        checkButton.setText("Check");
    }

    private void show(Result checked) {
        String selected = Optional.ofNullable(table.getSelectionModel().getSelectedItem())
                .map(DeveloperRow::id).orElse("");
        result = checked;
        CheckReport report = checked.report();
        List<DeveloperRow> all = DeveloperRow.from(report,
                checked.exposures().map(ProjectExposures::cases).orElse(List.of()));
        rows.setAll(all);
        applyFilter();
        newCount.setText(count(all, State.NEW));
        existingCount.setText(count(all, State.EXISTING));
        resolvedCount.setText(count(all, State.RESOLVED));
        suppressedCount.setText(count(all, State.SUPPRESSED));
        historyCount.setText(checked.exposures().isEmpty() ? "-" : Formats.number(
                (int) all.stream().filter(DeveloperRow::isInGitHistory).count()));
        coverageLabel.setText(describe(report.coverage()));
        coverageLabel.getStyleClass().removeAll("status-ok", "status-failed");
        coverageLabel.getStyleClass().add(
                report.coverage().isComplete() ? "status-ok" : "status-failed");
        noticeLabel.setText(String.join("\n", report.config().notices()));
        historyLabel.setText(describeHistory(checked));
        investigateButton.setDisable(!Files.exists(checked.folder().resolve(".git")));
        checkButton.setText("Check again");
        emptyPanel.setVisible(false);
        contentPanel.setVisible(true);
        table.getItems().stream().filter(row -> row.id().equals(selected)).findFirst()
                .ifPresent(row -> table.getSelectionModel().select(row));
    }

    private static String count(List<DeveloperRow> all, State state) {
        return Formats.number((int) all.stream().filter(row -> row.state() == state).count());
    }

    private static String describe(Coverage coverage) {
        String examined = Formats.count(coverage.filesExamined(), "file") + " examined";
        String leftOut = coverage.leftOut().isEmpty() ? "" : " Left out: "
                + coverage.leftOut().entrySet().stream()
                        .map(entry -> entry.getKey().displayName().toLowerCase(Locale.ROOT) + " ("
                                + Formats.number(entry.getValue()) + ")")
                        .collect(Collectors.joining(", ")) + ".";
        if (coverage.isComplete()) {
            return "Complete: " + examined + "." + leftOut;
        }
        int missing = coverage.notExamined().size();
        String names = coverage.notExamined().stream().limit(SHOWN_GAPS)
                .map(path -> GitText.clean(path.relativePath()))
                .collect(Collectors.joining(", "));
        return missing == 0 ? "Incomplete: there was no file to examine." + leftOut
                : "Incomplete: " + examined + ", but credentials could be in what was not: " + names
                        + (missing > SHOWN_GAPS ? " and " + (missing - SHOWN_GAPS) + " more" : "")
                        + "." + leftOut;
    }

    private static String describeHistory(Result checked) {
        return checked.exposures().flatMap(ProjectExposures::latest)
                .map(saved -> "Git history as of the investigation on "
                        + Formats.dateTime(saved.investigation().finishedAt())
                        + ". Unknown means that it did not cover the finding.")
                .orElse(Files.exists(checked.folder().resolve(".git"))
                        ? "The Git history was not investigated yet."
                        : "This is not the top folder of a Git repository.");
    }

    private void applyFilter() {
        String search = searchField.getText().strip().toLowerCase(Locale.ROOT);
        Predicate<DeveloperRow> state = stateChoice.getValue().value();
        filtered.setPredicate(row -> state.test(row) && (row.location() + " " + row.rule() + " "
                + row.id()).toLowerCase(Locale.ROOT).contains(search));
        table.setPlaceholder(new Label(!rows.isEmpty() ? "Nothing matches this filter"
                : result != null && !result.report().coverage().isComplete()
                        ? "Nothing in the files that were examined"
                        : "No potential credentials found"));
    }

    private void showDetails(DeveloperRow row) {
        nothingSelected.setVisible(row == null);
        detailsPanel.setVisible(row != null);
        actionMessage.setText("");
        reasonField.clear();
        expiryPicker.setValue(null);
        if (row == null) {
            return;
        }
        Optional<Finding> finding = row.finding();
        titleLabel.setText(finding.map(found -> found.getType().displayName())
                .orElse(row.state().displayName()));
        locationLabel.setText(row.location());
        Map<String, String> values = new LinkedHashMap<>();
        values.put("State", describe(row));
        finding.ifPresent(found -> {
            values.put("Severity", row.severity().orElseThrow().displayName() + ", score "
                    + found.getRiskScore() + " of 100");
            values.put("Value", found.getMaskedPreview());
            values.put("Confidence", found.getConfidence() + "%");
            values.put("Same credential", describeOthers(found));
            values.put("Git history", row.history().map(DeveloperController::describe)
                    .orElse("Unknown"));
        });
        values.put("Rule", row.rule());
        values.put("ID", row.id());
        Views.fillFacts(facts, values);

        // A name that contains a credential was changed, so it does not lead to the file.
        openButton.setDisable(finding.isEmpty() || !isFile(row));
        folderButton.setDisable(openButton.isDisabled());
        forensicsButton.setDisable(row.item().isEmpty());
        stepList.getChildren().setAll(finding.map(found -> advisor.stepsFor(found.getType()))
                .orElse(List.of()).stream().map(DeveloperController::step).toList());
        stepsPanel.setVisible(finding.isPresent());
        Optional<Suppression> suppression = result.config().suppressions().stream()
                .filter(item -> item.findingId().equals(row.id())).findFirst();
        suppressPanel.setVisible(finding.isPresent() && suppression.isEmpty());
        suppressedPanel.setVisible(suppression.isPresent());
        suppression.ifPresent(item -> suppressionLabel.setText(describe(item, row.state())));
        configButton.setVisible(result.config().present());
    }

    private static Label step(String text) {
        Label label = new Label(text);
        label.setWrapText(true);
        return label;
    }

    private String describeOthers(Finding finding) {
        List<String> others = result.report().byCredential().get(finding.getFingerprint()).stream()
                .filter(other -> other != finding)
                .map(other -> GitText.clean(other.getRelativePath()) + ":" + other.getLineNumber())
                .toList();
        return others.isEmpty() ? "In no other place"
                : "Also in " + others.stream().limit(SHOWN_GAPS).collect(Collectors.joining(", "))
                        + (others.size() > SHOWN_GAPS ? " and " + Formats.count(
                                others.size() - SHOWN_GAPS, "other place") : "");
    }

    private static String describe(DeveloperRow row) {
        return switch (row.state()) {
            case NEW -> "New: not in the baseline";
            case EXISTING -> "Existing: it is in the baseline, but still exposed";
            case SUPPRESSED -> "Suppressed";
            case RESOLVED -> "Resolved: no longer in the examined files. Replace the credential "
                    + "if you have not done so yet";
            case NOT_CHECKED -> "Not checked: its file or rule is left out now, so it may still "
                    + "be there";
        };
    }

    private static String describe(Suppression suppression, State state) {
        String end = suppression.expires().map(day -> state == State.SUPPRESSED
                ? "It ends after " + day + "." : "It expired on " + day + ".")
                .orElse("It has no end.");
        return "Line " + suppression.line() + " of " + ProjectConfig.FILE + ". " + end
                + " To change that, edit the entry there and check again.";
    }

    private boolean isFile(DeveloperRow row) {
        try {
            TextEditor.find(result.folder(), row.finding().orElseThrow().getRelativePath());
            return true;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    @FXML
    private void openFile() {
        Finding finding = table.getSelectionModel().getSelectedItem().finding().orElseThrow();
        open(finding.getRelativePath(), finding.getLineNumber(), finding.getPlace().column());
    }

    @FXML
    private void openConfig() {
        Optional<Suppression> suppression = result.config().suppressions().stream()
                .filter(item -> item.findingId().equals(
                        table.getSelectionModel().getSelectedItem().id())).findFirst();
        open(ProjectConfig.FILE, suppression.map(Suppression::line).orElse(1), 1);
    }

    private void open(String path, int line, int column) {
        Path folder = result.folder();
        background.run(() -> TextEditor.open(folder, path, line, column), opened -> { },
                failure -> actionMessage.setText("The file could not be opened. It may have been "
                        + "moved or deleted since the check."));
    }

    @FXML
    private void showFolder() {
        Path folder = result.folder();
        String path = table.getSelectionModel().getSelectedItem().finding().orElseThrow()
                .getRelativePath();
        background.run(() -> ExternalFiles.open(TextEditor.find(folder, path).getParent()),
                opened -> { },
                failure -> actionMessage.setText("The folder could not be opened."));
    }

    @FXML
    private void openForensics() {
        table.getSelectionModel().getSelectedItem().item().ifPresent(item -> {
            forensics.chooseProject(item.projectId());
            forensics.chooseCase(item.id());
            navigator.openExposureReplay();
        });
    }

    @FXML
    private void investigate() {
        navigator.investigate(result.folder());
    }

    /** Only copies the entry. LEAKLENS does not change the configuration of a project. */
    @FXML
    private void copySuppression() {
        String reason = reasonField.getText();
        if (reason.isBlank()) {
            actionMessage.setText("Say why this is not a problem.");
            return;
        }
        try {
            services.checkText(reason, rows.stream().flatMap(row -> row.finding().stream())
                    .map(Finding::getFingerprint).collect(Collectors.toSet()));
        } catch (SecretInNoteException e) {
            actionMessage.setText(ErrorText.describe(e));
            return;
        }
        copy(SuppressionText.create(result.config(),
                table.getSelectionModel().getSelectedItem().id(), reason,
                Optional.ofNullable(expiryPicker.getValue())));
        actionMessage.setText("Copied. " + (!result.config().present()
                ? "Create the file " + ProjectConfig.FILE + " in the project folder and paste it there."
                : result.config().suppressions().isEmpty()
                        ? "Paste it at the end of " + ProjectConfig.FILE + "."
                        : "Paste it below the last suppression in " + ProjectConfig.FILE + ".")
                + " Then check again.");
    }

    @FXML
    private void updateBaseline() {
        Result shown = result;
        String name = GitText.clean(shown.config().baseline()
                .orElse(Baseline.DEFAULT_FILE));
        if (!questions.confirm("Update the baseline?", "LEAKLENS checks the project again and "
                + "writes all findings to " + name + " in the project folder. From then on, they "
                + "count as existing and not as new. The credentials are still exposed, so replace "
                + "them as soon as you can.", "Update baseline", "Cancel")) {
            return;
        }
        start(new CheckTask<>(listener -> {
            ProjectConfig config = ConfigReader.read(shown.folder());
            return new Saved(config,
                    BaselineUpdate.run(shown.folder(), config, today(), listener));
        }, this::showProgress), saved -> afterUpdate(shown, saved));
    }

    /** @param update what changed, or empty if the check was incomplete */
    private record Saved(ProjectConfig config, Optional<BaselineUpdate> update) {
    }

    private void afterUpdate(Result shown, Saved saved) {
        if (saved.update().isEmpty()) {
            message.setText("The check was incomplete, so the baseline was not changed.");
            return;
        }
        BaselineUpdate update = saved.update().get();
        String text = "The baseline now has " + Formats.count(update.findings(), "finding")
                + ". Added: " + update.added() + ", removed: " + update.removed() + ".";
        folderField.setText(shown.folder().toString());
        if (saved.config().baseline().isPresent()) {
            notifications.show(Notifications.Kind.SUCCESS, text);
            check();
            return;
        }
        copy((saved.config().present() ? "" : "version: 1\n") + "baseline: " + update.name() + "\n");
        message.setText(text + " It is not used yet. The text for " + ProjectConfig.FILE
                + " was copied: " + (saved.config().present() ? "add it to that file"
                : "create that file in the project folder with it") + ", then check again.");
    }

    private static void copy(String text) {
        ClipboardContent content = new ClipboardContent();
        content.putString(text);
        Clipboard.getSystemClipboard().setContent(content);
    }
}
