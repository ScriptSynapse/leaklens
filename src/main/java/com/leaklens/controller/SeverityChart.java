package com.leaklens.controller;

import java.util.Collections;
import java.util.Map;
import java.util.function.Consumer;

import com.leaklens.model.Severity;
import com.leaklens.util.Formats;

import javafx.geometry.HPos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

/** A bar chart of findings by severity. Selecting a row opens the findings behind it. */
public final class SeverityChart extends VBox {

    private Consumer<Severity> onSelected = severity -> { };

    public SeverityChart() {
        getStyleClass().add("severity-chart");
    }

    void setOnSelected(Consumer<Severity> onSelected) {
        this.onSelected = onSelected;
    }

    void show(Map<Severity, Integer> counts) {
        int largest = Math.max(1, Collections.max(counts.values()));
        getChildren().clear();
        counts.forEach((severity, count) -> getChildren().add(createRow(severity, count, largest)));
    }

    /** Each row is a button, so it also works with the keyboard and screen readers. */
    private Button createRow(Severity severity, int count, int largest) {
        Region bar = new Region();
        bar.getStyleClass().add("chart-bar-fill");
        SeverityStyle.apply(bar, severity);
        StackPane track = new StackPane(bar);
        track.getStyleClass().add("chart-track");
        // The bar's length follows the track's width, so it adapts when the window is resized.
        bar.maxWidthProperty().bind(track.widthProperty().multiply((double) count / largest));
        bar.setVisible(count > 0);

        Label value = new Label(Formats.number(count));
        value.getStyleClass().add("chart-value");
        GridPane grid = new GridPane();
        grid.getColumnConstraints().addAll(fixedColumn(120), growingColumn(), fixedColumn(48));
        grid.addRow(0, SeverityStyle.createLabel(severity), track, value);
        GridPane.setHalignment(value, HPos.RIGHT);

        Button row = new Button();
        row.setGraphic(grid);
        row.getStyleClass().add("chart-row");
        row.setMaxWidth(Double.MAX_VALUE);
        grid.prefWidthProperty().bind(row.widthProperty().subtract(16));
        String description = Formats.count(count, severity.displayName().toLowerCase() + " finding")
                + " needing action";
        row.setAccessibleText(description);
        row.setTooltip(new Tooltip(count == 0 ? description : description + ". Select to view."));
        row.setDisable(count == 0);
        row.setOnAction(event -> onSelected.accept(severity));
        return row;
    }

    private static ColumnConstraints fixedColumn(double width) {
        return new ColumnConstraints(width);
    }

    private static ColumnConstraints growingColumn() {
        ColumnConstraints column = new ColumnConstraints(0, 100, Double.MAX_VALUE);
        column.setHgrow(Priority.ALWAYS);
        return column;
    }
}
