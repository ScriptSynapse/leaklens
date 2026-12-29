package com.leaklens.controller;

import java.util.List;

import com.leaklens.database.DatabaseProbe;
import com.leaklens.model.SystemCheck;
import com.leaklens.service.SystemCheckService;

import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/** Controls the initial window, which reports whether the environment is ready. */
public class MainController {

    private final SystemCheckService checkService = new SystemCheckService(new DatabaseProbe());

    @FXML
    private Label summaryLabel;

    @FXML
    private VBox checkList;

    /** Called by JavaFX after the @FXML fields have been filled in. */
    @FXML
    private void initialize() {
        // Loading SQLite touches the disk, so it runs off the UI thread to keep the window
        // responsive. The success and failure handlers run back on the UI thread.
        Task<List<SystemCheck>> task = new Task<>() {
            @Override
            protected List<SystemCheck> call() {
                return checkService.runChecks();
            }
        };
        task.setOnSucceeded(event -> showResults(task.getValue()));
        task.setOnFailed(event -> showSummary("System checks could not be completed", false));

        Thread worker = new Thread(task, "system-checks");
        worker.setDaemon(true);
        worker.start();
    }

    private void showResults(List<SystemCheck> checks) {
        checkList.getChildren().setAll(checks.stream().map(this::createRow).toList());
        long failed = checks.stream().filter(check -> !check.passed()).count();
        showSummary(failed == 0 ? "All components ready" : failed + " component(s) unavailable",
                failed == 0);
    }

    private void showSummary(String text, boolean passed) {
        summaryLabel.setText(text);
        summaryLabel.getStyleClass().add(statusStyle(passed));
    }

    private HBox createRow(SystemCheck check) {
        Label name = new Label(check.name());
        name.getStyleClass().add("check-name");

        Label detail = new Label(check.detail());
        detail.getStyleClass().add("check-detail");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Label status = new Label(check.passed() ? "Ready" : "Failed");
        status.getStyleClass().add(statusStyle(check.passed()));

        HBox row = new HBox(name, detail, spacer, status);
        row.getStyleClass().add("check-row");
        return row;
    }

    private static String statusStyle(boolean passed) {
        return passed ? "status-ok" : "status-failed";
    }
}
