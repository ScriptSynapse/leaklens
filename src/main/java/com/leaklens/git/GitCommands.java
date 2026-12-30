package com.leaklens.git;

import java.io.BufferedInputStream;
import java.io.BufferedWriter;
import java.io.EOFException;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import com.leaklens.exception.GitHistoryException;
import com.leaklens.exception.ScanCancelledException;

/**
 * Runs Git's basic read commands on the objects of a repository.
 *
 * <p>Git starts in an empty repository of its own, in a temporary folder, that only borrows the
 * folder with the objects. It therefore never sees the configuration, hooks or attributes of the
 * scanned repository. Arguments are passed as a list and never go through a command shell.
 */
final class GitCommands implements AutoCloseable {

    /** Reads what a command prints. It may stop early. */
    @FunctionalInterface
    interface Output {
        void read(InputStream output) throws IOException, GitHistoryException, InterruptedException;
    }

    /** How a command ended. */
    enum Result { COMPLETED, FAILED, OUT_OF_TIME }

    private static final long CHECK_EVERY_MILLIS = 50;
    private static final long STOP_SECONDS = 5;
    private static final String LARGEST_OBJECT = "256m";

    private final Path program;
    private final Path folder;
    private final Path input;
    private final Path objects;
    private final long deadline;

    private GitCommands(Path program, Path folder, Path objects, Duration time) {
        this.program = program;
        this.folder = folder;
        this.input = folder.resolve("leaklens-input");
        this.objects = objects;
        this.deadline = System.nanoTime() + time.toNanos();
    }

    static GitCommands open(Path program, GitRepository repository, Duration time)
            throws IOException {
        Path folder = Files.createTempDirectory("leaklens-git");
        GitCommands commands = new GitCommands(program, folder, repository.objects(), time);
        try {
            Files.createDirectory(folder.resolve("refs"));
            Files.createDirectory(folder.resolve("objects"));
            Files.writeString(folder.resolve("HEAD"), "ref: refs/heads/none\n");
            Files.writeString(folder.resolve("config"), repository.usesSha256()
                    ? "[core]\n\trepositoryformatversion = 1\n\tbare = true\n"
                            + "[extensions]\n\tobjectformat = sha256\n"
                    : "[core]\n\trepositoryformatversion = 0\n\tbare = true\n");
            commands.setShallow(repository.shallow());
            return commands;
        } catch (IOException e) {
            commands.close();
            throw e;
        }
    }

    /** Makes Git treat these commits as if they have no parents. */
    private void setShallow(Collection<String> commits) throws IOException {
        if (!commits.isEmpty()) {
            Files.write(folder.resolve("shallow"), commits.stream().sorted().toList());
        }
    }

    /**
     * Runs one command.
     *
     * @param lines     what the command reads. It comes from a file, because Git and LEAKLENS
     *                  could otherwise wait for each other forever
     * @param arguments fixed text from LEAKLENS or a checked hash, never other text from the
     *                  repository
     */
    Result run(Iterable<String> lines, Output output, String... arguments)
            throws IOException, GitHistoryException, ScanCancelledException {
        try (BufferedWriter writer = Files.newBufferedWriter(input)) {
            for (String line : lines) {
                writer.write(line);
                writer.write('\n'); // Git does not accept the line ends of Windows everywhere.
            }
        }
        ProcessBuilder builder = new ProcessBuilder(commandLine(arguments));
        builder.directory(folder.toFile());
        builder.redirectInput(input.toFile());
        // Messages can quote text from the repository, and nobody would read them.
        builder.redirectError(ProcessBuilder.Redirect.DISCARD);
        setEnvironment(builder.environment());
        if (Thread.currentThread().isInterrupted()) {
            throw new ScanCancelledException();
        }
        if (System.nanoTime() >= deadline) {
            return Result.OUT_OF_TIME;
        }
        Process process = builder.start();
        Thread caller = Thread.currentThread();
        // Reading from a program cannot be interrupted, but stopping the program ends it.
        Thread guard = Thread.ofVirtual().start(() -> stopWhenNeeded(process, caller));
        boolean finished = false;
        try (InputStream stream = new BufferedInputStream(process.getInputStream(), 1 << 16)) {
            output.read(stream);
            finished = process.waitFor(
                    Math.max(1, deadline - System.nanoTime()), TimeUnit.NANOSECONDS);
        } catch (EOFException e) {
            // Git stopped halfway, which the result below reports.
        } catch (IOException | GitHistoryException e) {
            // Output that ends because Git was stopped on purpose only looks damaged.
            if (!caller.isInterrupted() && System.nanoTime() < deadline) {
                throw e;
            }
        } catch (InterruptedException e) {
            caller.interrupt();
        } finally {
            guard.interrupt();
            stop(process);
        }
        if (caller.isInterrupted()) {
            throw new ScanCancelledException();
        }
        if (System.nanoTime() >= deadline) {
            return Result.OUT_OF_TIME;
        }
        return finished && process.exitValue() == 0 ? Result.COMPLETED : Result.FAILED;
    }

    private void stopWhenNeeded(Process process, Thread caller) {
        try {
            while (process.isAlive()) {
                if (caller.isInterrupted() || System.nanoTime() >= deadline) {
                    stop(process);
                    return;
                }
                Thread.sleep(CHECK_EVERY_MILLIS);
            }
        } catch (InterruptedException e) {
            // The command has ended.
        }
    }

    /**
     * Stops a command and waits until it is gone, because Windows keeps its files locked until
     * then. The installed git.exe only starts the real one, so that has to stop too.
     */
    private static void stop(Process process) {
        if (!process.isAlive()) {
            return; // The usual case. Listing the programs it started would be slow.
        }
        List<ProcessHandle> handles = new ArrayList<>(process.descendants().toList());
        handles.add(process.toHandle());
        handles.forEach(ProcessHandle::destroyForcibly);
        for (ProcessHandle handle : handles) {
            // Unlike other ways to wait, this also works on a thread that was interrupted.
            handle.onExit().completeOnTimeout(handle, STOP_SECONDS, TimeUnit.SECONDS).join();
        }
    }

    private List<String> commandLine(String... arguments) {
        List<String> command = new ArrayList<>(List.of(program.toString(), "--no-pager",
                "-c", "core.commitGraph=false", "-c", "core.multiPackIndex=false",
                "-c", "protocol.allow=never"));
        command.addAll(List.of(arguments));
        return command;
    }

    /** Starts from nothing, so that no Git setting of the user or computer has any effect. */
    private void setEnvironment(Map<String, String> environment) {
        String systemRoot = environment.get("SystemRoot");
        environment.clear();
        if (systemRoot != null) {
            environment.put("SystemRoot", systemRoot); // Windows programs cannot start without it.
        }
        String nothing = File.separatorChar == '\\' ? "NUL" : "/dev/null";
        environment.put("PATH", program.getParent().toString());
        environment.put("GIT_DIR", folder.toString());
        environment.put("GIT_OBJECT_DIRECTORY", objects.toString());
        environment.put("GIT_CONFIG_NOSYSTEM", "1");
        environment.put("GIT_CONFIG_GLOBAL", nothing);
        environment.put("GIT_ATTR_NOSYSTEM", "1");
        environment.put("GIT_TERMINAL_PROMPT", "0");
        environment.put("GIT_OPTIONAL_LOCKS", "0");
        environment.put("GIT_NO_LAZY_FETCH", "1"); // Missing objects are never downloaded.
        environment.put("GIT_NO_REPLACE_OBJECTS", "1");
        environment.put("LC_ALL", "C");
        // A commit or folder that unpacks to an enormous size makes Git stop, and not Windows.
        environment.put("GIT_ALLOC_LIMIT", LARGEST_OBJECT);
    }

    /** The temporary folder, which is also where Git looks for the list of staged files. */
    Path folder() {
        return folder;
    }

    /** Removes the temporary folder, which only ever held names, hashes and settings. */
    @Override
    public void close() {
        try (var paths = Files.walk(folder)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(path);
            }
        } catch (IOException | UncheckedIOException e) {
            // Another program, such as a virus scanner, is using it. That is no reason to throw
            // away a finished investigation, and Windows cleans up this place itself.
        }
    }

    /** Reads text up to a separator, or returns null at the end. */
    static String readUntil(InputStream stream, int separator, int limit) throws IOException {
        byte[] buffer = new byte[256];
        int length = 0;
        int next;
        while ((next = stream.read()) != separator) {
            if (next < 0) {
                if (length == 0) {
                    return null;
                }
                throw new EOFException("The output of Git ended early");
            }
            if (length == limit) {
                throw new IOException("A line from Git is too long");
            }
            if (length == buffer.length) {
                buffer = Arrays.copyOf(buffer, length * 2);
            }
            buffer[length++] = (byte) next;
        }
        // Every byte becomes one character, so nothing is lost if the text is not valid UTF-8.
        return new String(buffer, 0, length, StandardCharsets.ISO_8859_1);
    }
}
