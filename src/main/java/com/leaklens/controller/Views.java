package com.leaklens.controller;

import java.io.IOException;
import java.io.UncheckedIOException;

import javafx.fxml.FXMLLoader;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Label;

/** Loads screen layouts from FXML files. */
final class Views {

    private Views() {
    }

    /** Loads a layout and connects it to a controller that already has everything it needs. */
    static Parent load(String name, Object controller) {
        FXMLLoader loader = new FXMLLoader(Views.class.getResource("/fxml/" + name + ".fxml"));
        loader.setController(controller);
        try {
            return loader.load();
        } catch (IOException e) {
            throw new UncheckedIOException("Application layout is damaged: " + name, e);
        }
    }

    /** Makes a node take up no space while it is hidden. */
    static void collapseWhenHidden(Node node) {
        node.managedProperty().bind(node.visibleProperty());
    }

    /** Hides a message, and the space it needs, while it has no text. */
    static void hideWhenEmpty(Label message) {
        message.visibleProperty().bind(message.textProperty().isNotEmpty());
        collapseWhenHidden(message);
    }
}
