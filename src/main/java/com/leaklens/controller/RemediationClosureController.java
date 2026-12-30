package com.leaklens.controller;

import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import com.leaklens.model.CaseEventKind;
import com.leaklens.model.CaseFile;
import com.leaklens.model.CaseProgress;
import com.leaklens.model.CaseState;
import com.leaklens.model.CheckResult;
import com.leaklens.model.ExposureCase;
import com.leaklens.service.ExposureCaseService;
import com.leaklens.util.Formats;

import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.Region;

/** Leads the user from a detected credential to a closed case. */
class RemediationClosureController extends ForensicsScreen {

    /** Steps the user can take, in display order. */
    private static final Map<CaseEventKind, String> STEPS = new LinkedHashMap<>();

    static {
        STEPS.put(CaseEventKind.INVESTIGATING, "Start investigating");
        STEPS.put(CaseEventKind.ROTATION_REQUESTED, "Request rotation");
        STEPS.put(CaseEventKind.ROTATION_ATTESTED, "I have rotated it");
        STEPS.put(CaseEventKind.CLOSED, "Close case");
        STEPS.put(CaseEventKind.REOPENED, "Reopen case");
        STEPS.put(CaseEventKind.ROTATION_WITHDRAWN, "Withdraw rotation");
        STEPS.put(CaseEventKind.DISMISSED, "Not a real credential");
    }

    private final ExposureCaseService cases;
    private final Background background;
    private final Notifications notifications;
    private final Map<CaseState, Label> chips = new EnumMap<>(CaseState.class);
    private NoteDrafts drafts;
    private ExposureCase shown;
    private boolean saving;

    @FXML
    private Label rotationLabel;
    @FXML
    private Label currentLabel;
    @FXML
    private Label historyLabel;
    @FXML
    private Label checkLabel;
    @FXML
    private FlowPane stateList;
    @FXML
    private Label nextLabel;
    @FXML
    private Label blockedLabel;
    @FXML
    private TextArea noteField;
    @FXML
    private FlowPane stepButtons;
    @FXML
    private Button againButton;
    @FXML
    private Label stepMessage;

    RemediationClosureController(ExposureCaseService cases, Background background,
            Notifications notifications, ForensicsContext context, Navigator navigator) {
        super(context, navigator, true);
        this.cases = cases;
        this.background = background;
        this.notifications = notifications;
    }

    @Override
    void setUp() {
        drafts = new NoteDrafts(noteField);
        Views.hideWhenEmpty(blockedLabel);
        Views.hideWhenEmpty(stepMessage);
        for (CaseState state : CaseState.values()) {
            Label chip = new Label(state.displayName());
            chip.getStyleClass().add("state-chip");
            chips.put(state, chip);
        }
        stateList.getChildren().setAll(chips.values());
    }

    @Override
    void show(CaseFile file) {
        if (shown != null && shown.id() != file.exposureCase().id()) {
            stepMessage.setText("");
        }
        shown = file.exposureCase();
        drafts.show(shown.id());
        CaseProgress progress = shown.progress();
        rotationLabel.setText(progress.rotationAttested() ? "Stated by you"
                : progress.rotation().isPresent() ? "Requested" : "Not stated");
        showResult(currentLabel, progress.current());
        showResult(historyLabel, progress.history());
        checkLabel.setText(shown.events().stream()
                .filter(event -> event.kind() == CaseEventKind.CHECKED)
                .reduce((first, second) -> second)
                .map(event -> "Latest change, " + Formats.dateTime(event.createdAt()) + ": "
                        + event.detail()).orElse("Not checked yet"));
        CaseState current = progress.state();
        chips.forEach((state, chip) -> {
            chip.getStyleClass().remove("state-chip-current");
            if (state == current) {
                chip.getStyleClass().add("state-chip-current");
            }
        });
        nextLabel.setText(progress.isOpen() ? current.nextStep()
                : progress.describe() + ". " + current.nextStep());
        blockedLabel.setText(progress.isOpen() ? progress.whatPreventsClosing()
                .map(reason -> "Before you can close the case: " + reason)
                .orElse(progress.needsReasonToClose()
                        ? "You can close the case. Type the reason why the history can stay as it "
                                + "is." : "You can close the case.") : "");
        againButton.setVisible(progress.isOpen());
        createButtons(progress);
    }

    /** Green only means verified. What the user stated never looks like proof. */
    private static void showResult(Label label, Optional<CheckResult> result) {
        label.setText(result.map(CheckResult::displayName).orElse("Not checked"));
        label.getStyleClass().removeAll("status-ok", "status-failed");
        if (result.isPresent() && result.get() != CheckResult.INCONCLUSIVE) {
            label.getStyleClass().add(
                    result.get() == CheckResult.ABSENT ? "status-ok" : "status-failed");
        }
    }

    private void createButtons(CaseProgress progress) {
        stepButtons.getChildren().clear();
        STEPS.forEach((step, text) -> {
            if (!progress.allows(step)) {
                return;
            }
            Button button = new Button(text);
            button.setId("step-" + step.name());
            button.setMinWidth(Region.USE_PREF_SIZE);
            button.setDisable(saving);
            if (stepButtons.getChildren().isEmpty()) {
                button.getStyleClass().add("primary");
            }
            button.setOnAction(event -> take(step));
            stepButtons.getChildren().add(button);
        });
    }

    private void take(CaseEventKind step) {
        ExposureCase item = shown;
        String text = noteField.getText();
        saving = true;
        stepMessage.setText("");
        createButtons(item.progress());
        background.run(() -> cases.takeStep(item.id(), step, text), after -> {
            saving = false;
            drafts.saved(item.id(), text);
            context().refresh();
        }, failure -> {
            saving = false;
            createButtons(shown.progress());
            if (shown.id() == item.id() && Views.isShown(noteField)) {
                stepMessage.setText(ErrorText.describe(failure));
            } else {
                notifications.show(Notifications.Kind.ERROR, item.number()
                        + " was not changed. " + ErrorText.describe(failure));
            }
        });
    }

    @FXML
    private void investigateAgain() {
        context().snapshot().exposures().ifPresent(exposures -> navigator().investigate(
                exposures.project().project().rootDirectory()));
    }

    boolean hasUnsavedChanges() {
        return drafts.hasUnsaved();
    }
}
