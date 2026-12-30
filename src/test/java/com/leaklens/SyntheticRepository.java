package com.leaklens;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Builds small Git repositories for tests. All commits are created by one Git command, which is
 * much faster than one command for each commit.
 */
public final class SyntheticRepository {

    /** Marks a file that a commit deletes. */
    public static final String DELETED = null;

    private final Path folder;
    private final ByteArrayOutputStream script = new ByteArrayOutputStream();
    private final Map<String, Integer> tips = new HashMap<>();
    private final List<String> branches = new ArrayList<>();
    private int marks;

    public SyntheticRepository(Path folder) {
        this.folder = folder;
    }

    /** Adds a commit to a branch. Each path is followed by its new content, or DELETED. */
    public int commit(String branch, String... files) {
        return commit(branch, List.of(), files);
    }

    /** Starts a branch at the newest commit of another one. */
    public void branch(String name, String from) {
        tips.put(name, tips.get(from));
        write("reset refs/heads/" + name + "\nfrom :" + tips.get(from) + "\n\n");
    }

    /** Merges a branch. The files say how the result differs from the main side. */
    public int merge(String branch, String other, String... files) {
        return commit(branch, List.of(tips.get(other)), files);
    }

    public void tag(String name, String branch) {
        write("tag " + name + "\nfrom :" + tips.get(branch)
                + "\ntagger T <t@example.invalid> 1700000000 +0000\ndata 1\nx\n");
    }

    private int commit(String branch, List<Integer> merged, String... files) {
        int mark = ++marks;
        // Every commit is an hour after the one before it.
        String person = "Test Author <author@example.invalid> " + (1_700_000_000L + mark * 3600L)
                + " +0000\n";
        write("commit refs/heads/" + branch + "\nmark :" + mark + "\nauthor " + person
                + "committer " + person + "data 4\ntest\n");
        if (tips.containsKey(branch)) {
            write("from :" + tips.get(branch) + "\n");
        } else {
            branches.add(branch);
        }
        merged.forEach(parent -> write("merge :" + parent + "\n"));
        for (int i = 0; i < files.length; i += 2) {
            if (files[i + 1] == DELETED) {
                write("D " + files[i] + "\n");
            } else {
                byte[] content = files[i + 1].getBytes(StandardCharsets.UTF_8);
                write("M 100644 inline " + files[i] + "\ndata " + content.length + "\n");
                script.writeBytes(content);
                write("\n");
            }
        }
        write("\n");
        tips.put(branch, mark);
        return mark;
    }

    private void write(String text) {
        script.writeBytes(text.getBytes(StandardCharsets.UTF_8));
    }

    /** Creates the repository with its first branch checked out, and returns every commit hash. */
    public List<String> create(String... initOptions) throws Exception {
        Files.createDirectories(folder);
        List<String> init = new ArrayList<>(List.of("init", "-q", "-b", branches.getFirst()));
        init.addAll(List.of(initOptions));
        git(folder, new byte[0], init.toArray(String[]::new));
        git(folder, script.toByteArray(), "fast-import", "--quiet", "--export-marks=.git/marks");
        git(folder, new byte[0], "reset", "-q", "--hard");
        String[] hashes = new String[marks + 1];
        for (String line : Files.readAllLines(folder.resolve(".git/marks"))) {
            String[] fields = line.split(" ");
            hashes[Integer.parseInt(fields[0].substring(1))] = fields[1];
        }
        hashes[0] = "";
        return List.of(hashes);
    }

    /** Runs Git without any settings of the user, and returns its output. */
    public static byte[] git(Path folder, byte[] input, String... arguments) throws Exception {
        List<String> command = new ArrayList<>(List.of("git", "-c", "core.autocrlf=false",
                "-c", "safe.directory=*", "-c", "user.name=T", "-c", "user.email=t@example.invalid",
                "-c", "protocol.file.allow=always"));
        command.addAll(List.of(arguments));
        Path in = Files.createTempFile("leaklens-test", ".in");
        Path error = Files.createTempFile("leaklens-test", ".err");
        try {
            Files.write(in, input);
            ProcessBuilder builder = new ProcessBuilder(command).directory(folder.toFile())
                    .redirectInput(in.toFile()).redirectError(error.toFile());
            builder.environment().put("GIT_CONFIG_NOSYSTEM", "1");
            builder.environment().put("GIT_CONFIG_GLOBAL",
                    File.separatorChar == '\\' ? "NUL" : "/dev/null");
            Process process = builder.start();
            byte[] output = process.getInputStream().readAllBytes();
            if (process.waitFor() != 0) {
                throw new IOException("git " + String.join(" ", arguments) + ": "
                        + Files.readString(error));
            }
            return output;
        } finally {
            Files.delete(in);
            Files.delete(error);
        }
    }

    public static String git(Path folder, String... arguments) throws Exception {
        return new String(git(folder, new byte[0], arguments), StandardCharsets.UTF_8).strip();
    }
}
