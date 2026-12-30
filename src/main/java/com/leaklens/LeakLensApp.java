package com.leaklens;

import java.io.IOException;
import java.net.URL;
import java.nio.file.Path;
import java.util.Objects;
import java.util.Optional;

import com.leaklens.config.WindowStateStore;
import com.leaklens.controller.Appearance;
import com.leaklens.controller.MainController;
import com.leaklens.service.ApplicationServices;

import javafx.application.Application;
import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Alert.AlertType;
import javafx.scene.image.Image;
import javafx.stage.Stage;

/** Creates the main application window. */
public class LeakLensApp extends Application {

    private static final String MAIN_VIEW = "/fxml/main.fxml";
    private static final String ICON = "/icons/leaklens.png";

    private final Path dataFolder = ApplicationServices.defaultDataFolder();
    private SingleInstance instance;
    private boolean alreadyRunning;
    private boolean otherWindowShown;
    private Stage window;
    private WindowMemory windowMemory;
    private MainController controller;

    /** Runs before the window is created, and not on the thread that draws it. */
    @Override
    public void init() {
        try {
            Optional<SingleInstance> claimed = SingleInstance.claim(dataFolder);
            alreadyRunning = claimed.isEmpty();
            instance = claimed.orElse(null);
            otherWindowShown = alreadyRunning && SingleInstance.askToShowWindow(dataFolder);
        } catch (IOException e) {
            // The folder cannot be used. Opening the database will explain that in the window.
        }
    }

    @Override
    public void start(Stage stage) throws IOException {
        if (alreadyRunning) {
            if (!otherWindowShown) {
                Alert alert = new Alert(AlertType.INFORMATION,
                        "Look for its window on the taskbar.");
                alert.setTitle("LEAKLENS");
                alert.setHeaderText("LEAKLENS is already open");
                alert.showAndWait();
            }
            Platform.exit();
            return;
        }
        controller = new MainController(dataFolder);
        stage.setTitle("LEAKLENS");
        stage.getIcons().add(new Image(resource(ICON).toExternalForm()));
        stage.setScene(createMainScene(controller));
        stage.setMinWidth(1080);
        stage.setMinHeight(660);
        stage.setOnCloseRequest(event -> {
            if (!controller.confirmClose()) {
                event.consume();
            }
        });
        windowMemory = new WindowMemory(stage,
                new WindowStateStore(dataFolder.resolve("window.properties")));
        windowMemory.restore();
        stage.show();
        window = stage;
        if (instance != null) {
            instance.onSecondStart(() -> Platform.runLater(this::bringToFront));
        }
    }

    /** Called by JavaFX when the window closes. Stops a running scan and finishes saving. */
    @Override
    public void stop() throws IOException {
        if (windowMemory != null) {
            windowMemory.save();
        }
        if (controller != null) {
            controller.shutdown();
        }
        if (instance != null) {
            instance.close();
        }
    }

    /** Builds the main scene separately from the window so that tests can load it. */
    public static Scene createMainScene(MainController controller) throws IOException {
        FXMLLoader loader = new FXMLLoader(resource(MAIN_VIEW));
        loader.setController(controller);
        Scene scene = new Scene(loader.load(), 1220, 780);
        Appearance.apply(scene, controller.savedTheme());
        return scene;
    }

    private void bringToFront() {
        window.setIconified(false);
        // Windows does not let a program put its window in front of others directly.
        window.setAlwaysOnTop(true);
        window.toFront();
        window.setAlwaysOnTop(false);
        window.requestFocus();
    }

    private static URL resource(String path) {
        return Objects.requireNonNull(LeakLensApp.class.getResource(path),
                () -> "Missing application resource: " + path);
    }
}
