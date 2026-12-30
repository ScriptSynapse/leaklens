package com.leaklens.controller;

import static com.leaklens.controller.FxTestSupport.onFx;
import static com.leaklens.controller.FxTestSupport.waitUntil;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.leaklens.LeakLensApp;
import com.leaklens.SyntheticSecrets;
import com.leaklens.model.FindingStatus;
import com.leaklens.model.ScanSummary;
import com.leaklens.model.ScannedFinding;
import com.leaklens.model.Severity;
import com.leaklens.service.ApplicationServices;

import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.ButtonBase;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputControl;
import javafx.scene.layout.Pane;

/** Uses the real screens the way a person would, without opening a window. */
class MainViewTest {

    private static final int DASHBOARD = 0;
    private static final int NEW_SCAN = 1;
    private static final int FINDINGS = 2;
    private static final int HISTORY = 3;
    private static final int REMEDIATION = 4;
    private static final int COMPARISON = 5;
    private static final int REPORTS = 6;
    private static final int SETTINGS = 7;

    @TempDir
    private Path folder;
    private Path project;
    private MainController controller;
    private Scene scene;

    @BeforeAll
    static void startJavaFx() throws Exception {
        FxTestSupport.start();
    }

    @BeforeEach
    void createProject() throws Exception {
        project = Files.createDirectory(folder.resolve("shop"));
        Files.writeString(project.resolve(".env.production"),
                "DB_HOST=db1\nDB_PASSWORD=" + SyntheticSecrets.RANDOM_TEXT + "\n");
        Files.writeString(project.resolve("App.java"),
                "String password = \"sunflower\";\nString label = \"${NAME}\";\n");
        Files.writeString(project.resolve("notes.md"), "not scanned");
    }

    @AfterEach
    void closeWindow() throws Exception {
        if (controller != null) {
            onFx(() -> {
                controller.shutdown();
                return null;
            });
        }
    }

    @Test
    void invitesTheUserToScanWhenThereIsNoHistory() throws Exception {
        openWindow();

        waitUntil("the empty dashboard is shown", () -> find(DASHBOARD, "#emptyPanel").isVisible());
        waitUntil("the components are checked", () ->
                ((Label) scene.lookup("#systemStatus")).getText().equals("All components ready"));
        assertFalse(onFx(() -> find(DASHBOARD, "#overviewPanel").isVisible()));
    }

    @Test
    void scansAFolderAndUpdatesEveryScreen() throws Exception {
        openWindow();
        scan(project.toString());

        assertEquals("2 potential credentials found", text(NEW_SCAN, "#resultTitle"));
        assertEquals("Not scanned: unsupported file type (1)", text(NEW_SCAN, "#resultSkipped"));

        click(NEW_SCAN, "#viewFindingsButton");
        waitUntil("the findings are listed", () -> findings().getItems().size() == 2);
        assertTrue(onFx(() -> screen(FINDINGS).isVisible()));
        assertEquals(List.of(".env.production", "App.java"), onFx(() -> findings().getItems().stream()
                .map(item -> item.finding().getRelativePath()).toList()));

        navigate("#dashboardButton");
        waitUntil("the dashboard shows the scan", () -> find(DASHBOARD, "#overviewPanel").isVisible());
        assertEquals("2", text(DASHBOARD, "#filesScanned"));
        assertEquals("2", text(DASHBOARD, "#totalFindings"));

        navigate("#historyButton");
        waitUntil("the history lists the scan", () -> scans().getItems().size() == 1);
    }

    @Test
    void savesNothingWhenAScanIsCancelled() throws Exception {
        openWindow();
        onFx(() -> {
            ((TextField) find(NEW_SCAN, "#folderField")).setText(project.toString());
            ((ButtonBase) find(NEW_SCAN, "#startButton")).fire();
            ((ButtonBase) find(NEW_SCAN, "#cancelButton")).fire();
            return null;
        });

        waitUntil("the scan stops", () -> !find(NEW_SCAN, "#startButton").isDisabled());
        assertEquals("The scan was cancelled.", text(NEW_SCAN, "#message"));
        assertFalse(onFx(() -> find(NEW_SCAN, "#resultPanel").isVisible()));
        assertTrue(ApplicationServices.open(dataFolder()).history().findRecentScans(1).isEmpty());
    }

    @Test
    void explainsAnInvalidFolder() throws Exception {
        openWindow();
        for (String input : List.of("", "Z:/does/not/exist", "bad\0path")) {
            onFx(() -> {
                ((TextField) find(NEW_SCAN, "#folderField")).setText(input);
                return null;
            });
            click(NEW_SCAN, "#startButton");
            waitUntil("the problem is explained", () -> find(NEW_SCAN, "#message").isVisible()
                    && !find(NEW_SCAN, "#startButton").isDisabled());
            assertTrue(text(NEW_SCAN, "#message").contains("Choose an existing folder"));
        }
    }

    @Test
    void usesWholeNumbersOnTheTrendAxis() {
        assertEquals(1, DashboardController.wholeStep(0));
        assertEquals(1, DashboardController.wholeStep(5));
        assertEquals(5, DashboardController.wholeStep(11));
        assertEquals(20, DashboardController.wholeStep(99));
    }

    @Test
    void filtersFindings() throws Exception {
        openWindow();
        scan(project.toString());
        navigate("#findingsButton");
        waitUntil("the findings are listed", () -> findings().getItems().size() == 2);

        onFx(() -> {
            ((TextField) find(FINDINGS, "#searchField")).setText("APP.JAVA");
            return null;
        });
        assertEquals(1, onFx(() -> findings().getItems().size()));
        assertEquals("1 of 2 findings", text(FINDINGS, "#countLabel"));

        onFx(() -> {
            controller.openFindingsNeedingAction(Severity.CRITICAL);
            return null;
        });
        waitUntil("only critical findings are listed", () -> findings().getItems().size() == 1
                && findings().getItems().getFirst().finding().getSeverity() == Severity.CRITICAL);
    }

    @Test
    void savesADecisionAndRemembersIt() throws Exception {
        openWindow();
        scan(project.toString());
        navigate("#findingsButton");
        waitUntil("the findings are listed", () -> findings().getItems().size() == 2);
        select(0);
        assertTrue(onFx(() -> find(FINDINGS, "#saveButton").isDisabled()), "Nothing to save yet");

        editDecision(FindingStatus.RESOLVED, "Password changed");
        click(FINDINGS, "#saveButton");
        waitUntil("the decision is saved", () -> text("#saveMessage").equals("Saved"));

        assertEquals(FindingStatus.RESOLVED,
                onFx(() -> findings().getItems().getFirst().finding().getStatus()));
        navigate("#dashboardButton");
        waitUntil("the dashboard counts it", () ->
                ((Label) find(DASHBOARD, "#resolvedFindings")).getText().equals("1"));
        ScanSummary scan = onFx(() -> findings().getItems().getFirst().scan());
        assertEquals("Password changed", ApplicationServices.open(dataFolder()).history()
                .findFindings(scan.id()).getFirst().getRemediationNote());
    }

    @Test
    void keepsAnUnsavedNoteWhenLookingAtAnotherFinding() throws Exception {
        openWindow();
        scan(project.toString());
        navigate("#findingsButton");
        waitUntil("the findings are listed", () -> findings().getItems().size() == 2);

        select(0);
        editDecision(FindingStatus.UNDER_REVIEW, "half-written");
        select(1);
        assertEquals("", onFx(() -> note().getText()));
        select(0);

        assertEquals("half-written", onFx(() -> note().getText()));
        assertEquals("Unsaved changes", onFx(() -> text("#saveMessage")));
    }

    @Test
    void deletesAScanOnlyAfterConfirmation() throws Exception {
        openWindow();
        scan(project.toString());
        navigate("#historyButton");
        waitUntil("the scan is listed", () -> scans().getItems().size() == 1);
        onFx(() -> {
            scans().getSelectionModel().select(0);
            return null;
        });

        click(HISTORY, "#deleteButton");
        assertTrue(onFx(() -> find(HISTORY, "#confirmPanel").isVisible()));
        assertEquals(1, onFx(() -> scans().getItems().size()));
        click(HISTORY, "#confirmDeleteButton");

        waitUntil("the scan is gone", () -> scans().getItems().isEmpty());
        assertFalse(onFx(() -> find(HISTORY, "#confirmPanel").isVisible()));
        assertTrue(Files.exists(project.resolve("App.java")));
    }

    @Test
    void comparesAScanWithTheOneBeforeIt() throws Exception {
        openWindow();
        scan(project.toString());
        assertEquals("This is the first scan of this project.", text(NEW_SCAN, "#resultChanges"));
        Files.delete(project.resolve("App.java"));
        Files.writeString(project.resolve("b.py"), "password = \"daffodil\"\n");
        scan(project.toString());

        assertEquals("Since the previous scan: 1 new, 0 recurring, 1 unchanged, "
                + "1 no longer detected", text(NEW_SCAN, "#resultChanges"));
        click(NEW_SCAN, "#compareButton");
        waitUntil("the changes are listed", () -> table(COMPARISON).getItems().size() == 3);
        assertEquals("1", text(COMPARISON, "#newCount"));
        assertEquals("1", text(COMPARISON, "#notDetectedCount"));

        onFx(() -> {
            comboBox(COMPARISON, "#currentChoice").getSelectionModel().selectLast();
            return null;
        });
        waitUntil("the oldest scan has nothing to compare", () ->
                table(COMPARISON).getItems().isEmpty());
        assertEquals("0", text(COMPARISON, "#newCount"));
    }

    @Test
    void warnsWhenAResolvedSecretIsStillThere() throws Exception {
        openWindow();
        scan(project.toString());
        navigate("#remediationButton");
        waitUntil("the exposures are listed", () -> table(REMEDIATION).getItems().size() == 2);
        onFx(() -> {
            table(REMEDIATION).getSelectionModel().select(0);
            comboBox(REMEDIATION, "#statusChoice").getSelectionModel().select(2);
            return null;
        });
        click(REMEDIATION, "#saveButton");
        waitUntil("it is no longer listed as work", () -> table(REMEDIATION).getItems().size() == 1);
        assertEquals("50%", text(REMEDIATION, "#resolvedPercentage"));

        scan(project.toString());
        navigate("#remediationButton");

        waitUntil("it is listed as work again", () -> table(REMEDIATION).getItems().size() == 2);
        assertEquals("1", text(REMEDIATION, "#foundAgainCount"));
    }

    @Test
    void savesAReport() throws Exception {
        openWindow();
        scan(project.toString());
        navigate("#reportsButton");
        waitUntil("the scan is offered", () -> !find(REPORTS, "#saveButton").isDisabled());
        Path file = folder.resolve("report.pdf");

        onFx(() -> {
            controller.reports().save(file);
            return null;
        });

        waitUntil("the report is saved", () -> find(REPORTS, "#savedPanel").isVisible());
        assertTrue(Files.size(file) > 1000);
    }

    @Test
    void usesChangedSettingsInTheNextScan() throws Exception {
        openWindow();
        navigate("#settingsButton");
        onFx(() -> {
            ((TextInputControl) find(SETTINGS, "#extensionsField")).setText("no/slash");
            return null;
        });
        click(SETTINGS, "#saveButton");
        assertTrue(text(SETTINGS, "#message").contains("not a file type"));

        onFx(() -> {
            ((TextInputControl) find(SETTINGS, "#extensionsField")).setText(".java, java");
            return null;
        });
        click(SETTINGS, "#saveButton");
        waitUntil("the settings are saved", () ->
                ((Label) find(SETTINGS, "#status")).getText().startsWith("Saved."));
        assertEquals("java", onFx(() ->
                ((TextInputControl) find(SETTINGS, "#extensionsField")).getText()));
        scan(project.toString());

        assertEquals("1 potential credential found", text(NEW_SCAN, "#resultTitle"));
    }

    @Test
    void recoversWhenTheDatabaseCannotBeOpened() throws Exception {
        Files.createDirectory(dataFolder());
        Path database = Files.writeString(dataFolder().resolve("leaklens.db"), "not a database ".repeat(99));
        openWindowWithoutWaiting();
        waitUntil("the problem is explained", () -> scene.lookup("#startupActions").isVisible());
        assertTrue(onFx(() -> scene.lookup("#navigation").isDisabled()));

        Files.delete(database);
        onFx(() -> {
            ((ButtonBase) scene.lookup("#retryButton")).fire();
            return null;
        });

        waitUntil("the dashboard opens", () -> !scene.lookup("#navigation").isDisabled());
    }

    private Path dataFolder() {
        return folder.resolve("data");
    }

    private void openWindowWithoutWaiting() throws Exception {
        controller = new MainController(dataFolder());
        scene = onFx(() -> LeakLensApp.createMainScene(controller));
        layout();
    }

    private void openWindow() throws Exception {
        openWindowWithoutWaiting();
        waitUntil("the application has started", () -> !scene.lookup("#navigation").isDisabled());
        layout();
    }

    /** Creates the visual parts of all controls, which normally happens when a window opens. */
    private void layout() throws Exception {
        onFx(() -> {
            scene.getRoot().applyCss();
            scene.getRoot().layout();
            return null;
        });
    }

    private void scan(String path) throws Exception {
        navigate("#newScanButton");
        onFx(() -> {
            ((TextField) find(NEW_SCAN, "#folderField")).setText(path);
            return null;
        });
        click(NEW_SCAN, "#startButton");
        waitUntil("the scan is finished", () -> find(NEW_SCAN, "#resultPanel").isVisible());
        layout();
    }

    private void navigate(String button) throws Exception {
        onFx(() -> {
            ((ButtonBase) scene.lookup(button)).fire();
            return null;
        });
        layout();
    }

    private void click(int screen, String button) throws Exception {
        onFx(() -> {
            ((ButtonBase) find(screen, button)).fire();
            return null;
        });
    }

    private void select(int row) throws Exception {
        onFx(() -> {
            findings().getSelectionModel().clearAndSelect(row);
            return null;
        });
        layout();
    }

    private void editDecision(FindingStatus status, String text) throws Exception {
        onFx(() -> {
            @SuppressWarnings("unchecked")
            ComboBox<Choice<FindingStatus>> choice = (ComboBox<Choice<FindingStatus>>)
                    find(FINDINGS, "#detailsPanel").lookup("#statusChoice");
            choice.setValue(new Choice<>(status.displayName(), status));
            note().setText(text);
            return null;
        });
    }

    private Node screen(int index) {
        return ((Pane) scene.lookup("#content")).getChildren().get(index);
    }

    private Node find(int screen, String id) {
        return screen(screen).lookup(id);
    }

    private String text(int screen, String id) throws Exception {
        return onFx(() -> ((Label) find(screen, id)).getText());
    }

    private String text(String detailsId) {
        return ((Label) find(FINDINGS, detailsId)).getText();
    }

    private TextArea note() {
        return (TextArea) find(FINDINGS, "#noteField");
    }

    private TableView<?> table(int screen) {
        return (TableView<?>) find(screen, "#table");
    }

    private ComboBox<?> comboBox(int screen, String id) {
        return (ComboBox<?>) find(screen, id);
    }

    @SuppressWarnings("unchecked")
    private TableView<ScannedFinding> findings() {
        return (TableView<ScannedFinding>) find(FINDINGS, "#table");
    }

    @SuppressWarnings("unchecked")
    private TableView<ScanSummary> scans() {
        return (TableView<ScanSummary>) find(HISTORY, "#table");
    }
}
