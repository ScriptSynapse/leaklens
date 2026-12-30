package com.leaklens.controller;

import java.io.File;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;

import com.leaklens.config.AppInfo;
import com.leaklens.config.Settings;
import com.leaklens.config.Theme;
import com.leaklens.exception.SettingsException;
import com.leaklens.service.ApplicationServices;
import com.leaklens.service.DataFolder;

import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputControl;
import javafx.stage.DirectoryChooser;

/** Lets the user change the settings. */
class SettingsController implements Screen {

    private final ApplicationServices services;
    private final Background background;
    private final Questions questions;
    private final Notifications notifications;
    private final Consumer<Theme> onThemeChosen;
    /** The text of all fields when they were last loaded or saved. */
    private List<String> savedText;
    /** Whether the theme on the screen is being changed to one that is already saved. */
    private boolean showingSaved;

    @FXML
    private ComboBox<Choice<Theme>> themeChoice;
    @FXML
    private TextArea extensionsField;
    @FXML
    private TextArea foldersField;
    @FXML
    private TextField sizeField;
    @FXML
    private TextField reportFolderField;
    @FXML
    private Label databaseFile;
    @FXML
    private Label version;
    @FXML
    private Label runtime;
    @FXML
    private Label message;
    @FXML
    private Label status;
    @FXML
    private Button saveButton;

    /** @param onThemeChosen shows a theme at once */
    SettingsController(ApplicationServices services, Background background, Questions questions,
            Notifications notifications, Consumer<Theme> onThemeChosen) {
        this.services = services;
        this.background = background;
        this.questions = questions;
        this.notifications = notifications;
        this.onThemeChosen = onThemeChosen;
    }

    @FXML
    private void initialize() {
        Views.hideWhenEmpty(message);
        for (Theme theme : Theme.values()) {
            themeChoice.getItems().add(choiceOf(theme));
        }
        themeChoice.setValue(choiceOf(services.settings().current().theme()));
        themeChoice.valueProperty().addListener((observable, before, after) ->
                changeTheme(after.value()));
        fill(services.settings().current());
        savedText = currentText();
        databaseFile.setText(new DataFolder(services.dataFolder()).database().toString());
        version.setText(AppInfo.version());
        runtime.setText("Java " + System.getProperty("java.version") + ", JavaFX "
                + System.getProperty("javafx.runtime.version"));
        services.settings().problem().ifPresent(message::setText);
        for (TextInputControl field : fields()) {
            field.textProperty().addListener(observable -> showChanges());
        }
        // After a problem, the defaults on the screen can be saved as they are.
        saveButton.setDisable(services.settings().problem().isEmpty());
    }

    /** Text that is not saved yet stays in the fields. */
    @Override
    public void refresh() {
        extensionsField.requestFocus();
    }

    @FXML
    private void save() {
        Settings settings;
        try {
            settings = Settings.parse(extensionsField.getText(), foldersField.getText(),
                    sizeField.getText(), reportFolderField.getText(),
                    themeChoice.getValue().value());
        } catch (SettingsException e) {
            message.setText(ErrorText.describe(e));
            return;
        }
        message.setText("");
        saveButton.setDisable(true);
        background.run(() -> {
            services.settings().save(settings);
            return settings;
        }, saved -> {
            fill(saved); // Shows how the text was understood, for example without duplicates.
            savedText = currentText();
            showChanges();
            status.setText("Saved. New scans use these settings.");
        }, failure -> {
            saveButton.setDisable(false);
            message.setText(ErrorText.describe(failure));
        });
    }

    /** A theme is saved at once, without the text fields, because its effect is visible at once. */
    private void changeTheme(Theme theme) {
        if (showingSaved) {
            return;
        }
        onThemeChosen.accept(theme);
        background.run(() -> {
            services.settings().save(services.settings().current().withTheme(theme));
            return theme;
        }, saved -> { }, failure -> message.setText(ErrorText.describe(failure)));
    }

    /** Saves at once, because the user has already confirmed it. */
    @FXML
    private void reset() {
        if (!questions.confirm("Reset all settings?", "The theme, file types, skipped folders, "
                + "largest file size and report folder return to their original values. Your scan "
                + "history is not affected.", "Reset settings", "Keep")) {
            return;
        }
        Settings defaults = Settings.defaults();
        message.setText("");
        background.run(() -> {
            services.settings().save(defaults);
            return defaults;
        }, saved -> {
            fill(saved);
            savedText = currentText();
            showChanges();
            showingSaved = true;
            themeChoice.setValue(choiceOf(saved.theme()));
            showingSaved = false;
            onThemeChosen.accept(saved.theme());
            notifications.show(Notifications.Kind.SUCCESS, "Settings reset");
        }, failure -> message.setText(ErrorText.describe(failure)));
    }

    @FXML
    private void chooseReportFolder() {
        DirectoryChooser chooser = new DirectoryChooser();
        chooser.setTitle("Choose a folder for reports");
        File current = new File(reportFolderField.getText().strip());
        if (current.isDirectory()) {
            chooser.setInitialDirectory(current);
        }
        File chosen = chooser.showDialog(reportFolderField.getScene().getWindow());
        if (chosen != null) {
            reportFolderField.setText(chosen.getPath());
        }
    }

    @FXML
    private void openDataFolder() {
        Path folder = services.dataFolder();
        background.run(() -> ExternalFiles.open(folder), opened -> { },
                failure -> message.setText("Windows could not open " + folder + "."));
    }

    private void fill(Settings settings) {
        extensionsField.setText(settings.extensionsText());
        foldersField.setText(settings.foldersText());
        sizeField.setText(settings.megabytesText());
        reportFolderField.setText(settings.reportFolder().toString());
    }

    boolean hasUnsavedChanges() {
        return !currentText().equals(savedText);
    }

    private void showChanges() {
        boolean changed = hasUnsavedChanges();
        saveButton.setDisable(!changed);
        status.setText(changed ? "Unsaved changes" : "");
    }

    private List<TextInputControl> fields() {
        return List.of(extensionsField, foldersField, sizeField, reportFolderField);
    }

    private static Choice<Theme> choiceOf(Theme theme) {
        return new Choice<>(theme.displayName(), theme);
    }

    private List<String> currentText() {
        return fields().stream().map(TextInputControl::getText).toList();
    }
}
