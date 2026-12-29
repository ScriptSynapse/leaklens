package com.leaklens.controller;

import java.util.Locale;

import com.leaklens.model.Severity;

import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.layout.Region;

/** Gives every severity the same look on all screens. */
final class SeverityStyle {

    private SeverityStyle() {
    }

    /** Applies the severity's colour. The stylesheet calls that colour -severity. */
    static void apply(Node node, Severity severity) {
        node.getStyleClass().removeIf(style -> style.startsWith("severity-"));
        node.getStyleClass().add("severity-" + severity.name().toLowerCase(Locale.ROOT));
    }

    /** Creates a coloured dot with the severity's name, so colour is never the only clue. */
    static Label createLabel(Severity severity) {
        Region dot = new Region();
        dot.getStyleClass().add("dot");
        apply(dot, severity);
        Label label = new Label(severity.displayName(), dot);
        label.getStyleClass().add("severity-label");
        return label;
    }
}
