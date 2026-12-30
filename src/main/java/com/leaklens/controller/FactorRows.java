package com.leaklens.controller;

import com.leaklens.model.RiskFactor;

import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/** Shows the parts of a score in the same way on every screen. */
final class FactorRows {

    private FactorRows() {
    }

    static VBox create(RiskFactor factor) {
        Label name = new Label(factor.name());
        name.setWrapText(true);
        name.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(name, Priority.ALWAYS);
        Label points = new Label(factor.points() + " / " + factor.maximum());
        points.getStyleClass().add("factor-points");
        points.setMinWidth(Region.USE_PREF_SIZE);
        ProgressBar bar = new ProgressBar((double) factor.points() / factor.maximum());
        bar.getStyleClass().add("factor-bar");
        bar.setMaxWidth(Double.MAX_VALUE);
        Label explanation = new Label(capitalise(factor.explanation()));
        explanation.getStyleClass().add("muted");
        explanation.setWrapText(true);
        return new VBox(4, new HBox(8, name, points), bar, explanation);
    }

    private static String capitalise(String text) {
        return text.isEmpty() ? text : Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }
}
