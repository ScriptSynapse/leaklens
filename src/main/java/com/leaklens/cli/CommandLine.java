package com.leaklens.cli;

import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import com.leaklens.config.AppInfo;
import com.leaklens.exception.ConfigException;
import com.leaklens.exception.InvalidDirectoryException;
import com.leaklens.exception.LeakLensException;
import com.leaklens.exception.ScanCancelledException;
import com.leaklens.git.GitText;
import com.leaklens.model.Finding;
import com.leaklens.model.Severity;
import com.leaklens.output.BaselineOutput;
import com.leaklens.output.OutputFormat;
import com.leaklens.project.Baseline;
import com.leaklens.project.CheckReport;
import com.leaklens.project.ConfigReader;
import com.leaklens.project.ProjectCheck;
import com.leaklens.project.ProjectConfig;
import com.leaklens.project.Suppression;
import com.leaklens.scanner.DirectoryValidator;
import com.leaklens.scanner.PathExclusions;
import com.leaklens.scanner.ScanOptions;
import com.leaklens.service.ScanListener;
import com.leaklens.util.ErrorDetails;
import com.leaklens.util.Formats;

/**
 * Runs one command.
 *
 * <p>Results go to the first stream and messages to the second, so a script can read a report
 * without anything else in it.
 */
final class CommandLine {

    private static final String HELP = """
            LEAKLENS finds exposed credentials in local source code.

            Usage:
              leaklens scan [folder] [options]   Scan a folder, or the current one
              leaklens baseline [folder]         Accept all current findings, so that only new
                                                 ones count from now on
              leaklens config validate [folder]  Check the file .leaklens.yml
              leaklens version                   Show the version
              leaklens help                      Show this text

            Options of scan:
              --staged                   Check only what the next Git commit would add. The
                                         folder must be the top folder of the repository
              --format text|json|sarif   Form of the report (default: text)
              --fail-on SEVERITY         Least severe finding that gives exit code 1: critical,
                                         high, medium, low or informational (default: medium)
              --exclude PATTERN          Leave out files or folders, such as "docs/*.json".
                                         Can be used several times
              --max-file-size MB         Largest file to examine, from 1 to 20 (default: 5)
              --no-config                Do not use the file .leaklens.yml of the folder
              --output FILE              Write the report to a file, replacing an older one

            Exit codes:
              0  Everything was examined, and no finding reaches the --fail-on severity
              1  Everything was examined, and at least one finding does
              2  The command or .leaklens.yml is not valid. There is no report
              3  The scan failed
              4  The scan is incomplete or was cancelled, even if there are findings

            Scans stay on this computer. Credentials are never shown.
            """;

    private static final long BYTES_PER_MB = 1024 * 1024;

    private final OutputStream results;
    private final Charset charset;
    private final PrintStream messages;

    /** @param charset how text for people is written to the results. Other formats use UTF-8 */
    CommandLine(OutputStream results, Charset charset, PrintStream messages) {
        this.results = results;
        this.charset = charset;
        this.messages = messages;
    }

    /** Interrupting the current thread cancels the command. */
    ExitCode run(List<String> arguments) {
        try {
            return runCommand(arguments);
        } catch (UsageException e) {
            message(e.getMessage(), "Run \"leaklens help\" to see how it is used.");
            return ExitCode.INVALID_USE;
        } catch (InvalidDirectoryException | ConfigException e) {
            message(e.getMessage(), e.suggestion());
            return ExitCode.INVALID_USE;
        } catch (ScanCancelledException e) {
            message("The scan was cancelled. No report was written.");
            return ExitCode.INCOMPLETE;
        } catch (LeakLensException e) {
            message(e.getMessage(), e.suggestion());
            return ExitCode.FAILED;
        } catch (IOException e) {
            // The message of the error could contain anything, so it is not shown.
            message("The report could not be written.");
            return ExitCode.FAILED;
        } catch (RuntimeException | Error e) {
            message("LEAKLENS failed unexpectedly. These details contain nothing from your files:");
            messages.print(ErrorDetails.describe(e));
            return ExitCode.FAILED;
        }
    }

    private ExitCode runCommand(List<String> arguments)
            throws UsageException, LeakLensException, IOException {
        if (arguments.isEmpty()) {
            throw new UsageException("There is no command.");
        }
        List<String> rest = arguments.subList(1, arguments.size());
        switch (arguments.getFirst()) {
            case "scan" -> {
                if (rest.contains("--help") || rest.contains("-h")) {
                    print(HELP, charset);
                    return ExitCode.PASSED;
                }
                return scan(ScanCommand.parse(rest));
            }
            case "baseline" -> {
                return createBaseline(onlyFolder(rest));
            }
            case "config" -> {
                if (rest.isEmpty() || !rest.getFirst().equals("validate")) {
                    throw new UsageException("Use: leaklens config validate [folder]");
                }
                validateConfig(onlyFolder(rest.subList(1, rest.size())));
            }
            case "version", "--version" -> {
                requireNothing(rest);
                print("LEAKLENS " + AppInfo.version() + "\n", charset);
            }
            case "help", "--help", "-h" -> print(HELP, charset);
            default -> throw new UsageException("Unknown command: " + arguments.getFirst());
        }
        return ExitCode.PASSED;
    }

    private static void requireNothing(List<String> arguments) throws UsageException {
        if (!arguments.isEmpty()) {
            throw new UsageException("Unexpected argument: " + arguments.getFirst());
        }
    }

    private static Path onlyFolder(List<String> arguments)
            throws UsageException, InvalidDirectoryException {
        for (String argument : arguments) {
            if (argument.startsWith("-") || arguments.size() > 1) {
                throw new UsageException("Unexpected argument: " + arguments.getLast());
            }
        }
        return new DirectoryValidator().validate(arguments.isEmpty() ? "." : arguments.getFirst());
    }

    private void validateConfig(Path folder) throws ConfigException, IOException {
        ProjectConfig config = ConfigReader.read(folder);
        if (!config.present()) {
            throw new ConfigException("There is no " + ProjectConfig.FILE + " in this folder.",
                    "Without one, a scan uses the usual settings.");
        }
        String baseline = "none";
        if (config.baseline().isPresent()) {
            baseline = Baseline.read(Baseline.locate(folder, config.baseline().get()))
                    .map(found -> Formats.count(found.findingIds().size(), "finding"))
                    .orElse("not created yet. Run \"leaklens baseline\"");
        }
        print(String.join("\n", ProjectConfig.FILE + " is valid.",
                "Rules: " + config.rules().size(),
                "Changed severities: " + config.severities().size(),
                "Suppressions: " + config.suppressions().size(),
                "Baseline: " + baseline, ""), charset);
    }

    /** Writes the only file that LEAKLENS ever creates in a project, and only on request. */
    private ExitCode createBaseline(Path folder)
            throws UsageException, LeakLensException, IOException {
        ProjectConfig config = ConfigReader.read(folder);
        String name = config.baseline().orElse(Baseline.DEFAULT_FILE);
        Path file = Baseline.locate(folder, name);
        // Fails if this is another file, so nothing else is ever replaced.
        Set<String> before = Baseline.read(file).map(Baseline::findingIds).orElse(Set.of());
        CheckReport report = new ProjectCheck(options(Optional.empty(), config),
                PathExclusions.NONE, config.withoutBaseline(), today())
                .run(folder, new NoProgress());
        if (!report.coverage().isComplete()) {
            message("The scan is incomplete, so no baseline was written.",
                    "Run \"leaklens scan\" to see what is missing.");
            return ExitCode.INCOMPLETE;
        }
        Set<String> expired = config.suppressions().stream().map(Suppression::findingId)
                .collect(Collectors.toSet());
        // Someone wanted to decide about these again, so they are not accepted by the way.
        List<Finding> findings = report.findings().stream()
                .filter(finding -> !expired.contains(finding.getPlace().id())).toList();
        if (Thread.currentThread().isInterrupted()) {
            throw new ScanCancelledException();
        }
        save(BaselineOutput.write(findings), file);
        Set<String> after = findings.stream().map(finding -> finding.getPlace().id())
                .collect(Collectors.toSet());
        print(GitText.clean(name) + " now has " + Formats.count(after.size(), "finding") + ". Added: "
                + after.stream().filter(id -> !before.contains(id)).count() + ", removed: "
                + before.stream().filter(id -> !after.contains(id)).count() + ".\n"
                + "They are still exposed. Replace these credentials as soon as you can.\n"
                + (findings.size() == report.findings().size() ? "" : "Left out because their "
                        + "suppression expired: " + (report.findings().size() - findings.size())
                        + ".\n")
                + (config.baseline().isPresent() ? "" : "To use it, add this line to "
                        + ProjectConfig.FILE + ":\nbaseline: " + name + "\n"
                        + (config.present() ? "" : "The file also needs the line:\nversion: 1\n")),
                charset);
        return ExitCode.PASSED;
    }

    private static ScanOptions options(Optional<Integer> maximumMb, ProjectConfig config) {
        ScanOptions usual = ScanOptions.forDevelopers();
        return maximumMb.or(config::maxFileSizeMb).map(megabytes -> new ScanOptions(
                usual.extensions(), usual.excludedDirectories(), megabytes * BYTES_PER_MB))
                .orElse(usual);
    }

    /** The same day everywhere, so a suppression does not expire earlier on some computers. */
    private static LocalDate today() {
        return LocalDate.now(ZoneOffset.UTC);
    }

    private ExitCode scan(ScanCommand command)
            throws UsageException, LeakLensException, IOException {
        Path folder = new DirectoryValidator().validate(command.folder());
        // Checked first, so nobody waits for a scan whose report cannot be saved.
        Path output = command.output().isEmpty() ? null : outputFile(command.output().get());
        ProjectConfig config = command.useConfig() ? ConfigReader.read(folder) : ProjectConfig.NONE;
        Severity failOn = command.failOn().or(config::failOn).orElse(Severity.MEDIUM);
        ProjectCheck check = new ProjectCheck(options(command.maximumMb(), config),
                command.exclusions(), config, today());
        CheckReport report = command.staged() ? check.runStaged(folder, System.getenv())
                : check.run(folder, new NoProgress());
        String text = command.format().write(report, failOn);
        if (Thread.currentThread().isInterrupted()) {
            throw new ScanCancelledException();
        }
        if (output == null) {
            print(text, command.format() == OutputFormat.TEXT ? charset : StandardCharsets.UTF_8);
        } else {
            save(text, output);
        }
        return ExitCode.of(report, failOn);
    }

    private static Path outputFile(String name) throws UsageException {
        try {
            Path file = Path.of(name).toAbsolutePath();
            if (Files.isDirectory(file) || !Files.isDirectory(file.getParent())) {
                throw new UsageException("--output must be a file in an existing folder: " + name);
            }
            return file;
        } catch (InvalidPathException e) {
            throw new UsageException("--output is not a valid file name: " + name);
        }
    }

    /** Replaces the file in one step, so that nobody ever reads half a report. */
    private static void save(String text, Path file) throws IOException {
        Path part = Files.createTempFile(file.getParent(), ".leaklens", ".tmp");
        try {
            // A new file instead of the temporary one, whose permissions are stricter than usual.
            Files.delete(part);
            Files.writeString(part, text);
            try {
                Files.move(part, file, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(part, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(part);
        }
    }

    private void print(String text, Charset encoding) throws IOException {
        results.write(text.getBytes(encoding));
        results.flush();
    }

    /** File names and arguments can contain codes that control a terminal. */
    private void message(String... lines) {
        messages.println("leaklens: " + GitText.clean(lines[0]));
        for (int i = 1; i < lines.length; i++) {
            messages.println(lines[i]);
        }
    }

    private static final class NoProgress implements ScanListener {

        @Override
        public void onDiscovery(int filesExamined) {
            // Nothing is shown, because the output is often read by another program.
        }

        @Override
        public void onAnalysis(int filesAnalysed, int totalFiles, int findings) {
            // The same.
        }
    }
}
