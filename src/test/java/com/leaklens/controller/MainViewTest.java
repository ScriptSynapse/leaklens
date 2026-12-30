package com.leaklens.controller;

import static com.leaklens.controller.FxTestSupport.onFx;
import static com.leaklens.controller.FxTestSupport.waitUntil;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.leaklens.LeakLensApp;
import com.leaklens.SyntheticSecrets;
import com.leaklens.config.Settings;
import com.leaklens.config.Theme;
import com.leaklens.exception.ScanCancelledException;
import com.leaklens.exception.ScanFailedException;
import com.leaklens.model.AuditEntry;
import com.leaklens.model.CredentialType;
import com.leaklens.model.Finding;
import com.leaklens.model.FindingKey;
import com.leaklens.model.FindingStatus;
import com.leaklens.model.ScanStatus;
import com.leaklens.model.ScanSummary;
import com.leaklens.model.ScannedFinding;
import com.leaklens.model.Severity;
import com.leaklens.model.TrackedFinding;
import com.leaklens.scanner.ScanOptions;
import com.leaklens.service.ApplicationServices;
import com.leaklens.service.DataFolder;
import com.leaklens.service.ScanListener;

import javafx.geometry.Bounds;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBase;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.Labeled;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputControl;
import javafx.scene.input.KeyCombination;
import javafx.scene.layout.Pane;
import javafx.scene.text.Text;
import javafx.stage.Stage;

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
    /** The question LEAKLENS asked last, and what the user answers. */
    private String question;
    private boolean answer;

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
        assertEquals("Scanned file types: env (1), java (1)", text(NEW_SCAN, "#resultTypes"));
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
    void neverShowsAnIncompleteScanAsClean() throws Exception {
        Path folder = Files.createDirectory(project.resolve("part"));
        Files.writeString(folder.resolve("large.json"), "x".repeat(6_000_000));
        openWindow();
        scan(folder.toString());
        assertEquals("Incomplete: no file could be scanned", text(NEW_SCAN, "#resultTitle"));

        Files.writeString(folder.resolve("a.yml"), "a: b");
        scan(folder.toString());
        assertEquals("Incomplete: nothing found in the files that were scanned",
                text(NEW_SCAN, "#resultTitle"));

        Files.writeString(folder.resolve("a.yml"), "password: " + SyntheticSecrets.PASSWORD);
        scan(folder.toString());
        assertEquals("1 potential credential found, but the scan is incomplete",
                text(NEW_SCAN, "#resultTitle"));

        Files.delete(folder.resolve("large.json"));
        Files.writeString(folder.resolve("a.yml"), "a: b");
        scan(folder.toString());
        assertEquals("No potential credentials found", text(NEW_SCAN, "#resultTitle"));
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
    void refusesANoteThatContainsTheSecret() throws Exception {
        openWindow();
        scan(project.toString());
        navigate("#findingsButton");
        waitUntil("the findings are listed", () -> findings().getItems().size() == 2);
        select(0);

        editDecision(FindingStatus.RESOLVED, "was " + SyntheticSecrets.RANDOM_TEXT);
        click(FINDINGS, "#saveButton");

        waitUntil("the problem is explained", () -> text("#saveMessage").contains("not saved"));
        assertEquals(FindingStatus.OPEN,
                onFx(() -> findings().getItems().getFirst().finding().getStatus()));
        assertFalse(onFx(() -> find(FINDINGS, "#saveButton").isDisabled()), "It can be corrected");
    }

    /** The database can be damaged while LEAKLENS is open, for example by a failing disk. */
    @Test
    void explainsADatabaseProblemOnEveryScreen() throws Exception {
        openWindow();
        scan(project.toString());
        Files.writeString(dataFolder().resolve("leaklens.db"), "not a database ".repeat(99));

        for (String[] screen : new String[][] {{"#dashboardButton", "0"}, {"#findingsButton", "2"},
            {"#historyButton", "3"}, {"#remediationButton", "4"}, {"#comparisonButton", "5"},
            {"#reportsButton", "6"}}) {
            int index = Integer.parseInt(screen[1]);
            navigate(screen[0]);
            waitUntil(screen[0] + " explains the problem", () -> find(index, "#message").isVisible()
                    && ((Label) find(index, "#message")).getText().contains("database"));
        }
        click(NEW_SCAN, "#startButton");
        waitUntil("the scan explains the problem", () ->
                ((Label) find(NEW_SCAN, "#message")).getText().contains("database"));
    }

    /** Checks the normal window and the smallest one for text and buttons that do not fit. */
    @Test
    void showsAllTitlesAndButtonsInFull() throws Exception {
        openWindow();
        scan(project.toString());
        scan(project.toString());
        onFx(() -> {
            ((CheckBox) find(NEW_SCAN, "#optionsBox")).setSelected(true);
            return null;
        });
        for (double[] size : new double[][] {{1220, 780}, {1064, 621}}) {
            for (String button : List.of("#dashboardButton", "#newScanButton", "#findingsButton",
                    "#remediationButton", "#historyButton", "#comparisonButton", "#reportsButton",
                    "#settingsButton")) {
                navigate(button);
                resize(size[0], size[1]);
                assertEquals(List.of(), onFx(() -> findCutOffText(size[0])), button + " at " + size[0]);
            }
        }
        // Proves that the check itself works: this window is smaller than LEAKLENS allows.
        resize(500, 400);
        assertFalse(onFx(() -> findCutOffText(500)).isEmpty());
    }

    private void resize(double width, double height) throws Exception {
        onFx(() -> {
            scene.getRoot().resize(width, height);
            return null;
        });
        layout();
        layout();
    }

    private List<String> findCutOffText(double windowWidth) {
        // Background work can change a text at any moment, so the layout is brought up to date here.
        scene.getRoot().applyCss();
        scene.getRoot().layout();
        List<String> problems = new ArrayList<>();
        // JavaFX finds nothing at all if several selectors are given together.
        Set<Node> nodes = new LinkedHashSet<>();
        for (String selector : List.of(".label", ".button", ".toggle-button", ".check-box")) {
            nodes.addAll(scene.getRoot().lookupAll(selector));
        }
        for (Node node : nodes) {
            if (!isShown(node) || !(node instanceof Labeled labeled) || labeled.getText().isEmpty()
                    || isInside(node, TableView.class) || isInside(node, ComboBox.class)) {
                continue;
            }
            Text shown = (Text) labeled.lookup(".text");
            Bounds bounds = node.localToScene(node.getLayoutBounds());
            boolean complete = shown != null && shown.getText().replaceAll("\\s", "")
                    .equals(labeled.getText().replaceAll("\\s", ""));
            if (!complete || bounds.getMinX() < 0 || bounds.getMaxX() > windowWidth) {
                problems.add(labeled.getText());
            }
        }
        return problems;
    }

    private static boolean isShown(Node node) {
        for (Node current = node; current != null; current = current.getParent()) {
            if (!current.isVisible()) {
                return false;
            }
        }
        return true;
    }

    private static boolean isInside(Node node, Class<?> type) {
        for (Node current = node; current != null; current = current.getParent()) {
            if (type.isInstance(current)) {
                return true;
            }
        }
        return false;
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
        assertEquals("Delete this scan?", question);
        assertEquals(1, ApplicationServices.open(dataFolder()).history().findRecentScans(9).size());
        answer = true;
        click(HISTORY, "#deleteButton");

        waitUntil("the scan is gone", () -> scans().getItems().isEmpty());
        assertTrue(onFx(this::notificationText).contains("deleted"));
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
    void showsWhatNeedsAttentionOnTheDashboard() throws Exception {
        openWindow();
        scan(project.toString());
        scan(project.toString());
        navigate("#dashboardButton");
        waitUntil("both scans are counted", () ->
                ((Label) find(DASHBOARD, "#totalScans")).getText().equals("2"));

        assertTrue(text(DASHBOARD, "#securityStatus").startsWith("Action needed: 1 critical"));
        TableView<?> exposures = (TableView<?>) find(DASHBOARD, "#recentExposures");
        assertEquals(2, onFx(() -> exposures.getItems().size()), "each exposure is listed once");
        onFx(() -> {
            // Both were found at the same time, so the more serious one is first.
            controller.openFinding(((TrackedFinding) exposures.getItems().getFirst()).latest());
            return null;
        });
        waitUntil("the finding is selected", () ->
                findings().getSelectionModel().getSelectedItem() != null);
        assertEquals(".env.production", onFx(() -> findings().getSelectionModel()
                .getSelectedItem().finding().getRelativePath()));
    }

    @Test
    void usesOtherOptionsForOneScanOnly() throws Exception {
        openWindow();
        onFx(() -> {
            ((CheckBox) find(NEW_SCAN, "#optionsBox")).setSelected(true);
            ((TextField) find(NEW_SCAN, "#folderField")).setText(project.toString());
            ((TextInputControl) find(NEW_SCAN, "#sizeField")).setText("many");
            return null;
        });
        click(NEW_SCAN, "#startButton");
        assertTrue(onFx(() -> find(NEW_SCAN, "#message").isVisible()));
        assertFalse(onFx(() -> find(NEW_SCAN, "#progressPanel").isVisible()));

        onFx(() -> {
            ((TextInputControl) find(NEW_SCAN, "#sizeField")).setText("5");
            ((TextInputControl) find(NEW_SCAN, "#extensionsField")).setText("java");
            return null;
        });
        scan(project.toString());
        assertEquals("1 potential credential found", text(NEW_SCAN, "#resultTitle"));

        onFx(() -> {
            ((CheckBox) find(NEW_SCAN, "#optionsBox")).setSelected(false);
            return null;
        });
        scan(project.toString());
        assertEquals("2 potential credentials found", text(NEW_SCAN, "#resultTitle"));
    }

    @Test
    void filtersFindingsByTypeAndId() throws Exception {
        openWindow();
        scan(project.toString());
        navigate("#findingsButton");
        waitUntil("the findings are listed", () -> findings().getItems().size() == 2);
        Finding first = onFx(() -> findings().getItems().getFirst().finding());
        select(0);
        assertEquals(first.getMaskedPreview(), text(FINDINGS, "#previewLabel"));
        assertEquals(first.getConfidence() + "%", text(FINDINGS, "#confidenceLabel"));

        onFx(() -> {
            ((TextField) find(FINDINGS, "#searchField"))
                    .setText(FindingKey.of(first).reference());
            return null;
        });
        assertEquals(1, onFx(() -> findings().getItems().size()));

        onFx(() -> {
            ((TextField) find(FINDINGS, "#searchField")).clear();
            comboBox(FINDINGS, "#typeChoice").getSelectionModel().select(
                    CredentialType.PRIVATE_KEY.ordinal() + 1);
            return null;
        });
        assertEquals(0, onFx(() -> findings().getItems().size()));
    }

    @Test
    void listsACancelledScanWithoutOfferingItsFindings() throws Exception {
        openWindow();
        onFx(() -> {
            ((TextField) find(NEW_SCAN, "#folderField")).setText(project.toString());
            ((ButtonBase) find(NEW_SCAN, "#startButton")).fire();
            return null;
        });
        waitUntil("the scan is finished", () -> find(NEW_SCAN, "#resultPanel").isVisible());
        ApplicationServices services = ApplicationServices.open(dataFolder());
        Thread.currentThread().interrupt(); // Cancels the scan as soon as it starts.
        assertThrows(ScanCancelledException.class, () -> services
                .scanRunner(ScanOptions.defaults())
                .run(project.toString(), new ScanListener() {
                    @Override
                    public void onDiscovery(int filesExamined) {
                        // Progress is not needed here.
                    }

                    @Override
                    public void onAnalysis(int filesAnalysed, int totalFiles, int findings) {
                        // Progress is not needed here.
                    }
                }, () -> { }));
        assertTrue(Thread.interrupted());

        navigate("#historyButton");
        waitUntil("both scans are listed", () -> scans().getItems().size() == 2);
        assertEquals(ScanStatus.CANCELLED, onFx(() -> scans().getItems().getFirst().status()));
        for (int row : new int[] {0, 1}) {
            onFx(() -> {
                scans().getSelectionModel().select(row);
                return null;
            });
            assertEquals(row == 0, onFx(() -> find(HISTORY, "#viewButton").isDisabled()));
            assertEquals(row == 0, onFx(() -> find(HISTORY, "#reportButton").isDisabled()));
            assertFalse(onFx(() -> find(HISTORY, "#deleteButton").isDisabled()));
        }
    }

    @Test
    void comparesEachScanWithTheCompletedOneBeforeIt() {
        ScanSummary oldest = summary(1, 1, ScanStatus.COMPLETED, 5);
        ScanSummary otherProject = summary(2, 2, ScanStatus.COMPLETED, 9);
        ScanSummary stopped = summary(3, 1, ScanStatus.CANCELLED, 0);
        ScanSummary newest = summary(4, 1, ScanStatus.COMPLETED, 3);

        assertEquals(Map.of(4L, -2), HistoryController.findChanges(
                List.of(newest, stopped, otherProject, oldest)));
    }

    private static ScanSummary summary(long id, long project, ScanStatus status, int critical) {
        return new ScanSummary(id, project, "shop", status, Instant.EPOCH, Instant.EPOCH, 1, 0, 0,
                0, Map.of(Severity.CRITICAL, critical));
    }

    @Test
    void showsPreviousDecisions() throws Exception {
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
        click(REMEDIATION, "#activityButton");

        TableView<?> activity = (TableView<?>) find(REMEDIATION, "#activityTable");
        waitUntil("the decision is listed", () -> activity.getItems().size() == 1);
        AuditEntry entry = (AuditEntry) onFx(() -> activity.getItems().getFirst());
        assertEquals("shop", entry.project());
        assertTrue(entry.detail().endsWith("set to Resolved"));
        assertTrue(onFx(activity::isVisible));
        assertFalse(onFx(() -> find(REMEDIATION, "#splitPane").isVisible()));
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

    @Test
    void startsANewHistoryOnlyAfterConfirmation() throws Exception {
        Files.createDirectory(dataFolder());
        Path database = Files.writeString(dataFolder().resolve("leaklens.db"),
                "not a database ".repeat(99));
        openWindowWithoutWaiting();
        waitUntil("the problem is explained", () -> scene.lookup("#startupActions").isVisible());
        assertTrue(onFx(() -> scene.lookup("#newHistoryButton").isVisible()));

        for (boolean confirmed : new boolean[] {false, true}) {
            answer = confirmed;
            onFx(() -> {
                ((ButtonBase) scene.lookup("#newHistoryButton")).fire();
                return null;
            });
            if (!confirmed) {
                assertTrue(Files.readString(database).startsWith("not a database"));
            }
        }

        waitUntil("the dashboard opens", () -> !scene.lookup("#navigation").isDisabled());
    }

    @Test
    void resetsAllSettingsOnlyAfterConfirmation() throws Exception {
        openWindow();
        onFx(() -> {
            themeChoice().setValue(new Choice<>(Theme.LIGHT.displayName(), Theme.LIGHT));
            ((TextInputControl) find(SETTINGS, "#sizeField")).setText("9");
            return null;
        });
        click(SETTINGS, "#saveButton");
        waitUntil("the settings are saved", () ->
                ((Label) find(SETTINGS, "#status")).getText().startsWith("Saved."));

        click(SETTINGS, "#resetButton");
        assertEquals("Reset all settings?", question);
        assertEquals("9", onFx(() -> ((TextInputControl) find(SETTINGS, "#sizeField")).getText()));
        answer = true;
        click(SETTINGS, "#resetButton");
        waitUntil("the user is told", () -> notificationText().equals("Settings reset"));

        assertEquals("5", onFx(() -> ((TextInputControl) find(SETTINGS, "#sizeField")).getText()));
        assertEquals(1, onFx(() -> scene.getStylesheets().size()), "the dark theme is shown");
        assertEquals(List.of(), onFx(controller::findLosses));
        Settings saved = ApplicationServices.openSettings(new DataFolder(dataFolder())).current();
        assertEquals(Settings.defaults(), saved, "a restart uses the original settings too");
    }

    @Test
    void showsWhereTheDatabaseIsAndFactsAboutTheApplication() throws Exception {
        openWindow();

        assertEquals(dataFolder().resolve("leaklens.db").toString(),
                text(SETTINGS, "#databaseFile"));
        assertTrue(text(SETTINGS, "#version").matches("\\d+\\.\\d+\\.\\d+.*"));
        assertTrue(text(SETTINGS, "#runtime").matches("Java 21\\S*, JavaFX 21\\S*"));
    }

    @Test
    void opensScreensWithTheKeyboard() throws Exception {
        openWindow();
        press("Shortcut+6");
        assertTrue(onFx(() -> screen(COMPARISON).isVisible()), "the sixth button in the sidebar");
        press("Shortcut+N");
        assertTrue(onFx(() -> screen(NEW_SCAN).isVisible()));
        press("F5");
        assertTrue(onFx(() -> screen(NEW_SCAN).isVisible()));
    }

    private void press(String shortcut) throws Exception {
        onFx(() -> {
            scene.getAccelerators().get(KeyCombination.valueOf(shortcut)).run();
            return null;
        });
    }

    @Test
    void remembersTheChosenThemeWithoutSavingOtherFields() throws Exception {
        openWindow();
        assertEquals(1, onFx(() -> scene.getStylesheets().size()));
        onFx(() -> {
            ((TextInputControl) find(SETTINGS, "#sizeField")).setText("9");
            themeChoice().setValue(new Choice<>(Theme.LIGHT.displayName(), Theme.LIGHT));
            return null;
        });

        assertTrue(onFx(() -> scene.getStylesheets().getLast().endsWith("light.css")));
        waitUntil("the theme is saved", () -> controller.savedTheme() == Theme.LIGHT);
        onFx(() -> {
            controller.shutdown();
            return null;
        });
        openWindow();
        assertTrue(onFx(() -> scene.getStylesheets().getLast().endsWith("light.css")));
        assertEquals("5", onFx(() -> ((TextInputControl) find(SETTINGS, "#sizeField")).getText()));
    }

    @Test
    void warnsBeforeClosingOnlyIfSomethingWouldBeLost() throws Exception {
        openWindow();
        assertEquals(List.of(), onFx(controller::findLosses));
        // Checked in the same action that starts the scan, so it cannot have finished yet.
        assertTrue(onFx(() -> {
            ((TextField) find(NEW_SCAN, "#folderField")).setText(project.toString());
            ((ButtonBase) find(NEW_SCAN, "#startButton")).fire();
            return controller.findLosses();
        }).getFirst().contains("scan is still running"));
        waitUntil("the scan is finished", () -> find(NEW_SCAN, "#resultPanel").isVisible());
        assertEquals(List.of(), onFx(controller::findLosses));

        navigate("#findingsButton");
        waitUntil("the findings are listed", () -> findings().getItems().size() == 2);
        select(0);
        editDecision(FindingStatus.UNDER_REVIEW, "Rotated on Monday");
        select(1); // An unsaved change still counts when another finding is shown.
        assertTrue(onFx(controller::findLosses).getFirst().contains("status or note"));

        onFx(() -> {
            ((TextInputControl) find(SETTINGS, "#sizeField")).setText("9");
            return null;
        });
        assertEquals(2, onFx(controller::findLosses).size());
    }

    @Test
    void tellsTheUserAboutAScanThatEndedOnAnotherScreen() throws Exception {
        openWindow();
        scan(project.toString());
        assertEquals("", onFx(this::notificationText), "the screen itself shows the result");
        onFx(() -> {
            ((ButtonBase) find(NEW_SCAN, "#startButton")).fire();
            ((ButtonBase) scene.lookup("#settingsButton")).fire();
            return null;
        });
        waitUntil("the user is told",
                () -> notificationText().contains("shop finished: 2 potential"));

        onFx(() -> {
            ((ButtonBase) scene.lookup("#notifications").lookup(".button")).fire();
            return null;
        });
        assertTrue(onFx(() -> screen(NEW_SCAN).isVisible()));
        assertEquals("", onFx(this::notificationText));
    }

    @Test
    void confirmsADecisionThatLeavesTheList() throws Exception {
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

        waitUntil("the user is told", () -> notificationText().endsWith("set to Resolved"));
    }

    @Test
    void reportsAnUnexpectedErrorWithoutItsMessage() throws Exception {
        openWindow();
        PrintStream console = System.err;
        ByteArrayOutputStream printed = new ByteArrayOutputStream();
        System.setErr(new PrintStream(printed, true, StandardCharsets.UTF_8));
        try {
            for (int i = 0; i < 5; i++) {
                controller.reportUnexpected(new IllegalStateException(SyntheticSecrets.PASSWORD));
            }
        } finally {
            System.setErr(console);
        }

        assertTrue(onFx(this::notificationText).startsWith("Something unexpected went wrong."));
        assertTrue(printed.toString(StandardCharsets.UTF_8).contains("IllegalStateException"));
        assertFalse(printed.toString(StandardCharsets.UTF_8).contains(SyntheticSecrets.PASSWORD));
        assertFalse(onFx(() -> scene.lookup("#navigation").isDisabled()), "the window still works");
    }

    @Test
    void tellsDefectsFromProblemsTheUserCanSolve() {
        assertTrue(ErrorText.isUnexpected(new IllegalStateException()));
        assertTrue(ErrorText.isUnexpected(new ScanFailedException("x", new StackOverflowError())));
        assertFalse(ErrorText.isUnexpected(new ScanFailedException("x", new IOException())));
        assertFalse(ErrorText.isUnexpected(new ScanCancelledException()));
    }

    @Test
    void explainsDamagedSettingsWhenTheApplicationStarts() throws Exception {
        Files.createDirectory(dataFolder());
        Files.writeString(dataFolder().resolve("settings.properties"), "scan.maxFileSizeMb=many");
        openWindow();

        assertTrue(onFx(this::notificationText).contains("default settings are in use"));
    }

    @Test
    void pressingEnterInAConfirmationLosesNothing() throws Exception {
        openWindow();
        onFx(() -> {
            Stage window = new Stage();
            window.setScene(scene);
            ButtonType confirm = new ButtonType("Delete");
            ButtonType cancel = ButtonType.CANCEL;
            Alert alert = Dialogs.create(window, "Delete it?", "It is gone.", confirm, cancel);

            assertFalse(((Button) alert.getDialogPane().lookupButton(confirm)).isDefaultButton());
            assertTrue(((Button) alert.getDialogPane().lookupButton(cancel)).isDefaultButton());
            assertEquals(scene.getStylesheets(), alert.getDialogPane().getStylesheets());
            return null;
        });
    }

    @SuppressWarnings("unchecked")
    private ComboBox<Choice<Theme>> themeChoice() {
        return (ComboBox<Choice<Theme>>) find(SETTINGS, "#themeChoice");
    }

    /** The text of all notifications, or empty text if there are none. */
    private String notificationText() {
        return ((Pane) scene.lookup("#notifications")).getChildren().stream()
                .map(message -> ((Label) message.lookup(".label")).getText())
                .collect(Collectors.joining("\n"));
    }

    private Path dataFolder() {
        return folder.resolve("data");
    }

    private void openWindowWithoutWaiting() throws Exception {
        controller = new MainController(new DataFolder(dataFolder()),
                new DataFolder(folder.resolve("earlier")), (asked, explanation, action, cancel) -> {
            question = asked;
            return answer;
        });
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
