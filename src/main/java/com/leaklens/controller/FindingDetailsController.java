package com.leaklens.controller;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import com.leaklens.model.Finding;
import com.leaklens.model.FindingKey;
import com.leaklens.model.FindingStatus;
import com.leaklens.model.RiskFactor;
import com.leaklens.model.ScannedFinding;
import com.leaklens.remediation.RemediationAdvisor;
import com.leaklens.service.HistoryService;
import com.leaklens.util.Formats;

import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextArea;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/** Explains one finding, recommends what to do, and records the user's decision. */
class FindingDetailsController {

    /** Identifies what a decision applies to. */
    private record DecisionKey(long projectId, String fingerprint, String relativePath) {

        static DecisionKey of(ScannedFinding item) {
            return new DecisionKey(item.scan().projectId(), item.finding().getFingerprint(),
                    item.finding().getRelativePath());
        }
    }

    /** Changes the user has made but not saved. */
    private record Draft(FindingStatus status, String note) {
    }

    private final HistoryService history;
    private final Background background;
    private final Notifications notifications;
    private final Consumer<ScannedFinding> onSaved;
    private final RemediationAdvisor advisor = new RemediationAdvisor();
    /** Keeps unsaved changes when the user looks at another finding and then returns. */
    private final Map<DecisionKey, Draft> drafts = new HashMap<>();
    private ScannedFinding shown;
    private DecisionKey lastSaved;

    @FXML
    private VBox emptyPanel;
    @FXML
    private ScrollPane detailsPanel;
    @FXML
    private Label typeLabel;
    @FXML
    private Label locationLabel;
    @FXML
    private Label scanLabel;
    @FXML
    private Label timelineLabel;
    @FXML
    private Label previewLabel;
    @FXML
    private Label confidenceLabel;
    @FXML
    private Label idLabel;
    @FXML
    private Label scoreLabel;
    @FXML
    private HBox severityBox;
    @FXML
    private VBox factorList;
    @FXML
    private VBox stepList;
    @FXML
    private ComboBox<Choice<FindingStatus>> statusChoice;
    @FXML
    private TextArea noteField;
    @FXML
    private Button saveButton;
    @FXML
    private Label saveMessage;

    /** @param onSaved called on the JavaFX thread after a decision is saved */
    FindingDetailsController(HistoryService history, Background background,
            Notifications notifications, Consumer<ScannedFinding> onSaved) {
        this.notifications = notifications;
        this.history = history;
        this.background = background;
        this.onSaved = onSaved;
    }

    @FXML
    private void initialize() {
        Views.hideWhenEmpty(timelineLabel);
        for (FindingStatus status : FindingStatus.values()) {
            statusChoice.getItems().add(choiceOf(status));
        }
        statusChoice.valueProperty().addListener(observable -> updateSaveButton());
        noteField.textProperty().addListener(observable -> updateSaveButton());
    }

    /** Shows a finding, or a hint if none is selected. */
    void show(ScannedFinding item) {
        show(item, "");
    }

    /** @param timeline what is known about the finding from other scans, or empty text */
    void show(ScannedFinding item, String timeline) {
        keepDraft();
        shown = null; // Stops the fields below from being compared with the previous finding.
        emptyPanel.setVisible(item == null);
        detailsPanel.setVisible(item != null);
        if (item == null) {
            return;
        }
        Finding finding = item.finding();
        typeLabel.setText(finding.getType().displayName());
        locationLabel.setText(finding.getRelativePath() + ", line " + finding.getLineNumber());
        scanLabel.setText(item.scan().projectName() + ", scanned "
                + Formats.dateTime(item.scan().finishedAt()));
        timelineLabel.setText(timeline);
        previewLabel.setText(finding.getMaskedPreview().isEmpty()
                ? "No preview, because version 1 found this" : finding.getMaskedPreview());
        confidenceLabel.setText(finding.getConfidence() + "%");
        idLabel.setText(FindingKey.of(finding).reference());
        scoreLabel.setText(String.valueOf(finding.getRiskScore()));
        severityBox.getChildren().setAll(List.of(SeverityStyle.createLabel(finding.getSeverity())));
        factorList.getChildren().setAll(
                finding.getRisk().factors().stream().map(this::createFactorRow).toList());
        List<String> steps = advisor.stepsFor(finding.getType());
        stepList.getChildren().clear();
        for (int i = 0; i < steps.size(); i++) {
            stepList.getChildren().add(createStepRow(i + 1, steps.get(i)));
        }

        Draft draft = drafts.getOrDefault(DecisionKey.of(item),
                new Draft(finding.getStatus(), finding.getRemediationNote()));
        statusChoice.setValue(choiceOf(draft.status()));
        noteField.setText(draft.note());
        detailsPanel.setVvalue(0);
        shown = item;
        updateSaveButton();
        if (DecisionKey.of(item).equals(lastSaved) && !hasChanges()) {
            saveMessage.setText("Saved"); // The list was reloaded because of the save.
        } else {
            lastSaved = null;
        }
    }

    @FXML
    private void save() {
        ScannedFinding item = shown;
        FindingStatus status = statusChoice.getValue().value();
        String note = noteField.getText();
        saveButton.setDisable(true);
        saveMessage.setText("Saving...");
        background.run(() -> {
            history.updateFinding(item.scan().projectId(), item.finding(), status, note);
            return item;
        }, saved -> {
            drafts.remove(DecisionKey.of(saved));
            lastSaved = DecisionKey.of(saved);
            onSaved.accept(saved);
            if (shown == saved) {
                updateSaveButton();
                saveMessage.setText(hasChanges() ? "Unsaved changes" : "Saved");
            }
        }, failure -> {
            updateSaveButton();
            if (shown == item) {
                saveMessage.setText(ErrorText.describe(failure));
            } else {
                // The message must not appear below a different finding.
                notifications.show(Notifications.Kind.ERROR, "Your decision about "
                        + TableColumns.location(item.finding()) + " was not saved. "
                        + ErrorText.describe(failure));
            }
        });
    }

    /** Confirms a decision that made its finding disappear from the list. */
    void notifyHidden(ScannedFinding saved) {
        notifications.show(Notifications.Kind.SUCCESS, saved.finding().getType().displayName()
                + " in " + saved.finding().getRelativePath() + " set to "
                + saved.finding().getStatus().displayName());
    }

    /** Whether any finding, not only the one shown, has changes that are not saved. */
    boolean hasUnsavedChanges() {
        keepDraft();
        return !drafts.isEmpty();
    }

    private void keepDraft() {
        if (shown == null) {
            return;
        }
        if (hasChanges()) {
            drafts.put(DecisionKey.of(shown),
                    new Draft(statusChoice.getValue().value(), noteField.getText()));
        } else {
            drafts.remove(DecisionKey.of(shown));
        }
    }

    private boolean hasChanges() {
        return statusChoice.getValue().value() != shown.finding().getStatus()
                || !noteField.getText().strip().equals(shown.finding().getRemediationNote());
    }

    private void updateSaveButton() {
        if (shown != null) {
            saveButton.setDisable(!hasChanges());
            saveMessage.setText(hasChanges() ? "Unsaved changes" : "");
        }
    }

    private VBox createFactorRow(RiskFactor factor) {
        Label name = new Label(factor.name());
        name.setWrapText(true);
        name.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(name, Priority.ALWAYS);
        Label points = new Label(factor.points() + " / " + factor.maximum());
        points.getStyleClass().add("factor-points");
        points.setMinWidth(Region.USE_PREF_SIZE);
        ProgressBar bar = new ProgressBar((double) factor.points() / factor.maximum());
        bar.getStyleClass().add("factor-bar");
        bar.setMaxWidth(Double.MAX_VALUE);
        Label explanation = new Label(capitalise(factor.explanation()));
        explanation.getStyleClass().add("muted");
        explanation.setWrapText(true);
        return new VBox(4, new HBox(8, name, points), bar, explanation);
    }

    private static String capitalise(String text) {
        return text.isEmpty() ? text : Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    private static HBox createStepRow(int number, String step) {
        Label numberLabel = new Label(number + ".");
        numberLabel.getStyleClass().add("step-number");
        numberLabel.setMinWidth(22);
        Label text = new Label(step);
        text.setWrapText(true);
        return new HBox(numberLabel, text);
    }

    private static Choice<FindingStatus> choiceOf(FindingStatus status) {
        return new Choice<>(status.displayName(), status);
    }
}
