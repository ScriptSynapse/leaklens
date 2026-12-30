package com.leaklens.controller;

import javafx.scene.control.Alert;
import javafx.scene.control.Alert.AlertType;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar.ButtonData;
import javafx.scene.control.ButtonType;
import javafx.scene.layout.Region;
import javafx.stage.Window;

/** Questions that need an answer before anything else can happen. */
final class Dialogs {

    private Dialogs() {
    }

    /**
     * Asks before something is lost.
     *
     * @param action what the confirming button does, such as "Delete scan"
     * @return true only if the user chose that button
     */
    static boolean confirm(Window owner, String question, String explanation, String action,
            String cancel) {
        ButtonType confirm = new ButtonType(action, ButtonData.OK_DONE);
        Alert alert = create(owner, question, explanation, confirm,
                new ButtonType(cancel, ButtonData.CANCEL_CLOSE));
        return alert.showAndWait().filter(confirm::equals).isPresent();
    }

    /** Builds the dialog without showing it, so that tests can check it. */
    static Alert create(Window owner, String question, String explanation, ButtonType confirm,
            ButtonType cancel) {
        Alert alert = new Alert(AlertType.NONE, explanation, confirm, cancel);
        alert.initOwner(owner);
        alert.setTitle("LEAKLENS");
        alert.setHeaderText(question);
        alert.getDialogPane().getStylesheets().setAll(owner.getScene().getStylesheets());
        alert.getDialogPane().setMinHeight(Region.USE_PREF_SIZE); // Never cuts off long text.
        // Pressing Enter without reading must not lose anything.
        Button confirmButton = (Button) alert.getDialogPane().lookupButton(confirm);
        confirmButton.setDefaultButton(false);
        confirmButton.getStyleClass().add("danger");
        ((Button) alert.getDialogPane().lookupButton(cancel)).setDefaultButton(true);
        return alert;
    }
}
