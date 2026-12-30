package com.leaklens.output;

import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import com.leaklens.exception.ConfigException;
import com.leaklens.exception.InvalidDirectoryException;
import com.leaklens.exception.ScanCancelledException;
import com.leaklens.exception.ScanFailedException;
import com.leaklens.model.Finding;
import com.leaklens.project.Baseline;
import com.leaklens.project.CheckReport;
import com.leaklens.project.ProjectCheck;
import com.leaklens.project.ProjectConfig;
import com.leaklens.project.Suppression;
import com.leaklens.scanner.PathExclusions;
import com.leaklens.service.ScanListener;
import com.leaklens.util.TextFiles;

/**
 * What changed in the baseline of a project. It is the only file that LEAKLENS ever creates in a
 * project, and only on request.
 *
 * @param name     name of the file
 * @param findings number of findings in it
 * @param added    how many of them are new
 * @param removed  how many are no longer in it
 * @param leftOut  findings that are not in it, because their suppression expired
 */
public record BaselineUpdate(String name, int findings, int added, int removed, int leftOut) {

    /**
     * Checks the project and saves what was found.
     *
     * @param folder real path of the project
     * @param today  date that decides which suppressions have expired
     * @return nothing if the check was incomplete, and nothing was saved
     */
    public static Optional<BaselineUpdate> run(Path folder, ProjectConfig config, LocalDate today,
            ScanListener listener) throws InvalidDirectoryException, ConfigException,
            ScanCancelledException, ScanFailedException, IOException {
        String name = config.baseline().orElse(Baseline.DEFAULT_FILE);
        Path file = Baseline.locate(folder, name);
        // Fails if this is another file, so nothing else is ever replaced.
        Set<String> before = Baseline.read(file).map(Baseline::findingIds).orElse(Set.of());
        CheckReport report = new ProjectCheck(config.scanOptions(Optional.empty()),
                PathExclusions.NONE, config.withoutBaseline(), today).run(folder, listener);
        if (!report.coverage().isComplete()) {
            return Optional.empty();
        }
        Set<String> expired = config.suppressions().stream().map(Suppression::findingId)
                .collect(Collectors.toSet());
        // Someone wanted to decide about these again, so they are not accepted by the way.
        List<Finding> findings = report.findings().stream()
                .filter(finding -> !expired.contains(finding.getPlace().id())).toList();
        if (Thread.currentThread().isInterrupted()) {
            throw new ScanCancelledException();
        }
        TextFiles.replace(file, BaselineOutput.write(findings));
        Set<String> after = findings.stream().map(finding -> finding.getPlace().id())
                .collect(Collectors.toSet());
        Set<String> kept = new HashSet<>(after);
        kept.retainAll(before);
        return Optional.of(new BaselineUpdate(name, after.size(), after.size() - kept.size(),
                before.size() - kept.size(), report.findings().size() - findings.size()));
    }
}
