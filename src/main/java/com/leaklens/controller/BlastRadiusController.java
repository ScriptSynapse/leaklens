package com.leaklens.controller;

import java.util.LinkedHashMap;
import java.util.Map;

import com.leaklens.model.BlastRadius;
import com.leaklens.model.CaseFile;
import com.leaklens.model.RiskFactor;
import com.leaklens.service.BlastRadiusService;

import javafx.fxml.FXML;
import javafx.scene.AccessibleRole;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.Tooltip;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.VBox;

/** Explains how far a credential spread inside its repository. */
class BlastRadiusController extends ForensicsScreen {

    private final BlastRadiusService service = new BlastRadiusService();
    private final Map<String, VBox> rows = new LinkedHashMap<>();
    private CaseFile shown;
    private String chosen = "";

    @FXML
    private Label scoreLabel;
    @FXML
    private Label levelLabel;
    @FXML
    private Label disclaimer;
    @FXML
    private Label oldLabel;
    @FXML
    private VBox factorList;
    @FXML
    private Label evidenceTitle;
    @FXML
    private ListView<String> evidenceList;

    BlastRadiusController(ForensicsContext context, Navigator navigator) {
        super(context, navigator, true);
    }

    @Override
    void setUp() {
        disclaimer.setText(BlastRadius.DISCLAIMER);
        Views.hideWhenEmpty(oldLabel);
        evidenceList.setPlaceholder(new Label("Nothing was found for this factor"));
        evidenceList.setCellFactory(list -> new EvidenceCell());
    }

    @Override
    void show(CaseFile file) {
        shown = file;
        BlastRadius radius = file.radius().orElseThrow();
        scoreLabel.setText(String.valueOf(radius.score()));
        levelLabel.setText(radius.level() + " spread");
        oldLabel.setText(file.stillFound() ? "" : "The newest investigation did not find this "
                + "credential. The score describes the last one that did.");
        rows.clear();
        for (RiskFactor factor : radius.factors()) {
            VBox row = FactorRows.create(factor);
            row.getStyleClass().add("factor-row");
            row.setFocusTraversable(true);
            row.setAccessibleRole(AccessibleRole.BUTTON);
            row.setAccessibleText(factor.name() + ", " + factor.points() + " of "
                    + factor.maximum() + " points");
            row.setOnMouseClicked(event -> choose(factor));
            row.setOnKeyPressed(event -> {
                if (event.getCode() == KeyCode.ENTER || event.getCode() == KeyCode.SPACE) {
                    choose(factor);
                    event.consume();
                }
            });
            rows.put(factor.name(), row);
        }
        factorList.getChildren().setAll(rows.values());
        choose(radius.factors().stream().filter(factor -> factor.name().equals(chosen))
                .findFirst().orElse(radius.factors().getFirst()));
    }

    private void choose(RiskFactor factor) {
        chosen = factor.name();
        rows.forEach((name, row) -> {
            row.getStyleClass().remove("factor-row-selected");
            if (name.equals(chosen)) {
                row.getStyleClass().add("factor-row-selected");
            }
        });
        evidenceTitle.setText("Evidence: " + factor.name());
        evidenceList.getItems().setAll(
                service.evidence(factor, shown.timeline().orElseThrow()));
    }

    /** Shows the whole text in a tooltip, because paths can be long. */
    private static final class EvidenceCell extends ListCell<String> {

        @Override
        protected void updateItem(String item, boolean empty) {
            super.updateItem(item, empty);
            setText(empty ? null : item);
            setTooltip(empty || item == null ? null : new Tooltip(item));
        }
    }
}
