package com.leaklens.controller;

import static com.leaklens.SyntheticRepository.git;
import static com.leaklens.controller.FxTestSupport.onFx;
import static com.leaklens.controller.FxTestSupport.waitUntil;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.leaklens.LeakLensApp;
import com.leaklens.SyntheticRepository;
import com.leaklens.SyntheticSecrets;
import com.leaklens.service.DataFolder;

import javafx.geometry.Bounds;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.ButtonBase;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.Labeled;
import javafx.scene.control.ListView;
import javafx.scene.control.TableView;
import javafx.scene.control.TextInputControl;
import javafx.scene.control.ToggleButton;
import javafx.scene.input.KeyCombination;
import javafx.scene.layout.Pane;
import javafx.scene.shape.CubicCurve;
import javafx.scene.text.Text;

/** Uses the forensic screens with a real repository, the way a person would. */
class ForensicsViewTest {

    private static final int OVERVIEW = 8;
    private static final int REPLAY = 9;
    private static final int LINEAGE = 10;
    private static final int RADIUS = 11;
    private static final int CLOSURE = 12;
    private static final int CASEBOOK = 13;
    private static final List<String> BUTTONS = List.of("#overviewButton", "#replayButton",
            "#lineageButton", "#radiusButton", "#closureButton", "#casebookButton");
    private static final String SECRET = SyntheticSecrets.RANDOM_TEXT;

    @TempDir
    private Path folder;
    private Path project;
    private MainController controller;
    private Scene scene;

    @BeforeAll
    static void startJavaFx() throws Exception {
        FxTestSupport.start();
    }

    @AfterEach
    void closeWindow() throws Exception {
        if (controller != null) {
            run(controller::shutdown);
        }
    }

    @Test
    void explainsEveryScreenBeforeTheFirstInvestigation() throws Exception {
        project = Files.createDirectory(folder.resolve("plain"));
        openWindow();
        for (int i = 0; i < BUTTONS.size(); i++) {
            int screen = OVERVIEW + i;
            navigate(BUTTONS.get(i));
            assertTrue(onFx(() -> find(screen, "#emptyPanel").isVisible()));
            assertFalse(onFx(() -> find(screen, "#contentPanel").isVisible()));
        }

        run(() -> {
            field(OVERVIEW, "#folderField").setText(project.toString());
            button(OVERVIEW, "#startButton").fire();
        });
        waitUntil("the missing repository is explained",
                () -> !label(OVERVIEW, "#message").getText().isEmpty());
        assertTrue(text(OVERVIEW, "#message").contains("Git"));
    }

    @Test
    void showsOnlyWhatIsInTheRepository() throws Exception {
        createRepository();
        openWindow();
        investigate();

        assertEquals("2", text(OVERVIEW, "#totalCount"));
        assertEquals("2", text(OVERVIEW, "#currentCount"));
        assertEquals("2", text(OVERVIEW, "#openCount"));
        assertEquals("", text(OVERVIEW, "#gapsLabel"));
        assertTrue(text(OVERVIEW, "#scopeLabel").contains("3 commits"));

        navigate("#replayButton");
        assertEquals("Event 1 of 3", text(REPLAY, "#stepLabel"));
        assertEquals("Introduced", text(REPLAY, "#eventLabel"));
        assertTrue(onFx(() -> button(REPLAY, "#previousButton").isDisabled()));
        run(() -> button(REPLAY, "#nextButton").fire());
        assertEquals("Moved from another file", text(REPLAY, "#eventLabel"));
        assertTrue(text(REPLAY, "#reachedLabel").contains("2 files"));
        assertTrue(text(REPLAY, "#nowLabel").contains("config/app.properties:1"));
        run(() -> {
            button(REPLAY, "#lastButton").fire();
            button(REPLAY, "#playButton").fire();
        });
        assertEquals("Pause", onFx(() -> button(REPLAY, "#playButton").getText()));
        assertEquals("Event 1 of 3", text(REPLAY, "#stepLabel"), "it starts again");
        run(() -> button(REPLAY, "#playButton").fire());

        navigate("#lineageButton");
        List<String> nodes = onFx(() -> screen(LINEAGE).lookupAll(".lineage-node").stream()
                .map(node -> ((ToggleButton) node).getText()).sorted().toList());
        assertTrue(nodes.containsAll(List.of("config/app.properties", "app.properties", "main")),
                nodes.toString());
        // Three events, two files, the other credential in one of them, and one branch.
        assertEquals(7, onFx(() -> screen(LINEAGE).lookupAll(".lineage-link").stream()
                .filter(CubicCurve.class::isInstance).count()));
        run(() -> screen(LINEAGE).lookupAll(".lineage-node").stream().map(ToggleButton.class::cast)
                .filter(node -> node.getText().equals("main")).findFirst().orElseThrow().fire());
        assertTrue(text(LINEAGE, "#linksLabel").contains("In the newest commit of"));

        navigate("#radiusButton");
        assertEquals(7, onFx(() -> ((Pane) find(RADIUS, "#factorList")).getChildren().size()));
        assertEquals(List.of("config/app.properties:1"),
                onFx(() -> List.copyOf(((ListView<?>) find(RADIUS, "#evidenceList")).getItems())));
        assertTrue(text(RADIUS, "#disclaimer").contains("does not show whether anyone outside"));
    }

    @Test
    void closesACaseWithProof() throws Exception {
        createRepository();
        openWindow();
        investigate();
        navigate("#closureButton");
        assertTrue(text(CLOSURE, "#blockedLabel").contains("rotated"));
        assertEquals(null, onFx(() -> find(CLOSURE, "#step-CLOSED")));

        run(() -> field(CLOSURE, "#noteField").setText("The value was " + SECRET));
        step("ROTATION_ATTESTED");
        waitUntil("the note is refused", () -> !label(CLOSURE, "#stepMessage").getText().isEmpty());
        assertEquals("Not stated", text(CLOSURE, "#rotationLabel"));
        assertTrue(onFx(controller::findLosses).getFirst().contains("note or reason"));
        run(() -> field(CLOSURE, "#noteField").setText("Replaced on Monday"));
        step("ROTATION_ATTESTED");
        waitUntil("the statement is shown",
                () -> label(CLOSURE, "#rotationLabel").getText().equals("Stated by you"));
        assertEquals("", onFx(() -> field(CLOSURE, "#noteField").getText()));

        Files.writeString(project.resolve("config/app.properties"), "db.host=localhost\n");
        git(project, "commit", "-q", "-a", "-m", "clean");
        run(() -> button(CLOSURE, "#againButton").fire());
        waitUntil("the absence is verified",
                () -> label(CLOSURE, "#currentLabel").getText().equals("Verified absent"));
        assertEquals("Present", text(CLOSURE, "#historyLabel"));
        navigate("#closureButton");
        run(() -> field(CLOSURE, "#noteField").setText("The old value no longer works"));
        step("CLOSED");
        waitUntil("the case is closed",
                () -> label(CLOSURE, "#nextLabel").getText().startsWith("Closed, history remains"));

        navigate("#casebookButton");
        assertEquals("Closed, history remains", text(CASEBOOK, "#stateLabel"));
        Path report = folder.resolve("case.csv");
        run(() -> controller.casebook().export(report));
        waitUntil("the report is saved",
                () -> label(CASEBOOK, "#exportMessage").getText().startsWith("Saved"));
        assertTrue(Files.size(report) > 0);
    }

    @Test
    void keepsATypedNoteWithItsCase() throws Exception {
        createRepository();
        openWindow();
        investigate();
        navigate("#casebookButton");
        TableView<?> cases = (TableView<?>) find(CASEBOOK, "#table");
        String first = text(CASEBOOK, "#titleLabel");
        run(() -> {
            field(CASEBOOK, "#noteField").setText("About the first");
            cases.getSelectionModel().clearAndSelect(
                    1 - cases.getSelectionModel().getSelectedIndex());
        });
        waitUntil("the other case is shown",
                () -> !label(CASEBOOK, "#titleLabel").getText().equals(first));
        assertEquals("", onFx(() -> field(CASEBOOK, "#noteField").getText()));
        assertEquals(1, onFx(controller::findLosses).size());
    }

    @Test
    void savesNothingWhenCancelled() throws Exception {
        createRepository();
        openWindow();
        navigate("#overviewButton");
        run(() -> {
            field(OVERVIEW, "#folderField").setText(project.toString());
            button(OVERVIEW, "#startButton").fire();
            assertTrue(controller.findLosses().getFirst().contains("investigation"));
            button(OVERVIEW, "#cancelButton").fire();
        });
        waitUntil("it stops", () -> label(OVERVIEW, "#message").getText().contains("cancelled"));
        navigate("#overviewButton");
        assertTrue(onFx(() -> find(OVERVIEW, "#emptyPanel").isVisible()));
    }

    /** Also checks the sidebar, whose last buttons must be reachable in the smallest window. */
    @Test
    void showsAllTextInTheSmallestWindow() throws Exception {
        createRepository();
        openWindow();
        investigate();
        for (double[] size : new double[][] {{1220, 780}, {1064, 621}}) {
            for (int i = 0; i < BUTTONS.size(); i++) {
                navigate(BUTTONS.get(i));
                run(() -> scene.getRoot().resize(size[0], size[1]));
                layout();
                layout();
                int screen = OVERVIEW + i;
                assertEquals(List.of(), onFx(() -> findCutOffText(screen(screen))),
                        BUTTONS.get(i) + " at " + size[0]);
                assertEquals(List.of(), onFx(() -> findCutOffText(scene.lookup(".sidebar"))));
                navigate("#dashboardButton");
                navigate(BUTTONS.get(i));
                assertTrue(onFx(() -> isInSidebar(BUTTONS.get(screen - OVERVIEW))));
            }
        }
        run(() -> ((ToggleButton) scene.lookup("#forensicsToggle")).fire());
        assertFalse(onFx(() -> scene.lookup("#forensicsNavigation").isVisible()));
        run(() -> scene.getAccelerators().get(KeyCombination.valueOf("Shortcut+Shift+3")).run());
        assertTrue(onFx(() -> screen(LINEAGE).isVisible()));
        assertTrue(onFx(() -> scene.lookup("#forensicsNavigation").isVisible()),
                "the open screen is visible in the sidebar");
    }

    private boolean isInSidebar(String button) {
        Node node = scene.lookup(button);
        Bounds place = node.localToScene(node.getLayoutBounds());
        Node visible = scene.lookup(".navigation-scroll");
        return visible.localToScene(visible.getLayoutBounds()).contains(
                place.getCenterX(), place.getCenterY());
    }

    private static List<String> findCutOffText(Node parent) {
        List<String> problems = new ArrayList<>();
        for (String selector : List.of(".label", ".button", ".toggle-button", ".check-box")) {
            for (Node node : parent.lookupAll(selector)) {
                if (!(node instanceof Labeled labeled) || labeled.getText() == null
                        || labeled.getText().isEmpty() || !Views.isShown(node)
                        || isInsideControl(node)) {
                    continue;
                }
                Text shown = (Text) labeled.lookup(".text");
                if (shown == null || !shown.getText().replaceAll("\\s", "")
                        .equals(labeled.getText().replaceAll("\\s", ""))) {
                    problems.add(labeled.getText());
                }
            }
        }
        return problems;
    }

    /** Cells, lists and nodes of the graph have tooltips for text that does not fit. */
    private static boolean isInsideControl(Node node) {
        if (node.getStyleClass().contains("lineage-node")) {
            return true;
        }
        for (Node current = node; current != null; current = current.getParent()) {
            if (current instanceof TableView || current instanceof ComboBox
                    || current instanceof ListView) {
                return true;
            }
        }
        return false;
    }

    private void createRepository() throws Exception {
        project = folder.resolve("shop");
        SyntheticRepository repository = new SyntheticRepository(project);
        repository.commit("main", "app.properties", "db.password=" + SECRET + "\n");
        repository.commit("main", "app.properties", SyntheticRepository.DELETED,
                "config/app.properties", "db.password=" + SECRET + "\n");
        repository.commit("main", "config/app.properties", "db.password=" + SECRET
                + "\nsmtp.password=" + SyntheticSecrets.PASSWORD + "\n");
        repository.create();
    }

    private void investigate() throws Exception {
        navigate("#overviewButton");
        run(() -> {
            field(OVERVIEW, "#folderField").setText(project.toString());
            button(OVERVIEW, "#startButton").fire();
        });
        waitUntil("the investigation is shown",
                () -> find(OVERVIEW, "#contentPanel").isVisible());
        layout();
    }

    private void step(String kind) throws Exception {
        run(() -> button(CLOSURE, "#step-" + kind).fire());
    }

    private void openWindow() throws Exception {
        controller = new MainController(new DataFolder(folder.resolve("data")),
                new DataFolder(folder.resolve("earlier")),
                (question, explanation, action, cancel) -> true);
        scene = onFx(() -> LeakLensApp.createMainScene(controller));
        layout(); // A scroll pane has no content to look up before this.
        waitUntil("the application has started", () -> !scene.lookup("#navigation").isDisabled());
        layout();
    }

    /** Opens a screen, and waits until its data has been loaded. */
    private void navigate(String button) throws Exception {
        run(() -> ((ButtonBase) scene.lookup(button)).fire());
        controller.waitForBackground();
        layout();
    }

    private void layout() throws Exception {
        run(() -> {
            scene.getRoot().applyCss();
            scene.getRoot().layout();
        });
    }

    private void run(Runnable action) throws Exception {
        onFx((Callable<Void>) () -> {
            action.run();
            return null;
        });
    }

    private Node screen(int index) {
        return ((Pane) scene.lookup("#content")).getChildren().get(index);
    }

    private Node find(int screen, String id) {
        return screen(screen).lookup(id);
    }

    private Label label(int screen, String id) {
        return (Label) find(screen, id);
    }

    private ButtonBase button(int screen, String id) {
        return (ButtonBase) find(screen, id);
    }

    private TextInputControl field(int screen, String id) {
        return (TextInputControl) find(screen, id);
    }

    private String text(int screen, String id) throws Exception {
        return onFx(() -> label(screen, id).getText());
    }
}
