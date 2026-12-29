package com.leaklens.controller;

import java.util.function.BiConsumer;
import java.util.function.Function;

import com.leaklens.model.ScanSummary;
import com.leaklens.model.Severity;
import com.leaklens.util.Formats;

import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.Tooltip;
import javafx.scene.input.KeyCode;
import javafx.scene.input.MouseButton;

/** Builds table columns, so that every table in the application behaves the same way. */
final class TableColumns {

    private TableColumns() {
    }

    /**
     * Creates a column that sorts by its value but can show it differently. For example, dates
     * sort by time and not alphabetically.
     *
     * @param value  finds the value in a row
     * @param render fills a cell with a value
     */
    static <R, V> TableColumn<R, V> create(String title, double width, Function<R, V> value,
            BiConsumer<TableCell<R, V>, V> render) {
        TableColumn<R, V> column = new TableColumn<>(title);
        column.setPrefWidth(width);
        column.setCellValueFactory(row -> new ReadOnlyObjectWrapper<>(value.apply(row.getValue())));
        column.setCellFactory(ignored -> new TableCell<>() {
            @Override
            protected void updateItem(V item, boolean empty) {
                super.updateItem(item, empty);
                // JavaFX reuses cells for different rows, so old content must be cleared first.
                setText(null);
                setGraphic(null);
                setTooltip(null);
                if (!empty && item != null) {
                    render.accept(this, item);
                }
            }
        });
        return column;
    }

    static <R> TableColumn<R, String> text(String title, double width, Function<R, String> value) {
        return create(title, width, value, (cell, text) -> {
            cell.setText(text);
            cell.setTooltip(new Tooltip(text)); // Shows the whole text if the cell cuts it off.
        });
    }

    static <R> TableColumn<R, Integer> number(String title, double width, Function<R, Integer> value) {
        TableColumn<R, Integer> column =
                create(title, width, value, (cell, number) -> cell.setText(Formats.number(number)));
        column.getStyleClass().add("number-column");
        return column;
    }

    /** Sets up a table of scans. Double-clicking a row, or pressing Enter, opens it. */
    static void setUpScanTable(TableView<ScanSummary> table, Runnable openSelected) {
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_ALL_COLUMNS);
        table.getColumns().add(text("Project", 170, ScanSummary::projectName));
        table.getColumns().add(create("Finished", 150, ScanSummary::finishedAt,
                (cell, time) -> cell.setText(Formats.dateTime(time))));
        table.getColumns().add(create("Duration", 90, ScanSummary::duration,
                (cell, duration) -> cell.setText(Formats.duration(duration))));
        table.getColumns().add(number("Files", 80, ScanSummary::filesScanned));
        table.getColumns().add(number("Findings", 90, ScanSummary::totalFindings));
        table.getColumns().add(number("Critical", 80,
                scan -> scan.findingsBySeverity().get(Severity.CRITICAL)));
        table.getColumns().add(number("High", 80,
                scan -> scan.findingsBySeverity().get(Severity.HIGH)));
        table.setOnMouseClicked(event -> {
            if (event.getButton() == MouseButton.PRIMARY && event.getClickCount() == 2) {
                openSelected.run();
            }
        });
        table.setOnKeyPressed(event -> {
            if (event.getCode() == KeyCode.ENTER) {
                openSelected.run();
            }
        });
    }
}
