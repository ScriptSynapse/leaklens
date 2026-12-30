package com.leaklens.git;

import static com.leaklens.SyntheticRepository.git;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import com.leaklens.SyntheticRepository;
import com.leaklens.exception.GitHistoryException;
import com.leaklens.exception.ScanCancelledException;
import com.leaklens.model.GitRef;
import com.leaklens.model.GitRefKind;
import com.leaklens.model.HistoryGap;

/** Treats the repository as an attacker would prepare it. */
class GitSafetyTest {

    private static final FileChoice EVERYTHING = new FileChoice() {
        @Override
        public boolean includesFolder(String name) {
            return true;
        }

        @Override
        public boolean includesFile(String name) {
            return true;
        }
    };

    @TempDir
    private Path folder;
    private Path project;
    private Path git;

    @BeforeEach
    void createRepository() throws Exception {
        folder = folder.toRealPath();
        project = folder.resolve("project");
        git = project.resolve(".git");
        SyntheticRepository repository = new SyntheticRepository(project);
        repository.commit("main", "a.txt", "one\n");
        repository.commit("main", "a.txt", "two\n");
        repository.tag("v1", "main");
        repository.create();
    }

    @Test
    void runsNothingFromTheRepository() throws Exception {
        String trap = "echo x > '" + folder.resolve("sprung").toString().replace('\\', '/') + "'";
        String command = "\"" + trap + "\"";
        Files.writeString(git.resolve("config"), String.join("\n", "[core]",
                "fsmonitor = " + command, "pager = " + command, "sshCommand = " + command,
                "hooksPath = ../hooks", "[diff]", "external = " + command,
                "[diff \"x\"]", "textconv = " + command, "[filter \"x\"]", "smudge = " + command,
                "clean = " + command, "[alias]", "rev-list = " + "\"!" + trap + "\"",
                "cat-file = \"!" + trap + "\"", "[include]", "path = " + "//server.invalid/share/x",
                "[remote \"origin\"]", "url = \"ext::sh -c " + trap.replace(" ", "% ") + "\"",
                "promisor = true", ""));
        Files.writeString(project.resolve(".gitattributes"), "* filter=x diff=x\n");
        Files.createDirectories(project.resolve("hooks"));
        Files.writeString(project.resolve("hooks/post-checkout"), "#!/bin/sh\n" + trap + "\n");
        Map<String, Long> before = snapshot();

        CommitHistory history = read(GitRepository.open(project));

        assertEquals(2, history.commits().size());
        assertFalse(Files.exists(folder.resolve("sprung")));
        assertEquals(before, snapshot(), "the repository was not changed");
    }

    @Test
    void refusesHistoryFromElsewhere() throws Exception {
        Path alternates = git.resolve("objects/info/alternates");
        Files.createDirectories(alternates.getParent());
        Files.writeString(alternates, "//server.invalid/share/objects\n");
        assertTrue(refusal(project).getMessage().contains("another folder"));

        Files.delete(alternates);
        git(project, "worktree", "add", "-q", "../linked", "-b", "linked");
        assertTrue(refusal(folder.resolve("linked")).getMessage().contains("elsewhere"));

        assertTrue(refusal(folder).getMessage().contains("no Git history"));
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void refusesJunctions() throws Exception {
        Path outside = Files.createDirectory(folder.resolve("outside"));
        Path junction = git.resolve("refs/heads/outside");
        // Unlike symbolic links, junctions need no special rights.
        assertEquals(0, new ProcessBuilder("cmd", "/c", "mklink", "/J", junction.toString(),
                outside.toString()).redirectOutput(ProcessBuilder.Redirect.DISCARD).start().waitFor());

        assertTrue(refusal(project).getMessage().contains("links"));
        Files.delete(junction);
    }

    @Test
    void refusesDamagedLists() throws Exception {
        Files.writeString(git.resolve("refs/heads/bad"), "--output=/tmp/x\n");
        assertTrue(refusal(project).getMessage().contains("damaged"));

        Files.delete(git.resolve("refs/heads/bad"));
        Files.writeString(git.resolve("packed-refs"), "nonsense\n");
        assertTrue(refusal(project).getMessage().contains("damaged"));

        Files.writeString(git.resolve("packed-refs"), "x".repeat(21 * 1024 * 1024));
        assertTrue(refusal(project).getMessage().contains("damaged"));
    }

    @Test
    void readsEveryKindOfName() throws Exception {
        String head = git(project, "rev-parse", "HEAD");
        git(project, "update-ref", "refs/remotes/origin/main", head);
        git(project, "update-ref", "refs/stash", head);
        git(project, "pack-refs", "--all");
        git(project, "branch", "newer", "HEAD~1");
        git(project, "checkout", "-q", "--detach");

        GitRepository repository = GitRepository.open(project);

        assertEquals(List.of(GitRefKind.BRANCH, GitRefKind.BRANCH, GitRefKind.REMOTE_BRANCH,
                GitRefKind.OTHER, GitRefKind.TAG, GitRefKind.DETACHED_HEAD),
                repository.refs().stream().map(GitRef::kind).toList());
        assertEquals("", repository.headBranch());
        assertTrue(read(repository).refs().stream()
                .filter(ref -> !ref.name().equals("newer"))
                .allMatch(ref -> ref.commit().equals(head)), "the tag now leads to its commit");
    }

    @Test
    void neverUsesAGitProgramFromTheProject() throws Exception {
        String name = File.separatorChar == '\\' ? "git.exe" : "git";
        Files.writeString(project.resolve(name), "not a program");
        Path real = Files.createDirectory(folder.resolve("bin"));
        String path = String.join(File.pathSeparator, project.toString(), ".", real.toString());

        assertEquals(Optional.empty(), GitProgram.find(project, Map.of("Path", path)));
        Files.writeString(real.resolve(name), "");
        assertEquals(Optional.of(real.resolve(name)),
                GitProgram.find(project, Map.of("Path", path)));
    }

    @Test
    void stopsGitWhenCancelledOrOutOfTime() throws Exception {
        Path program = GitProgram.find(project).orElseThrow();
        GitRepository repository = GitRepository.open(project);
        CountDownLatch started = new CountDownLatch(1);
        Thread caller = Thread.currentThread();
        try (GitCommands commands = GitCommands.open(program, repository, Duration.ofMinutes(1))) {
            Thread.ofVirtual().start(() -> {
                try {
                    started.await(10, TimeUnit.SECONDS);
                    caller.interrupt();
                } catch (InterruptedException e) {
                    // The test has ended.
                }
            });
            assertThrows(ScanCancelledException.class, () -> commands.run(List.of(), output -> {
                started.countDown();
                Thread.sleep(10_000);
            }, "cat-file", "--batch"));
            assertTrue(Thread.interrupted());
        }
        try (GitCommands commands = GitCommands.open(program, repository, Duration.ofMillis(500))) {
            assertEquals(GitCommands.Result.OUT_OF_TIME, commands.run(List.of(), output -> {
                output.readAllBytes();
                Thread.sleep(600);
            }, "cat-file", "--batch"));
        }
    }

    @Test
    void reportsUnreadBlobsAndLeavesNoTemporaryFiles() throws Exception {
        GitRepository repository = GitRepository.open(project);
        List<String> seen = new ArrayList<>();
        Path program = GitProgram.find(project).orElseThrow();
        try (GitHistoryReader reader = GitHistoryReader.open(program, repository,
                HistoryLimits.defaults())) {
            reader.readFiles(List.of("b".repeat(40), git(project, "rev-parse", "HEAD:a.txt"),
                    git(project, "rev-parse", "HEAD")), 100, new GitHistoryReader.FileVersions() {
                        @Override
                        public void onFile(String blob, byte[] content) {
                            seen.add(new String(content));
                        }

                        @Override
                        public void onUnread(String blob, HistoryGap reason) {
                            seen.add(reason.name());
                        }
                    });
        }
        assertEquals(List.of("MISSING_FILE", "MISSING_FILE", "two\n"), seen);

        Path temporary;
        try (GitCommands commands = GitCommands.open(program, repository, Duration.ofMinutes(1))) {
            temporary = commands.folder();
            assertEquals(GitCommands.Result.FAILED,
                    commands.run(List.of("bad"), output -> { }, "rev-list", "--stdin"));
        }
        assertFalse(Files.exists(temporary));
    }

    private CommitHistory read(GitRepository repository) throws Exception {
        try (GitHistoryReader reader = GitHistoryReader.open(GitProgram.find(project).orElseThrow(),
                repository, HistoryLimits.defaults())) {
            return reader.readCommits(EVERYTHING);
        }
    }

    private static GitHistoryException refusal(Path project) {
        return assertThrows(GitHistoryException.class, () -> GitRepository.open(project));
    }

    private Map<String, Long> snapshot() throws Exception {
        Map<String, Long> files = new TreeMap<>();
        try (var paths = Files.walk(project)) {
            for (Path path : paths.filter(Files::isRegularFile).toList()) {
                files.put(project.relativize(path).toString(),
                        Files.getLastModifiedTime(path).toMillis() * 31 + Files.size(path));
            }
        }
        return files;
    }
}
