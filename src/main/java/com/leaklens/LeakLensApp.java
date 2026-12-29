package com.leaklens;

import java.io.IOException;
import java.net.URL;
import java.nio.file.Path;
import java.util.Objects;

import com.leaklens.controller.MainController;
import com.leaklens.service.ApplicationServices;

import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.geometry.Rectangle2D;
import javafx.scene.Scene;
import javafx.scene.image.Image;
import javafx.stage.Screen;
import javafx.stage.Stage;

/** Creates the main application window. */
public class LeakLensApp extends Application {

    private static final String MAIN_VIEW = "/fxml/main.fxml";
    private static final String STYLESHEET = "/css/leaklens.css";
    private static final String ICON = "/icons/leaklens.png";

    private MainController controller;

    @Override
    public void start(Stage stage) throws IOException {
        controller = new MainController(ApplicationServices.defaultDataFolder());
        stage.setTitle("LEAKLENS");
        stage.getIcons().add(new Image(resource(ICON).toExternalForm()));
        stage.setScene(createMainScene(controller));
        stage.setMinWidth(1080);
        stage.setMinHeight(660);
        // On a small or magnified laptop screen, the preferred size would not fit.
        Rectangle2D screen = Screen.getPrimary().getVisualBounds();
        stage.setMaximized(screen.getWidth() < 1240 || screen.getHeight() < 830);
        stage.show();
    }

    /** Called by JavaFX when the window closes. Stops a running scan and finishes saving. */
    @Override
    public void stop() {
        if (controller != null) {
            controller.shutdown();
        }
    }

    /** Builds the main scene separately from the window so that tests can load it. */
    public static Scene createMainScene(MainController controller) throws IOException {
        FXMLLoader loader = new FXMLLoader(resource(MAIN_VIEW));
        loader.setController(controller);
        Scene scene = new Scene(loader.load(), 1220, 780);
        scene.getStylesheets().add(resource(STYLESHEET).toExternalForm());
        return scene;
    }

    private static URL resource(String path) {
        return Objects.requireNonNull(LeakLensApp.class.getResource(path),
                () -> "Missing application resource: " + path);
    }
}
