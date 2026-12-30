package com.leaklens.output;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.leaklens.config.AppInfo;
import com.leaklens.model.Coverage;
import com.leaklens.model.Finding;
import com.leaklens.model.Severity;
import com.leaklens.project.CheckReport;
import com.leaklens.remediation.RemediationAdvisor;

/**
 * Builds the JSON report. Other programs rely on it: new fields may be added, but any other change
 * needs a new {@link #SCHEMA_VERSION}.
 */
final class JsonOutput {

    static final int SCHEMA_VERSION = 1;

    private final CheckReport report;
    private final Severity failOn;
    private final Map<String, Integer> credentials;
    private final RemediationAdvisor advisor = new RemediationAdvisor();

    JsonOutput(CheckReport report, Severity failOn) {
        this.report = report;
        this.failOn = failOn;
        this.credentials = Names.numberCredentials(report.findings());
    }

    Map<String, Object> create() {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("schemaVersion", SCHEMA_VERSION);
        root.put("tool", object("name", "LEAKLENS", "version", AppInfo.version()));
        root.put("scope", report.coverage().staged() ? "staged" : "all");
        root.put("complete", report.coverage().isComplete());
        root.put("failOn", Names.of(failOn));
        root.put("findingsAtThreshold", report.findingsFrom(failOn).size());
        root.put("coverage", coverage(report.coverage()));
        root.put("configuration", configuration());
        root.put("findings", report.findings().stream().map(this::finding).toList());
        return root;
    }

    private static Map<String, Object> coverage(Coverage coverage) {
        Map<String, Object> leftOut = new LinkedHashMap<>();
        coverage.leftOut().forEach((reason, count) -> leftOut.put(Names.of(reason), count));
        return object("filesExamined", coverage.filesExamined(), "leftOut", leftOut,
                "notExamined", coverage.notExamined().stream().map(path -> object(
                        "path", path.relativePath(), "reason", Names.of(path.reason()))).toList());
    }

    private Map<String, Object> configuration() {
        return object("used", report.config().present(),
                "inBaseline", report.config().inBaseline(),
                "suppressed", report.config().suppressed().stream().map(finding -> object(
                        "id", finding.getPlace().id(), "ruleId", finding.getPlace().ruleId(),
                        "severity", Names.of(report.severityOf(finding)),
                        "path", finding.getRelativePath(),
                        "line", finding.getLineNumber())).toList(),
                "notices", report.config().notices());
    }

    private Map<String, Object> finding(Finding finding) {
        Map<String, Object> result = object(
                "id", finding.getPlace().id(),
                "ruleId", finding.getPlace().ruleId(),
                "ruleDescription", report.rules().get(finding.getPlace().ruleId()),
                "type", Names.of(finding.getType()),
                "severity", Names.of(report.severityOf(finding)),
                "scoreSeverity", Names.of(finding.getSeverity()),
                "score", finding.getRiskScore(),
                "confidence", finding.getConfidence(),
                "path", finding.getRelativePath(),
                "line", finding.getLineNumber(),
                "column", finding.getPlace().column(),
                "preview", finding.getMaskedPreview());
        result.put("credential", credentials.get(finding.getFingerprint()));
        result.put("risk", finding.getRisk().factors().stream().map(factor -> object(
                "name", factor.name(), "points", factor.points(), "maximum", factor.maximum(),
                "explanation", factor.explanation())).toList());
        result.put("advice", List.copyOf(advisor.stepsFor(finding.getType())));
        return result;
    }

    /** Creates a map that keeps its order from names and values in turn. */
    static Map<String, Object> object(Object... namesAndValues) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < namesAndValues.length; i += 2) {
            map.put((String) namesAndValues[i], namesAndValues[i + 1]);
        }
        return map;
    }
}
