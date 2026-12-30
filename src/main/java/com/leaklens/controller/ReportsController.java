package com.leaklens.controller;

import java.io.File;
import java.nio.file.Path;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

import com.leaklens.model.ScanSummary;
import com.leaklens.reports.ReportFormat;
import com.leaklens.service.ApplicationServices;
import com.leaklens.util.Formats;

import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;

/** Saves a scan as a PDF or CSV file. */
class ReportsController implements Screen {

    private static final DateTimeFormatter FILE_DATE =
            DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmm", Locale.ROOT);

    private final ApplicationServices services;
    private final Background background;
    private final Notifications notifications;
    private Long selectedScanId;
    private Path savedReport;

    @FXML
    private ComboBox<Choice<ScanSummary>> scanChoice;
    @FXML
    private ComboBox<Choice<ReportFormat>> formatChoice;
    @FXML
    private CheckBox notesBox;
    @FXML
    private Label summary;
    @FXML
    private Label message;
    @FXML
    private Button saveButton;
    @FXML
    private VBox savedPanel;
    @FXML
    private Label savedLabel;

    ReportsController(ApplicationServices services, Background background,
            Notifications notifications) {
        this.services = services;
        this.background = background;
        this.notifications = notifications;
    }

    @FXML
    private void initialize() {
        Views.hideWhenEmpty(message);
        for (ReportFormat format : ReportFormat.values()) {
            formatChoice.getItems().add(new Choice<>(format.displayName(), format));
        }
        formatChoice.setValue(formatChoice.getItems().getFirst());
        saveButton.setDisable(true);
        scanChoice.valueProperty().addListener(observable -> showSummary());
    }

    /** Chooses what the next refresh will show. */
    void selectScan(ScanSummary scan) {
        selectedScanId = scan.id();
    }

    @Override
    public void refresh() {
        ScanSummary selected = ScanChoices.selected(scanChoice);
        if (selectedScanId == null && selected != null) {
            selectedScanId = selected.id();
        }
        background.run(() -> services.history().findRecentScans(ScanChoices.LIMIT),
                this::showScans, this::showError);
    }

    @FXML
    private void chooseFile() {
        ScanSummary scan = ScanChoices.selected(scanChoice);
        ReportFormat format = formatChoice.getValue().value();
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Save report");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(
                format.displayName() + " file", "*." + format.extension()));
        chooser.setInitialFileName(suggestName(scan, format));
        File folder = services.settings().current().reportFolder().toFile();
        if (folder.isDirectory()) {
            chooser.setInitialDirectory(folder);
        }
        File file = chooser.showSaveDialog(saveButton.getScene().getWindow());
        if (file != null) {
            save(file.toPath());
        }
    }

    /** Saves the selected scan to a file. */
    void save(Path file) {
        ScanSummary scan = ScanChoices.selected(scanChoice);
        ReportFormat format = formatChoice.getValue().value();
        boolean includeNotes = notesBox.isSelected();
        message.setText("");
        savedPanel.setVisible(false);
        saveButton.setDisable(true);
        background.run(() -> {
            services.reports().export(scan, format, includeNotes, file);
            return file;
        }, saved -> {
            saveButton.setDisable(false);
            savedReport = saved;
            savedLabel.setText("Saved to " + saved);
            savedPanel.setVisible(true);
            if (!Views.isShown(saveButton)) {
                notifications.show(Notifications.Kind.SUCCESS, "Report saved to " + saved,
                        "Open report", () -> openAndNotify(saved));
            }
        }, failure -> {
            saveButton.setDisable(false);
            showError(failure);
            if (!Views.isShown(saveButton)) {
                notifications.show(Notifications.Kind.ERROR, "The report was not saved. "
                        + ErrorText.describe(failure));
            }
        });
    }

    @FXML
    private void openReport() {
        open(savedReport);
    }

    @FXML
    private void openFolder() {
        open(savedReport.toAbsolutePath().getParent());
    }

    /** Opens a file with the program Windows uses for it. */
    private void open(Path path) {
        background.run(() -> ExternalFiles.open(path), opened -> message.setText(""),
                failure -> message.setText(describeNotOpened(path)));
    }

    /** Used while another screen is open, where a message on this one would not be seen. */
    private void openAndNotify(Path path) {
        background.run(() -> ExternalFiles.open(path), opened -> { }, failure ->
                notifications.show(Notifications.Kind.ERROR, describeNotOpened(path)));
    }

    private static String describeNotOpened(Path path) {
        return "Windows could not open " + path + ". Open it from File Explorer instead.";
    }

    static String suggestName(ScanSummary scan, ReportFormat format) {
        // A project on a drive root is named after the drive, such as "C:\".
        String project = scan.projectName().replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]+", "").strip();
        return "leaklens-" + (project.isEmpty() ? "report" : project) + "-"
                + FILE_DATE.format(scan.finishedAt().atZone(ZoneId.systemDefault()))
                + "." + format.extension();
    }

    private void showScans(List<ScanSummary> scans) {
        ScanChoices.fill(scanChoice, scans, selectedScanId);
        selectedScanId = null;
        showSummary();
    }

    private void showSummary() {
        ScanSummary scan = ScanChoices.selected(scanChoice);
        saveButton.setDisable(scan == null);
        savedPanel.setVisible(false);
        summary.setText(scan == null ? "Scan a project first. Its report can then be saved here."
                : Formats.count(scan.totalFindings(), "finding") + " in "
                        + Formats.count(scan.filesScanned(), "file"));
    }

    private void showError(Throwable failure) {
        message.setText(ErrorText.describe(failure));
    }
}
