package com.leaklens.controller;

import java.util.List;

import com.leaklens.config.Theme;

import javafx.event.ActionEvent;
import javafx.scene.control.Alert;
import javafx.scene.control.Alert.AlertType;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar.ButtonData;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.image.Image;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.stage.Window;

/** Messages and questions that need an answer before anything else can happen. */
public final class Dialogs {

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

    /** Tells the user something before the main window exists. */
    public static void inform(Theme theme, List<Image> icons, String heading,
            String explanation) {
        Alert alert = style(new Alert(AlertType.NONE, explanation, ButtonType.OK), heading,
                Appearance.stylesheets(theme));
        ((Stage) alert.getDialogPane().getScene().getWindow()).getIcons().setAll(icons);
        alert.showAndWait();
    }

    /** Builds a dialog with technical text that the user can copy, for example into an email. */
    static Alert createDetails(Window owner, String heading, String explanation, String details) {
        ButtonType copy = new ButtonType("Copy details", ButtonData.LEFT);
        Alert alert = style(new Alert(AlertType.NONE, "", copy, ButtonType.CLOSE), heading,
                owner.getScene().getStylesheets());
        alert.initOwner(owner);
        Label label = new Label(explanation);
        label.setWrapText(true);
        TextArea text = new TextArea(details);
        text.setId("details");
        text.setEditable(false);
        text.setPrefRowCount(10);
        VBox content = new VBox(10, label, text);
        content.getStyleClass().add("dialog-content");
        alert.getDialogPane().setContent(content);
        Button copyButton = (Button) alert.getDialogPane().lookupButton(copy);
        copyButton.addEventFilter(ActionEvent.ACTION, event -> {
            event.consume(); // Copying leaves the dialog open.
            ClipboardContent clipboard = new ClipboardContent();
            clipboard.putString(details);
            Clipboard.getSystemClipboard().setContent(clipboard);
            copyButton.setText("Copied");
        });
        return alert;
    }

    /** Builds the dialog without showing it, so that tests can check it. */
    static Alert create(Window owner, String question, String explanation, ButtonType confirm,
            ButtonType cancel) {
        Alert alert = new Alert(AlertType.NONE, explanation, confirm, cancel);
        alert.initOwner(owner);
        style(alert, question, owner.getScene().getStylesheets());
        // Pressing Enter without reading must not lose anything.
        Button confirmButton = (Button) alert.getDialogPane().lookupButton(confirm);
        confirmButton.setDefaultButton(false);
        confirmButton.getStyleClass().add("danger");
        ((Button) alert.getDialogPane().lookupButton(cancel)).setDefaultButton(true);
        return alert;
    }

    private static Alert style(Alert alert, String heading, List<String> stylesheets) {
        alert.setTitle("LEAKLENS");
        alert.setHeaderText(heading);
        alert.getDialogPane().getStylesheets().setAll(stylesheets);
        alert.getDialogPane().setMinHeight(Region.USE_PREF_SIZE); // Never cuts off long text.
        return alert;
    }
}
