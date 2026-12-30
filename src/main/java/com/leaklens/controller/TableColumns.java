package com.leaklens.controller;

import java.util.Locale;
import java.util.function.BiConsumer;
import java.util.function.Function;

import com.leaklens.model.Finding;
import com.leaklens.model.ScanSummary;
import com.leaklens.model.ScannedFinding;
import com.leaklens.model.Severity;
import com.leaklens.util.Formats;

import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.scene.control.OverrunStyle;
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

    /** Adds the columns that describe a finding and returns the score, so tables can sort by it. */
    static <R> TableColumn<R, Integer> addFindingColumns(TableView<R> table,
            Function<R, Finding> finding) {
        TableColumn<R, Severity> severity = create("Severity", 96,
                row -> finding.apply(row).getSeverity(),
                (cell, value) -> cell.setGraphic(SeverityStyle.createLabel(value)));
        TableColumn<R, Integer> score =
                number("Score", 74, row -> finding.apply(row).getRiskScore());
        score.setSortType(TableColumn.SortType.DESCENDING);
        fixWidth(severity);
        fixWidth(score);
        table.getColumns().add(severity);
        table.getColumns().add(score);
        TableColumn<R, String> type =
                text("Type", 150, row -> finding.apply(row).getType().displayName());
        type.setMinWidth(70);
        TableColumn<R, String> location = create("Location", 210, row -> location(finding.apply(row)),
                (cell, text) -> {
                    cell.setText(text);
                    cell.setTooltip(new Tooltip(text));
                    // The file name at the end of a long path matters most.
                    cell.setTextOverrun(OverrunStyle.LEADING_ELLIPSIS);
                });
        location.setMinWidth(110);
        table.getColumns().add(type);
        table.getColumns().add(location);
        return score;
    }

    static <R> TableColumn<R, String> status(Function<R, Finding> finding) {
        return fixWidth(text("Status", 112, row -> finding.apply(row).getStatus().displayName()));
    }

    /** Keeps a short column at its width, so that all remaining space goes to longer values. */
    static <R, V> TableColumn<R, V> fixWidth(TableColumn<R, V> column) {
        column.setMinWidth(column.getPrefWidth());
        column.setMaxWidth(column.getPrefWidth());
        return column;
    }

    static String location(Finding finding) {
        return finding.getRelativePath() + ":" + finding.getLineNumber();
    }

    /** Checks a finding against search text that is already in lower case. */
    static boolean matches(ScannedFinding item, String search) {
        return (location(item.finding()) + " " + item.finding().getType().displayName() + " "
                + item.scan().projectName()).toLowerCase(Locale.ROOT).contains(search);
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
