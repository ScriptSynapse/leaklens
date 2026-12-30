package com.leaklens.output;

import static com.leaklens.output.JsonOutput.object;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.leaklens.config.AppInfo;
import com.leaklens.model.Finding;
import com.leaklens.model.Severity;
import com.leaklens.model.SkippedPath;
import com.leaklens.project.CheckReport;
import com.leaklens.remediation.RemediationAdvisor;

/** Builds a report in SARIF 2.1.0, the standard format for results of code analysis. */
final class SarifOutput {

    private static final String SCHEMA = "https://docs.oasis-open.org/sarif/sarif/v2.1.0/"
            + "errata01/os/schemas/sarif-schema-2.1.0.json";
    private static final String HOME = "https://github.com/ScriptSynapse/leaklens";
    /** The version is part of the name, in case the identifiers are ever made in another way. */
    private static final String FINGERPRINT = "leaklensId/v1";
    private static final String NOT_ESCAPED = "-._~/";

    private final CheckReport report;
    private final List<String> ruleIds;
    private final RemediationAdvisor advisor = new RemediationAdvisor();

    SarifOutput(CheckReport report) {
        this.report = report;
        this.ruleIds = List.copyOf(report.rules().keySet());
    }

    Map<String, Object> create() {
        Map<String, Object> driver = object("name", "LEAKLENS", "version", AppInfo.version(),
                "informationUri", HOME, "rules", report.rules().entrySet().stream()
                        .map(rule -> object("id", rule.getKey(),
                                "shortDescription", object("text", rule.getValue()))).toList());
        Map<String, Object> run = object("tool", object("driver", driver),
                "columnKind", "utf16CodeUnits",
                // Tells other tools that a missing result proves nothing if the check has gaps.
                "invocations", List.of(object("executionSuccessful", report.coverage().isComplete(),
                        "toolExecutionNotifications", notifications(),
                        "toolConfigurationNotifications", report.config().notices().stream()
                                .map(notice -> object("level", "note",
                                        "message", object("text", notice))).toList())),
                "results", report.findings().stream().map(this::result).toList(),
                "properties", object("suppressed", report.config().suppressed().size(),
                        "inBaseline", report.config().inBaseline()));
        return object("$schema", SCHEMA, "version", "2.1.0", "runs", List.of(run));
    }

    private List<Map<String, Object>> notifications() {
        if (report.coverage().filesExamined() == 0 && report.coverage().notExamined().isEmpty()) {
            return List.of(object("level", "error", "message",
                    object("text", "There was no file that LEAKLENS can search.")));
        }
        return report.coverage().notExamined().stream().map(SarifOutput::notification).toList();
    }

    private static Map<String, Object> notification(SkippedPath path) {
        return object("level", "error",
                "message", object("text", "Not fully examined: "
                        + path.reason().displayName().toLowerCase(Locale.ROOT)),
                "locations", List.of(object("physicalLocation", object("artifactLocation",
                        object("uri", toUri(path.relativePath()))))));
    }

    private Map<String, Object> result(Finding finding) {
        String ruleId = finding.getPlace().ruleId();
        String advice = advisor.stepsFor(finding.getType()).getFirst();
        return object("ruleId", ruleId, "ruleIndex", ruleIds.indexOf(ruleId),
                "level", level(report.severityOf(finding)),
                "message", object("text", "Potential credential: "
                        + finding.getType().displayName() + ", risk " + finding.getRiskScore()
                        + " of 100. " + Names.reason(finding) + ". " + advice),
                "locations", List.of(object("physicalLocation", object(
                        "artifactLocation", object("uri", toUri(finding.getRelativePath())),
                        "region", object("startLine", finding.getLineNumber(),
                                "startColumn", finding.getPlace().column())))),
                "partialFingerprints", object(FINGERPRINT, finding.getPlace().id()),
                "properties", object("severity", Names.of(report.severityOf(finding)),
                        "score", finding.getRiskScore(), "confidence", finding.getConfidence()));
    }

    private static String level(Severity severity) {
        return switch (severity) {
            case CRITICAL, HIGH -> "error";
            case MEDIUM -> "warning";
            case LOW, INFORMATIONAL -> "note";
        };
    }

    /** Escapes everything that has a meaning in an address, such as a space, "%", "#" or ":". */
    static String toUri(String relativePath) {
        StringBuilder uri = new StringBuilder();
        for (byte part : relativePath.getBytes(StandardCharsets.UTF_8)) {
            char character = (char) (part & 0xFF);
            if (character < 128 && (Character.isLetterOrDigit(character)
                    || NOT_ESCAPED.indexOf(character) >= 0)) {
                uri.append(character);
            } else {
                uri.append(String.format("%%%02X", (int) character));
            }
        }
        return uri.toString();
    }
}
