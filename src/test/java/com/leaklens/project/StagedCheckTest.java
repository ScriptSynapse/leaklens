package com.leaklens.project;

import static com.leaklens.SyntheticRepository.git;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.leaklens.SyntheticSecrets;
import com.leaklens.analysis.FindingLimit;
import com.leaklens.exception.GitHistoryException;
import com.leaklens.exception.ScanCancelledException;
import com.leaklens.model.Finding;
import com.leaklens.model.SkipReason;
import com.leaklens.scanner.PathExclusions;
import com.leaklens.scanner.ScanOptions;
import com.leaklens.service.SilentListener;

/** Uses real repositories, and Git itself to stage the changes. */
class StagedCheckTest {

    private static final String SECRET = "password: " + SyntheticSecrets.PASSWORD + "\n";
    private static final String OTHER = "api_token: " + SyntheticSecrets.GITHUB_TOKEN + "\n";

    @TempDir
    private Path folder;
    private Path project;

    @BeforeEach
    void createRepository() throws Exception {
        folder = folder.toRealPath();
        project = Files.createDirectory(folder.resolve("project"));
        git(project, "init", "-q", "-b", "main");
        write("old.yml", SECRET);
        write("clean.yml", "a: b\n");
        commitAll();
    }

    @Test
    void checksWhatIsStagedAndNotWhatIsInTheFolder() throws Exception {
        write("a.yml", SECRET);
        git(project, "add", "a.yml");
        write("a.yml", "a: b\n");
        write("clean.yml", SECRET);
        write("untracked.yml", SECRET);

        CheckReport report = check();

        assertEquals(List.of("a.yml:1"), places(report));
        assertEquals(1, report.coverage().filesExamined());
        assertFalse(report.isClean());

        git(project, "add", "a.yml");
        assertTrue(check().isClean());
    }

    @Test
    void isIncompleteIfAFileHasTooManyFindings() throws Exception {
        write("many.yml", SECRET.repeat(FindingLimit.PER_FILE + 1));
        write("other.yml", SECRET);
        git(project, "add", ".");

        CheckReport report = check();

        assertEquals(FindingLimit.PER_FILE + 1, report.findings().size());
        assertFalse(report.coverage().isComplete());
        assertEquals(SkipReason.TOO_MANY_FINDINGS,
                report.coverage().notExamined().getFirst().reason());
        assertEquals(1, report.coverage().filesExamined());
    }

    @Test
    void reportsOnlyWhatIsNewInAFile() throws Exception {
        write("old.yml", "# A new first line\n" + SECRET + OTHER);
        git(project, "add", ".");
        assertEquals(List.of("old.yml:3"), places(check()));

        write("old.yml", "password: " + "another-" + "Secret-7319\n");
        git(project, "add", ".");
        assertEquals(List.of("old.yml:1"), places(check()), "the value changed");

        write("old.yml", "a: b\n" + SECRET);
        write("copy.yml", SECRET);
        git(project, "add", ".");
        assertEquals(List.of("copy.yml:1"), places(check()), "it is new in another file");
    }

    @Test
    void recognisesRenamedAndDeletedFiles() throws Exception {
        write("long.yml", "a: b\n".repeat(50) + SECRET);
        commitAll();
        git(project, "mv", "long.yml", "new name.yml");
        git(project, "rm", "-q", "old.yml");
        CheckReport report = check();
        assertTrue(report.isClean());
        assertEquals(1, report.coverage().filesExamined());

        write("new name.yml", "a: b\n".repeat(50) + SECRET + OTHER);
        git(project, "add", ".");
        assertEquals(List.of("new name.yml:52"), places(check()));
    }

    /** Otherwise a credential could get past the check in two steps. */
    @Test
    void aFileFromAPlaceThatIsNotScannedIsNew() throws Exception {
        write("build/a.yml", SECRET);
        write("notes.unknown", OTHER);
        commitAll();
        git(project, "mv", "build/a.yml", "a.yml");
        git(project, "mv", "notes.unknown", "notes.yml");

        assertEquals(List.of("a.yml:1", "notes.yml:1"),
                places(check()).stream().sorted().toList());
    }

    @Test
    void leavesOutTheSameFilesAsAScanOfTheFolder() throws Exception {
        write("build/a.yml", SECRET);
        write("docs/deep/b.yml", SECRET);
        write("c.unknown", SECRET);
        write("d.yml", "\0" + SECRET);
        write("e.yml", "x".repeat(1_100_000));
        git(project, "add", "-f", ".");

        CheckReport staged = check(Map.of(), 1, "docs");
        CheckReport all = projectCheck(1, "docs").run(project, new SilentListener());

        assertEquals(Map.of(SkipReason.EXCLUDED_DIRECTORY, 1, SkipReason.EXCLUDED_PATH, 1,
                SkipReason.UNSUPPORTED_TYPE, 1, SkipReason.BINARY_CONTENT, 1,
                SkipReason.TOO_LARGE, 1), staged.coverage().leftOut());
        assertFalse(staged.coverage().isComplete());
        assertEquals("e.yml", staged.coverage().notExamined().getFirst().relativePath());
        assertEquals(all.coverage().notExamined(), staged.coverage().notExamined());
    }

    @Test
    void namesAFindingLikeAScanOfTheFolder() throws Exception {
        write("dir/ü a.yml", "a: b\n" + SECRET + OTHER);
        git(project, "rm", "-q", "old.yml");
        git(project, "add", ".");

        assertEquals(projectCheck(5).run(project, new SilentListener()).findings().stream()
                .map(finding -> finding.getPlace().id()).sorted().toList(),
                check().findings().stream().map(finding -> finding.getPlace().id()).sorted().toList());
    }

    @ParameterizedTest
    @ValueSource(strings = {"sha1", "sha256"})
    void worksBeforeTheFirstCommit(String format) throws Exception {
        project = Files.createDirectory(folder.resolve(format));
        git(project, "init", "-q", "-b", "main", "--object-format=" + format);
        CheckReport nothing = check();
        assertTrue(nothing.isClean(), "nothing staged is not a gap");
        assertEquals(0, nothing.coverage().filesExamined());

        write("a.yml", SECRET);
        git(project, "add", ".");
        assertEquals(List.of("a.yml:1"), places(check()));

        commitAll();
        write("a.yml", SECRET + OTHER);
        git(project, "add", ".");
        assertEquals(List.of("a.yml:2"), places(check()));
    }

    @Test
    void aMergeOnlyReportsWhatNeitherSideHas() throws Exception {
        git(project, "checkout", "-q", "-b", "side");
        write("side.yml", SECRET);
        write("clean.yml", "a: side\n" + OTHER);
        commitAll();
        git(project, "checkout", "-q", "main");
        write("clean.yml", "a: main\n");
        commitAll();
        assertThrows(IOException.class, () -> git(project, "merge", "-q", "side"));

        CheckReport conflict = check();
        assertFalse(conflict.coverage().isComplete());
        assertEquals(SkipReason.CONFLICT,
                conflict.coverage().notExamined().getFirst().reason());

        write("clean.yml", "a: both\n" + OTHER);
        git(project, "add", ".");
        CheckReport solved = check();
        assertTrue(solved.isClean());
        assertEquals(1, solved.coverage().filesExamined());

        write("clean.yml", "a: both\n" + OTHER + SECRET);
        git(project, "add", ".");
        assertEquals(List.of("clean.yml:3"), places(check()));
    }

    @Test
    void worksInALinkedWorktree() throws Exception {
        git(project, "worktree", "add", "-q", "../linked", "-b", "linked");
        write("a.yml", SECRET);
        git(project, "add", ".");
        project = folder.resolve("linked");
        assertTrue(check().isClean(), "only the main folder has staged something");

        write("b.yml", OTHER);
        git(project, "add", ".");
        assertEquals(List.of("b.yml:1"), places(check()));
        assertEquals(List.of("b.yml:1"), places(check(Map.of("GIT_INDEX_FILE",
                git(project, "rev-parse", "--absolute-git-dir") + "/index"), 5)));
    }

    /** A downloaded project could otherwise make LEAKLENS open any folder. */
    @Test
    void refusesAGitFolderThatDoesNotBelongToTheProject() throws Exception {
        Path other = Files.createDirectory(folder.resolve("other"));
        git(project, "worktree", "add", "-q", "../linked", "-b", "linked");
        String link = Files.readString(folder.resolve("linked/.git"));
        for (String text : List.of(link, "gitdir: ../project/.git", "gitdir: //server.invalid/x",
                "gitdir: ", "nonsense", "gitdir: \0")) {
            Files.writeString(other.resolve(".git"), text);
            GitHistoryException refusal = assertThrows(GitHistoryException.class,
                    () -> projectCheck(5).runStaged(other, Map.of()));
            assertTrue(refusal.getMessage().contains("elsewhere"), text);
        }
        Files.delete(other.resolve(".git"));
        assertThrows(GitHistoryException.class, () -> projectCheck(5).runStaged(other, Map.of()));
    }

    /** Checking the usual index instead would look at the wrong contents. */
    @Test
    void usesTheIndexThatGitNames() throws Exception {
        write("a.yml", SECRET);
        Files.copy(project.resolve(".git/index"), project.resolve(".git/next-index-1.lock"));
        git(project, "add", ".");
        assertTrue(check(Map.of("GIT_INDEX_FILE", ".git/next-index-1.lock"), 5).isClean());
        assertEquals(1, check(Map.of("GIT_INDEX_FILE", ".git/index"), 5).findings().size());

        Files.copy(project.resolve(".git/index"), folder.resolve("index"));
        for (String name : List.of("../index", folder.resolve("index").toString(),
                "//server.invalid/x/index", "missing/index", ".git/objects/index", "\0")) {
            assertThrows(GitHistoryException.class,
                    () -> check(Map.of("GIT_INDEX_FILE", name), 5), name);
        }
    }

    @Test
    void readsUnusualKindsOfIndex() throws Exception {
        for (int i = 0; i < 30; i++) {
            write("deep/" + i + "/a.yml", "a: " + i + "\n");
        }
        commitAll();
        git(project, "update-index", "--split-index");
        write("a.yml", SECRET);
        git(project, "add", ".");
        assertTrue(Files.list(project.resolve(".git")).anyMatch(
                file -> file.getFileName().toString().startsWith("sharedindex.")));
        assertEquals(List.of("a.yml:1"), places(check()));

        git(project, "update-index", "--no-split-index");
        git(project, "sparse-checkout", "set", "--cone", "--sparse-index", "deep/1");
        assertEquals(List.of("a.yml:1"), places(check()));

        git(project, "sparse-checkout", "disable");
        write("later.yml", SECRET);
        git(project, "add", "-N", "later.yml");
        assertEquals(List.of("a.yml:1"), places(check()), "only its name is staged");
        for (String version : List.of("2", "3", "4")) {
            git(project, "update-index", "--index-version", version);
            assertEquals(List.of("a.yml:1"), places(check()));
        }
    }

    @Test
    void neverPassesIfSomethingIsMissingOrDamaged() throws Exception {
        write("a.yml", SECRET);
        git(project, "add", ".");
        String hash = git(project, "rev-parse", ":a.yml");
        Path object = objectFile(hash);
        byte[] content = Files.readAllBytes(object);
        Files.delete(object);
        CheckReport report = check();
        assertFalse(report.coverage().isComplete());
        assertEquals(SkipReason.UNREADABLE, report.coverage().notExamined().getFirst().reason());
        Files.write(object, content);

        Path index = project.resolve(".git/index");
        byte[] good = Files.readAllBytes(index);
        for (byte[] bad : List.of(new byte[0], "nonsense".repeat(50).getBytes(),
                java.util.Arrays.copyOf(good, good.length / 2))) {
            Files.write(index, bad);
            assertThrows(GitHistoryException.class, this::check);
        }
        Files.write(index, good);

        Files.writeString(project.resolve(".git/MERGE_HEAD"), "--output=x\n");
        assertThrows(GitHistoryException.class, this::check);
        Files.writeString(project.resolve(".git/MERGE_HEAD"), "1".repeat(40) + "\n");
        assertThrows(GitHistoryException.class, this::check);
        Files.delete(project.resolve(".git/MERGE_HEAD"));
        assertEquals(1, check().findings().size());
    }

    @Test
    void anUnreadableOldVersionMakesEverythingNew() throws Exception {
        String hash = git(project, "rev-parse", ":old.yml");
        write("old.yml", SECRET + "a: b\n");
        git(project, "add", ".");
        assertTrue(check().isClean());
        Files.delete(objectFile(hash));

        assertEquals(List.of("old.yml:1"), places(check()));
    }

    @Test
    void runsAndChangesNothingInTheRepository() throws Exception {
        write("a.yml", SECRET);
        write(".gitattributes", "* filter=x diff=x\n");
        git(project, "add", ".");
        String trap = "echo x > '" + folder.resolve("sprung").toString().replace('\\', '/') + "'";
        Files.writeString(project.resolve(".git/config"), String.join("\n", "[core]",
                "fsmonitor = \"" + trap + "\"", "hooksPath = ../hooks", "[diff]",
                "external = \"" + trap + "\"", "[diff \"x\"]", "textconv = \"" + trap + "\"",
                "[filter \"x\"]", "smudge = \"" + trap + "\"", "clean = \"" + trap + "\"", ""));
        for (String hook : List.of("pre-commit", "post-index-change")) {
            Path file = project.resolve(".git/hooks/" + hook);
            Files.createDirectories(file.getParent());
            Files.writeString(file, "#!/bin/sh\n" + trap + "\n");
            file.toFile().setExecutable(true);
        }
        Map<String, String> before = snapshot();

        assertEquals(1, check().findings().size());

        assertFalse(Files.exists(folder.resolve("sprung")));
        assertEquals(before, snapshot());
    }

    /** Often used to share hooks. Other links in the Git folder are still refused. */
    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = "links need special rights there")
    void acceptsLinkedHooks() throws Exception {
        write("a.yml", SECRET);
        write("hooks/pre-commit", "");
        git(project, "add", ".");
        Path hooks = project.resolve(".git/hooks");
        try (var files = Files.walk(hooks)) {
            for (Path file : files.sorted(java.util.Comparator.reverseOrder()).toList()) {
                Files.delete(file);
            }
        }
        Files.createSymbolicLink(hooks, Path.of("../hooks"));
        assertEquals(1, check().findings().size());

        Files.createSymbolicLink(project.resolve("link.yml"), Path.of("old.yml"));
        git(project, "add", ".");
        assertEquals(1, check().coverage().leftOut().get(SkipReason.LINK));

        Files.createSymbolicLink(project.resolve(".git/objects/aa1"), folder);
        assertThrows(GitHistoryException.class, this::check);
    }

    @Test
    void ignoresSubmodules() throws Exception {
        git(project, "update-index", "--add", "--cacheinfo",
                "160000," + git(project, "rev-parse", "HEAD") + ",module.yml");

        CheckReport report = check();

        assertTrue(report.isClean());
        assertEquals(Map.of(SkipReason.NOT_REGULAR_FILE, 1), report.coverage().leftOut());
    }

    @Test
    void canBeCancelled() {
        Thread.currentThread().interrupt();
        try {
            assertThrows(ScanCancelledException.class, this::check);
        } finally {
            Thread.interrupted();
        }
    }

    private CheckReport check() throws Exception {
        return check(Map.of(), 5);
    }

    private CheckReport check(Map<String, String> environment, int megabytes,
            String... exclusions) throws Exception {
        return projectCheck(megabytes, exclusions).runStaged(project, environment);
    }

    private static ProjectCheck projectCheck(int megabytes, String... exclusions) {
        ScanOptions options = ScanOptions.forDevelopers();
        return new ProjectCheck(new ScanOptions(options.extensions(), options.excludedDirectories(),
                megabytes * 1024L * 1024), PathExclusions.of(List.of(exclusions)));
    }

    private static List<String> places(CheckReport report) {
        assertTrue(report.coverage().isComplete());
        return report.findings().stream().map((Finding finding) ->
                finding.getRelativePath() + ":" + finding.getLineNumber()).toList();
    }

    /** Git protects these files, and Windows does not delete a protected file. */
    private Path objectFile(String hash) {
        Path file = project.resolve(".git/objects/" + hash.substring(0, 2) + "/"
                + hash.substring(2));
        assertTrue(file.toFile().setWritable(true));
        return file;
    }

    private void commitAll() throws Exception {
        git(project, "add", "-f", ".");
        git(project, "commit", "-q", "-m", "x");
    }

    private void write(String relativePath, String content) throws IOException {
        Path file = project.resolve(relativePath);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
    }

    private Map<String, String> snapshot() throws IOException {
        Map<String, String> files = new TreeMap<>();
        try (var paths = Files.walk(project)) {
            for (Path path : paths.toList()) {
                files.put(path.toString(), Files.getLastModifiedTime(path) + " "
                        + (Files.isRegularFile(path) ? Files.size(path) : 0));
            }
        }
        return files;
    }
}
