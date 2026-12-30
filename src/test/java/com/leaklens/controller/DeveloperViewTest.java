package com.leaklens.controller;

import static com.leaklens.controller.FxTestSupport.onFx;
import static com.leaklens.controller.FxTestSupport.waitUntil;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.leaklens.LeakLensApp;
import com.leaklens.SyntheticRepository;
import com.leaklens.SyntheticSecrets;
import com.leaklens.service.ApplicationServices;
import com.leaklens.service.DataFolder;

import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBase;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.Labeled;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.input.Clipboard;
import javafx.scene.layout.Pane;
import javafx.scene.text.Text;

/** Uses Developer Mode the way a person would, without opening a window. */
class DeveloperViewTest {

    private static final String BASELINE = "version: 1\nbaseline: .leaklens-baseline.json\n";

    @TempDir
    private Path folder;
    private Path project;
    private MainController controller;
    private Scene scene;
    private String question;
    private boolean answer = true;

    @BeforeAll
    static void startJavaFx() throws Exception {
        FxTestSupport.start();
    }

    @BeforeEach
    void createProject() throws Exception {
        project = Files.createDirectory(folder.resolve("shop")).toRealPath();
        write("a.yml", "password: " + SyntheticSecrets.PASSWORD + "\n");
        write("docs/b.yml", "token: " + SyntheticSecrets.GITHUB_TOKEN + "\n");
    }

    @AfterEach
    void closeWindow() throws Exception {
        if (controller != null) {
            run(controller::shutdown);
        }
    }

    @Test
    void showsWhatBecameOfEveryFinding() throws Exception {
        openWindow();
        assertTrue(onFx(() -> find("#emptyPanel").isVisible()));
        check();
        assertEquals(List.of("2", "0", "0", "0", "-"), counts());
        select(0);
        assertTrue(facts().contains("In no other place"));

        answer = false;
        click("#baselineButton");
        assertEquals("Update the baseline?", question);
        assertFalse(Files.exists(project.resolve(".leaklens-baseline.json")));
        answer = true;
        click("#baselineButton");
        waitUntil("the baseline is saved", () -> text("#message").contains("now has 2 findings"));
        assertEquals(BASELINE, onFx(() -> Clipboard.getSystemClipboard().getString()));
        write(".leaklens.yml", BASELINE);
        check();
        assertEquals(List.of("0", "2", "0", "0", "-"), counts());

        write("a.yml", "name: shop\n");
        write("c.yml", "password: " + SyntheticSecrets.PASSWORD + "\n");
        check();
        assertEquals(List.of("1", "1", "1", "0", "-"), counts());
        write("d.yml", "password: " + SyntheticSecrets.PASSWORD + "\n");
        check();
        select(0);
        assertTrue(facts().contains("Also in d.yml:1"), facts());
        Files.delete(project.resolve("d.yml"));
        check();
        assertEquals(List.of("New c.yml:1", "Existing docs/b.yml:1", "Resolved a.yml"), rows());
        assertTrue(text("#noticeLabel").contains("1 finding in the baseline no longer exists"));

        // Nobody looks into the folder any more, so nobody can say that the finding is gone.
        write(".leaklens.yml", BASELINE + "exclude: {directories: [docs]}\n");
        check();
        assertEquals(List.of("New c.yml:1", "Resolved a.yml", "Not checked docs/b.yml"), rows());
        select(2);
        assertTrue(onFx(() -> find("#openButton").isDisabled()));
        assertFalse(onFx(() -> find("#suppressPanel").isVisible()));

        click("#baselineButton");
        waitUntil("the baseline is used at once", () -> isIdle() && text("#newCount").equals("0")
                && text("#existingCount").equals("1"));
        assertTrue(ApplicationServices.open(folder.resolve("data")).history().findRecentScans(9)
                .isEmpty(), "the scan history is not changed");
    }

    @Test
    void preparesASuppressionThatWorks() throws Exception {
        openWindow();
        check();
        select(0);
        click("#suppressButton");
        assertEquals("Say why this is not a problem.", text("#actionMessage"));

        run(() -> field("#reasonField").setText("It is " + SyntheticSecrets.GITHUB_TOKEN));
        click("#suppressButton");
        assertFalse(text("#actionMessage").startsWith("Copied"), "a credential is refused");
        run(() -> field("#reasonField").setText("Example \"value\" \\ in the manual: # 1"));
        click("#suppressButton");
        assertTrue(text("#actionMessage").contains("Create the file .leaklens.yml"));
        assertFalse(Files.exists(project.resolve(".leaklens.yml")), "a person has to do that");
        write(".leaklens.yml", onFx(() -> Clipboard.getSystemClipboard().getString()));
        check();
        assertEquals(List.of("1", "0", "0", "1", "-"), counts());

        select(1);
        assertTrue(text("#suppressionLabel").startsWith("Line 3 of .leaklens.yml. It has no end."));
        assertFalse(onFx(() -> find("#suppressPanel").isVisible()));

        // The second entry goes below the first one.
        select(0);
        run(() -> field("#reasonField").setText("Another one"));
        click("#suppressButton");
        write(".leaklens.yml", Files.readString(project.resolve(".leaklens.yml"))
                + onFx(() -> Clipboard.getSystemClipboard().getString()));
        check();
        assertEquals(List.of("0", "0", "0", "2", "-"), counts());
    }

    @Test
    void neverLooksCleanWithoutACompleteCheck() throws Exception {
        write("a.yml", "name: shop\n");
        write("docs/b.yml", "x".repeat(6_000_000));
        openWindow();
        check();
        assertTrue(text("#coverageLabel").startsWith("Incomplete: 1 file examined"));
        assertTrue(text("#coverageLabel").contains("docs/b.yml"));
        assertEquals("Nothing in the files that were examined",
                onFx(() -> ((Label) table().getPlaceholder()).getText()));

        // An earlier result must not look like the one of a check that failed.
        write(".leaklens.yml", "version: 2\n");
        click("#checkButton");
        waitUntil("the mistake is explained", () -> text("#message").contains("line 1"));
        assertFalse(onFx(() -> find("#contentPanel").isVisible()));
        Files.delete(project.resolve(".leaklens.yml"));
        run(() -> {
            button("#checkButton").fire();
            assertTrue(controller.findLosses().getFirst().contains("Developer Mode"));
            button("#cancelButton").fire();
        });
        waitUntil("it stops", () -> text("#message").contains("cancelled"));
        assertFalse(onFx(() -> find("#contentPanel").isVisible()));
    }

    @Test
    void recognisesCredentialsInTheGitHistory() throws Exception {
        project = folder.resolve("repository");
        SyntheticRepository repository = new SyntheticRepository(project);
        repository.commit("main", "old.yml", "password: " + SyntheticSecrets.PASSWORD + "\n");
        repository.create();
        write("new.yml", "token: " + SyntheticSecrets.GITHUB_TOKEN + "\n");
        openWindow();
        check();
        assertEquals("-", text("#historyCount"));
        assertTrue(text("#historyLabel").contains("not investigated yet"));

        click("#investigateButton");
        waitUntil("the investigation is done", () -> scene.lookup("#startButton") != null
                && screen(8).lookup("#contentPanel").isVisible());
        open();
        waitUntil("the result is updated", () -> text("#historyCount").equals("1"));
        select(rows().indexOf("New old.yml:1"));
        assertFalse(onFx(() -> find("#forensicsButton").isDisabled()));
        click("#forensicsButton");
        waitUntil("the replay is shown", () -> screen(9).isVisible()
                && screen(9).lookup("#contentPanel").isVisible());
    }

    @Test
    void neverShowsACredential() throws Exception {
        write(SyntheticSecrets.GITHUB_TOKEN + ".yml", "password: x7Kp2mQ9\n");
        openWindow();
        check();
        for (int i = 0; i < 3; i++) {
            select(i);
            String shown = String.join("\n", onFx(() -> texts(screen())));
            assertTrue(shown.contains("LL-"));
            for (String secret : List.of(SyntheticSecrets.PASSWORD, SyntheticSecrets.GITHUB_TOKEN,
                    "x7Kp2mQ9")) {
                assertFalse(shown.contains(secret));
            }
        }
        int hidden = rows().stream().filter(row -> row.contains("\u2022")).map(rows()::indexOf)
                .findFirst().orElseThrow();
        select(hidden);
        assertTrue(onFx(() -> find("#openButton").isDisabled()), "the name shown is not the real one");
    }

    @Test
    void filtersAndFitsTheSmallestWindow() throws Exception {
        write(".leaklens.yml", "version: 1\nseverity: {github-token: low}\n");
        openWindow();
        check();
        select(0);
        for (double[] size : new double[][] {{1220, 780}, {1064, 621}}) {
            run(() -> scene.getRoot().resize(size[0], size[1]));
            layout();
            layout();
            assertEquals(List.of(), onFx(() -> cutOff(screen())), "at " + size[0]);
        }
        run(() -> ((ComboBox<?>) find("#stateChoice")).getSelectionModel().select(1));
        assertEquals(2, rows().size());
        run(() -> field("#searchField").setText("GITHUB"));
        assertEquals(List.of("New docs/b.yml:1"), rows());
    }

    private void openWindow() throws Exception {
        controller = new MainController(new DataFolder(folder.resolve("data")),
                new DataFolder(folder.resolve("earlier")),
                (text, explanation, action, cancel) -> {
                    question = text;
                    return answer;
                });
        scene = onFx(() -> LeakLensApp.createMainScene(controller));
        layout();
        waitUntil("the application has started", () -> !scene.lookup("#navigation").isDisabled());
        layout();
        open();
        run(() -> field("#folderField").setText(project.toString()));
    }

    private void open() throws Exception {
        run(() -> ((ButtonBase) scene.lookup("#developerButton")).fire());
        controller.waitForBackground();
        layout();
    }

    private void check() throws Exception {
        click("#checkButton");
        waitUntil("the check is done", this::isIdle);
        assertEquals("", text("#message"));
        assertTrue(onFx(() -> find("#contentPanel").isVisible()));
        layout();
    }

    private boolean isIdle() {
        return !find("#checkButton").isDisabled();
    }

    private void click(String id) throws Exception {
        run(() -> button(id).fire());
        controller.waitForBackground();
        layout();
    }

    private void select(int row) throws Exception {
        run(() -> table().getSelectionModel().clearAndSelect(row));
        layout();
    }

    private List<String> counts() throws Exception {
        return Stream.of("#newCount", "#existingCount", "#resolvedCount", "#suppressedCount",
                "#historyCount").map(this::text).toList();
    }

    private String facts() throws Exception {
        return String.join("\n", onFx(() -> texts((Node) find("#facts"))));
    }

    private List<String> rows() throws Exception {
        return onFx(() -> table().getItems().stream()
                .map(row -> row.state().displayName() + " " + row.location()).toList());
    }

    /** Labels can be read on any thread. */
    private String text(String id) {
        return ((Label) find(id)).getText();
    }

    @SuppressWarnings("unchecked")
    private TableView<DeveloperRow> table() {
        return (TableView<DeveloperRow>) find("#table");
    }

    private TextField field(String id) {
        return (TextField) find(id);
    }

    private Button button(String id) {
        return (Button) find(id);
    }

    private Node find(String id) {
        return screen().lookup(id);
    }

    private Node screen() {
        return screen(14);
    }

    private Node screen(int index) {
        return ((Pane) scene.lookup("#content")).getChildren().get(index);
    }

    private static List<String> texts(Node parent) {
        List<String> texts = new ArrayList<>();
        for (Node node : parent.lookupAll(".text")) {
            texts.add(((Text) node).getText());
        }
        for (Node node : parent.lookupAll(".label")) {
            texts.add(((Labeled) node).getText());
        }
        return texts;
    }

    private static List<String> cutOff(Node parent) {
        List<String> problems = new ArrayList<>();
        for (String selector : List.of(".label", ".button")) {
            for (Node node : parent.lookupAll(selector)) {
                if (node instanceof Labeled labeled && labeled.getText() != null
                        && !labeled.getText().isEmpty() && Views.isShown(node)
                        && !isInTable(node)) {
                    Text shown = (Text) labeled.lookup(".text");
                    if (shown == null || !shown.getText().replaceAll("\\s", "")
                            .equals(labeled.getText().replaceAll("\\s", ""))) {
                        problems.add(labeled.getText());
                    }
                }
            }
        }
        return problems;
    }

    private static boolean isInTable(Node node) {
        for (Node current = node; current != null; current = current.getParent()) {
            if (current instanceof TableView) {
                return true;
            }
        }
        return false;
    }

    private void write(String path, String text) throws Exception {
        Files.createDirectories(project.resolve(path).getParent());
        Files.writeString(project.resolve(path), text);
    }

    private void layout() throws Exception {
        run(() -> {
            scene.getRoot().applyCss();
            scene.getRoot().layout();
        });
    }

    private interface Action {
        void run() throws Exception;
    }

    private static void run(Action action) throws Exception {
        onFx(() -> {
            action.run();
            return null;
        });
    }
}
