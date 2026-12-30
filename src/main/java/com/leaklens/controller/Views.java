package com.leaklens.controller;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Map;

import javafx.fxml.FXMLLoader;
import javafx.geometry.VPos;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Label;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Region;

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

    /** Selecting the current button again would otherwise leave no button selected. */
    static void keepOneSelected(ToggleGroup group) {
        group.selectedToggleProperty().addListener((observable, before, after) -> {
            if (after == null) {
                before.setSelected(true);
            }
        });
    }

    /** Whether the user can see a node, which is not the case if its screen is not open. */
    static boolean isShown(Node node) {
        for (Node current = node; current != null; current = current.getParent()) {
            if (!current.isVisible()) {
                return false;
            }
        }
        return true;
    }

    /** Fills a grid with names on the left and values on the right. */
    static void fillFacts(GridPane grid, Map<String, String> facts) {
        grid.getChildren().clear();
        int row = 0;
        for (Map.Entry<String, String> fact : facts.entrySet()) {
            Label name = new Label(fact.getKey());
            name.getStyleClass().add("muted");
            name.setMinWidth(Region.USE_PREF_SIZE);
            GridPane.setValignment(name, VPos.TOP);
            Label value = new Label(fact.getValue());
            value.setWrapText(true);
            value.setMinHeight(Region.USE_PREF_SIZE);
            grid.addRow(row++, name, value);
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
