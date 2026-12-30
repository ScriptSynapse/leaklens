package com.leaklens.controller;

import java.io.File;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;

import com.leaklens.model.CaseEvent;
import com.leaklens.model.CaseEventKind;
import com.leaklens.model.CaseFile;
import com.leaklens.model.ExposureCase;
import com.leaklens.reports.CaseReportData;
import com.leaklens.reports.ReportFormat;
import com.leaklens.service.ApplicationServices;
import com.leaklens.util.Formats;

import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;

/** Lists all cases of a project, with everything known about each one. */
class CasebookController extends ForensicsScreen {

    private final ApplicationServices services;
    private final Background background;
    private final Notifications notifications;
    private NoteDrafts drafts;
    private ExposureCase shown;
    private Path savedReport;
    private boolean updating;

    @FXML
    private TableView<ExposureCase> table;
    @FXML
    private ScrollPane details;
    @FXML
    private Label titleLabel;
    @FXML
    private Label stateLabel;
    @FXML
    private GridPane facts;
    @FXML
    private VBox eventList;
    @FXML
    private TextArea noteField;
    @FXML
    private Button addButton;
    @FXML
    private Label noteMessage;
    @FXML
    private ComboBox<Choice<ReportFormat>> formatChoice;
    @FXML
    private CheckBox notesBox;
    @FXML
    private CheckBox authorsBox;
    @FXML
    private Button exportButton;
    @FXML
    private Label exportMessage;
    @FXML
    private Button openReportButton;

    CasebookController(ApplicationServices services, Background background,
            Notifications notifications, ForensicsContext context, Navigator navigator) {
        super(context, navigator, false);
        this.services = services;
        this.background = background;
        this.notifications = notifications;
    }

    @Override
    void setUp() {
        drafts = new NoteDrafts(noteField);
        Views.hideWhenEmpty(noteMessage);
        Views.hideWhenEmpty(exportMessage);
        Views.collapseWhenHidden(openReportButton);
        openReportButton.setVisible(false);
        for (ReportFormat format : ReportFormat.values()) {
            formatChoice.getItems().add(new Choice<>(format.displayName(), format));
        }
        formatChoice.setValue(formatChoice.getItems().getFirst());
        noteField.textProperty().addListener(observable -> updateAddButton());
        updateAddButton();

        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_ALL_COLUMNS);
        table.getColumns().add(TableColumns.fixWidth(
                TableColumns.text("Case", 92, ExposureCase::number)));
        table.getColumns().add(TableColumns.text("Credential", 130,
                item -> item.type().displayName()));
        table.getColumns().add(TableColumns.text("State", 170, item -> item.progress().describe()));
        TableColumn<ExposureCase, Instant> changed =
                TableColumns.time("Last change", ExposureCase::changedAt);
        // In a narrow window the details still show it.
        changed.visibleProperty().bind(table.widthProperty().greaterThan(480));
        table.getColumns().add(changed);
        table.getSelectionModel().selectedItemProperty().addListener(
                (observable, before, item) -> {
            if (!updating && item != null) {
                context().chooseCase(item.id());
            }
        });
    }

    @Override
    void show(CaseFile file) {
        ExposureCase item = file.exposureCase();
        updating = true;
        table.getItems().setAll(context().snapshot().exposures().orElseThrow().cases());
        table.sort();
        table.getSelectionModel().clearSelection();
        table.getItems().stream().filter(row -> row.id() == item.id()).findFirst()
                .ifPresent(row -> table.getSelectionModel().select(row));
        updating = false;

        if (shown == null || shown.id() != item.id()) {
            details.setVvalue(0);
            noteMessage.setText("");
            exportMessage.setText("");
            openReportButton.setVisible(false);
        }
        shown = item;
        drafts.show(item.id());
        titleLabel.setText(item.number() + ": " + item.type().displayName());
        stateLabel.setText(item.progress().describe());
        Map<String, String> described = CaseReportData.describe(file);
        described.remove("Case");
        described.remove("Credential");
        described.remove("State");
        Views.fillFacts(facts, described);
        eventList.getChildren().setAll(item.events().reversed().stream()
                .map(CasebookController::createEventRow).toList());
    }

    private static VBox createEventRow(CaseEvent event) {
        Label kind = new Label(event.kind().displayName());
        kind.setWrapText(true);
        kind.getStyleClass().add("details-heading");
        Label source = new Label(Formats.dateTime(event.createdAt()) + ", "
                + (event.byUser() ? "stated by you" : "recorded by LEAKLENS"));
        source.setWrapText(true);
        source.getStyleClass().add("muted");
        VBox row = new VBox(2, kind, source);
        if (!event.detail().isEmpty()) {
            Label detail = new Label(event.detail());
            detail.setWrapText(true);
            row.getChildren().add(detail);
        }
        return row;
    }

    private void updateAddButton() {
        addButton.setDisable(noteField.getText().isBlank());
    }

    @FXML
    private void addNote() {
        ExposureCase item = shown;
        String text = noteField.getText();
        addButton.setDisable(true);
        noteMessage.setText("");
        background.run(() -> services.cases().takeStep(item.id(), CaseEventKind.NOTE, text),
                after -> {
            drafts.saved(item.id(), text);
            updateAddButton();
            context().refresh();
        }, failure -> {
            updateAddButton();
            if (shown.id() == item.id() && Views.isShown(noteField)) {
                noteMessage.setText(ErrorText.describe(failure));
            } else {
                notifications.show(Notifications.Kind.ERROR, "The note for " + item.number()
                        + " was not saved. " + ErrorText.describe(failure));
            }
        });
    }

    @FXML
    private void chooseFile() {
        ReportFormat format = formatChoice.getValue().value();
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Save case report");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(
                format.displayName() + " file", "*." + format.extension()));
        chooser.setInitialFileName("leaklens-" + shown.number().toLowerCase(Locale.ROOT) + "."
                + format.extension());
        File folder = services.settings().current().reportFolder().toFile();
        if (folder.isDirectory()) {
            chooser.setInitialDirectory(folder);
        }
        File file = chooser.showSaveDialog(exportButton.getScene().getWindow());
        if (file != null) {
            export(file.toPath());
        }
    }

    /** Saves the report of the case that is shown. */
    void export(Path file) {
        ExposureCase item = shown;
        ReportFormat format = formatChoice.getValue().value();
        boolean notes = notesBox.isSelected();
        boolean authors = authorsBox.isSelected();
        exportButton.setDisable(true);
        openReportButton.setVisible(false);
        exportMessage.setText("");
        background.run(() -> {
            services.reports().exportCase(item.id(), format, notes, authors, file);
            return file;
        }, saved -> {
            exportButton.setDisable(false);
            if (shown.id() == item.id() && Views.isShown(exportButton)) {
                savedReport = saved;
                exportMessage.setText("Saved to " + saved);
                openReportButton.setVisible(true);
            } else {
                notifications.show(Notifications.Kind.SUCCESS,
                        "Report of " + item.number() + " saved to " + saved);
            }
        }, failure -> {
            exportButton.setDisable(false);
            if (shown.id() == item.id() && Views.isShown(exportButton)) {
                exportMessage.setText(ErrorText.describe(failure));
            } else {
                notifications.show(Notifications.Kind.ERROR, "The report of " + item.number()
                        + " was not saved. " + ErrorText.describe(failure));
            }
        });
    }

    @FXML
    private void openReport() {
        Path report = savedReport;
        background.run(() -> ExternalFiles.open(report), opened -> { }, failure ->
                exportMessage.setText("Windows could not open " + report
                        + ". Open it from File Explorer instead."));
    }

    @FXML
    private void openClosure() {
        navigator().openClosure();
    }

    boolean hasUnsavedChanges() {
        return drafts.hasUnsaved();
    }
}
