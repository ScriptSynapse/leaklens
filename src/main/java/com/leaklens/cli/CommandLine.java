package com.leaklens.cli;

import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import com.leaklens.config.AppInfo;
import com.leaklens.exception.ConfigException;
import com.leaklens.exception.InvalidDirectoryException;
import com.leaklens.exception.LeakLensException;
import com.leaklens.exception.ScanCancelledException;
import com.leaklens.git.GitText;
import com.leaklens.model.Severity;
import com.leaklens.output.BaselineUpdate;
import com.leaklens.output.BuildLog;
import com.leaklens.output.OutputFormat;
import com.leaklens.project.Baseline;
import com.leaklens.project.CheckReport;
import com.leaklens.project.CleanFileStore;
import com.leaklens.project.ConfigReader;
import com.leaklens.project.ProjectCheck;
import com.leaklens.project.ProjectConfig;
import com.leaklens.scanner.DirectoryValidator;
import com.leaklens.service.CleanFiles;
import com.leaklens.util.ErrorDetails;
import com.leaklens.util.Formats;
import com.leaklens.util.TextFiles;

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
              --incremental              Do not search files again whose contents had nothing
                                         to report in the last scan. The report is the same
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


    private final OutputStream results;
    private final Charset charset;
    private final PrintStream messages;
    private final TerminalProgress progress;
    private final Optional<CleanFileStore> store;

    /**
     * @param charset  how text for people is written to the results. Other formats use UTF-8
     * @param terminal whether somebody sees the messages while the command is running
     * @param store    where incremental scans keep what they need, if there is such a place
     */
    CommandLine(OutputStream results, Charset charset, PrintStream messages, boolean terminal,
            Optional<CleanFileStore> store) {
        this.results = results;
        this.charset = charset;
        this.messages = messages;
        this.progress = new TerminalProgress(messages, terminal);
        this.store = store;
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

    private ExitCode createBaseline(Path folder) throws LeakLensException, IOException {
        ProjectConfig config = ConfigReader.read(folder);
        Optional<BaselineUpdate> result =
                BaselineUpdate.run(folder, config, today(), progress);
        progress.clear();
        if (result.isEmpty()) {
            message("The scan is incomplete, so no baseline was written.",
                    "Run \"leaklens scan\" to see what is missing.");
            return ExitCode.INCOMPLETE;
        }
        BaselineUpdate update = result.get();
        print(BuildLog.disarm(GitText.clean(update.name()) + " now has "
                + Formats.count(update.findings(), "finding") + ". Added: " + update.added()
                + ", removed: " + update.removed() + ".\n"
                + "They are still exposed. Replace these credentials as soon as you can.\n"
                + (update.leftOut() == 0 ? "" : "Left out because their suppression expired: "
                        + update.leftOut() + ".\n")
                + (config.baseline().isPresent() ? "" : "To use it, add this line to "
                        + ProjectConfig.FILE + ":\nbaseline: " + update.name() + "\n"
                        + (config.present() ? "" : "The file also needs the line:\nversion: 1\n"))),
                charset);
        return ExitCode.PASSED;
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
        ProjectCheck check = new ProjectCheck(config.scanOptions(command.maximumMb()),
                command.exclusions(), config, today());
        CheckReport report = command.staged() ? check.runStaged(folder, System.getenv())
                : command.incremental() ? runIncremental(check, folder)
                : check.run(folder, progress);
        progress.clear();
        String text = command.format().write(report, failOn);
        if (Thread.currentThread().isInterrupted()) {
            throw new ScanCancelledException();
        }
        if (output == null) {
            print(text, command.format() == OutputFormat.TEXT ? charset : StandardCharsets.UTF_8);
        } else {
            TextFiles.replace(output, text);
        }
        return ExitCode.of(report, failOn);
    }

    /** Problems with the saved file only cost time, so they never change the result. */
    private CheckReport runIncremental(ProjectCheck check, Path folder) throws LeakLensException {
        Optional<CleanFiles> cleanFiles = store.flatMap(files -> files.read(folder));
        CheckReport report = check.run(folder, progress, cleanFiles);
        progress.clear();
        if (cleanFiles.isEmpty()) {
            message("Nothing could be saved for the next scan, so all files were searched.");
            return report;
        }
        message(Formats.count(cleanFiles.get().reused(), "file")
                + " did not have to be searched again.");
        try {
            store.get().save(folder, cleanFiles.get());
        } catch (IOException e) {
            message("Nothing could be saved for the next scan.");
        }
        return report;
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

    private void print(String text, Charset encoding) throws IOException {
        results.write(text.getBytes(encoding));
        results.flush();
    }

    /** File names and arguments can contain codes that control a terminal. */
    private void message(String... lines) {
        progress.clear();
        messages.println(BuildLog.disarm("leaklens: " + GitText.clean(lines[0])));
        for (int i = 1; i < lines.length; i++) {
            messages.println(BuildLog.disarm(lines[i]));
        }
    }
}
