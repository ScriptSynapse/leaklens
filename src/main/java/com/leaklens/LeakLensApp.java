package com.leaklens;

import java.io.IOException;
import java.net.URL;
import java.util.Objects;

import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Stage;

/** Creates the main application window. */
public class LeakLensApp extends Application {

    private static final String MAIN_VIEW = "/fxml/main.fxml";
    private static final String STYLESHEET = "/css/leaklens.css";

    @Override
    public void start(Stage stage) throws IOException {
        stage.setTitle("LEAKLENS");
        stage.setScene(createMainScene());
        stage.setMinWidth(720);
        stage.setMinHeight(480);
        stage.show();
    }

    /** Builds the main scene separately from the window so that tests can load it. */
    public static Scene createMainScene() throws IOException {
        Parent root = FXMLLoader.load(resource(MAIN_VIEW));
        Scene scene = new Scene(root, 960, 600);
        scene.getStylesheets().add(resource(STYLESHEET).toExternalForm());
        return scene;
    }

    private static URL resource(String path) {
        return Objects.requireNonNull(LeakLensApp.class.getResource(path),
                () -> "Missing application resource: " + path);
    }
}
