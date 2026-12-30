package com.leaklens.controller;

import com.leaklens.model.CaseFile;

import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.layout.VBox;

/** What the forensic screens about one credential have in common. */
abstract class ForensicsScreen implements Screen {

    private final ForensicsContext context;
    private final Navigator navigator;
    private final boolean withCredential;

    @FXML
    private VBox pickerBox;
    @FXML
    private Label message;
    @FXML
    private VBox emptyPanel;
    @FXML
    private Label emptyLabel;
    @FXML
    private Node contentPanel;

    /** @param withCredential whether the credential is chosen above the content */
    ForensicsScreen(ForensicsContext context, Navigator navigator, boolean withCredential) {
        this.context = context;
        this.navigator = navigator;
        this.withCredential = withCredential;
    }

    @FXML
    final void initialize() {
        Views.hideWhenEmpty(message);
        message.textProperty().bind(context.problemProperty());
        pickerBox.getChildren().add(new ExposurePicker(context, withCredential));
        setUp();
        context.snapshotProperty().addListener(observable -> update());
        update();
    }

    /** Prepares the controls once. */
    abstract void setUp();

    /** Shows a case. Called again with the same one after it has changed. */
    abstract void show(CaseFile file);

    ForensicsContext context() {
        return context;
    }

    Navigator navigator() {
        return navigator;
    }

    @Override
    public void refresh() {
        context.refresh();
    }

    @FXML
    final void openOverview() {
        navigator.openExposureOverview();
    }

    private void update() {
        ForensicsContext.Snapshot snapshot = context.snapshot();
        boolean found = snapshot.file().isPresent();
        contentPanel.setVisible(found);
        emptyPanel.setVisible(!found);
        emptyLabel.setText(snapshot.projects().isEmpty()
                ? "Investigate a Git repository first. Its credentials can then be examined here."
                : "The investigations of this project found no credentials.");
        snapshot.file().ifPresent(this::show);
    }
}
