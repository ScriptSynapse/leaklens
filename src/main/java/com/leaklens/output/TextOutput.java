package com.leaklens.output;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

import com.leaklens.git.GitText;
import com.leaklens.model.Coverage;
import com.leaklens.model.Finding;
import com.leaklens.model.Severity;
import com.leaklens.model.SkippedPath;
import com.leaklens.project.CheckReport;
import com.leaklens.project.ConfigEffect;
import com.leaklens.project.ProjectConfig;
import com.leaklens.util.Formats;

/** Writes a report for people. Apart from the names of files, it only uses plain ASCII. */
final class TextOutput {

    private static final int MAXIMUM_PATHS = 20;
    private static final int MAXIMUM_SAME = 3;

    private final CheckReport report;
    private final Severity failOn;
    private final Map<String, List<Finding>> credentials;
    private final StringBuilder text = new StringBuilder();

    TextOutput(CheckReport report, Severity failOn) {
        this.report = report;
        this.failOn = failOn;
        this.credentials = report.byCredential();
    }

    String write() {
        report.findings().forEach(this::writeFinding);
        writeSummary();
        writeCoverage(report.coverage());
        writeConfiguration(report.config());
        return BuildLog.disarm(text.toString());
    }

    private void writeFinding(Finding finding) {
        // Editors and terminals open a file at the right place from this form.
        line(GitText.clean(finding.getRelativePath()) + ":" + finding.getLineNumber() + ":"
                + finding.getPlace().column());
        Severity severity = report.severityOf(finding);
        line("  " + severity.displayName().toUpperCase(Locale.ROOT) + " "
                + finding.getRiskScore() + "/100  " + finding.getType().displayName()
                + (severity == finding.getSeverity() ? "" : "  (severity from "
                        + ProjectConfig.FILE + ", otherwise "
                        + finding.getSeverity().displayName().toLowerCase(Locale.ROOT) + ")"));
        line("  Rule: " + finding.getPlace().ruleId() + " ("
                + report.rules().get(finding.getPlace().ruleId()) + ")");
        line("  Why:  " + Names.reason(finding));
        line("  ID:   " + finding.getPlace().id());
        List<Finding> others = credentials.get(finding.getFingerprint()).stream()
                .filter(other -> other != finding).toList();
        if (!others.isEmpty()) {
            line("  Same: " + others.stream().limit(MAXIMUM_SAME)
                    .map(other -> GitText.clean(other.getRelativePath()) + ":"
                            + other.getLineNumber()).collect(Collectors.joining(", "))
                    + (others.size() > MAXIMUM_SAME ? " and " + Formats.count(
                            others.size() - MAXIMUM_SAME, "other place") : ""));
        }
        line("");
    }

    private void writeSummary() {
        int total = report.findings().size();
        String kind = report.coverage().staged() ? "new potential credential" : "potential credential";
        if (report.coverage().staged() && report.coverage().filesExamined() == 0
                && report.coverage().isComplete()) {
            line("No staged file has to be searched.");
        } else if (total == 0 && report.coverage().filesExamined() == 0) {
            line("NOTHING EXAMINED: there was no file that LEAKLENS can search.");
        } else if (total == 0 && (report.config().inBaseline() > 0
                || !report.config().suppressed().isEmpty())) {
            line("Nothing else was found" + (report.coverage().isComplete() ? ""
                    : " in the files that were examined") + ". There are potential credentials that "
                    + "are suppressed or in the baseline.");
        } else if (total == 0) {
            line(report.coverage().isComplete() ? "No " + kind + "s found."
                    : "No " + kind + "s found in the files that were examined.");
        } else {
            line(Formats.count(total, kind) + " found, "
                    + Formats.number(report.findingsFrom(failOn).size())
                    + " of severity " + failOn.displayName().toLowerCase(Locale.ROOT)
                    + " or higher.");
            long different = report.findings().stream().map(Finding::getFingerprint).distinct()
                    .count();
            if (different < total) {
                line("Different credentials: " + Formats.number((int) different) + ".");
            }
        }
    }

    private void writeCoverage(Coverage coverage) {
        line(Formats.count(coverage.filesExamined(),
                coverage.staged() ? "staged file" : "file") + " examined."
                + (coverage.leftOut().isEmpty() ? "" : " Left out: " + coverage.leftOut().entrySet()
                        .stream().map(entry -> entry.getKey().displayName().toLowerCase(Locale.ROOT)
                                + " (" + Formats.number(entry.getValue()) + ")")
                        .collect(Collectors.joining(", ")) + "."));
        if (coverage.notExamined().isEmpty()) {
            return;
        }
        line("");
        line("INCOMPLETE: this result does not cover "
                + (coverage.staged() ? "all staged changes" : "the whole project")
                + ". Not fully examined:");
        coverage.notExamined().stream().limit(MAXIMUM_PATHS).forEach(this::writeNotExamined);
        int more = coverage.notExamined().size() - MAXIMUM_PATHS;
        if (more > 0) {
            line("  and " + Formats.number(more) + " more");
        }
        line("To leave something out on purpose, use --exclude. "
                + "For large files, there is also --max-file-size.");
    }

    private void writeConfiguration(ConfigEffect config) {
        if (!config.present()) {
            return;
        }
        line("Configuration: " + ProjectConfig.FILE + ". Not counted: "
                + Formats.number(config.suppressed().size()) + " suppressed, "
                + Formats.number(config.inBaseline()) + " in the baseline.");
        config.notices().stream().limit(MAXIMUM_PATHS).forEach(notice -> line("  " + notice));
        int more = config.notices().size() - MAXIMUM_PATHS;
        if (more > 0) {
            line("  and " + Formats.number(more) + " more");
        }
    }

    private void writeNotExamined(SkippedPath path) {
        line("  " + GitText.clean(path.relativePath()) + " ("
                + path.reason().displayName().toLowerCase(Locale.ROOT) + ")");
    }

    private void line(String content) {
        text.append(content).append(System.lineSeparator());
    }
}
