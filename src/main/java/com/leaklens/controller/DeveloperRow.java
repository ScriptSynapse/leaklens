package com.leaklens.controller;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import com.leaklens.git.GitText;
import com.leaklens.model.CheckResult;
import com.leaklens.model.ExposureCase;
import com.leaklens.model.Finding;
import com.leaklens.model.Severity;
import com.leaklens.project.Baseline;
import com.leaklens.project.CheckReport;

/**
 * One line in Developer Mode.
 *
 * @param state    what became of the finding
 * @param id       identifier of the finding
 * @param rule     rule that reported it
 * @param path     its file, safe to show
 * @param finding  the finding, or empty if it only exists in the baseline
 * @param severity its severity, with changes from the configuration
 * @param item     case of the same credential in LEAKLENS FORENSICS, if there is one
 */
record DeveloperRow(State state, String id, String rule, String path, Optional<Finding> finding,
        Optional<Severity> severity, Optional<ExposureCase> item) {

    /** What became of a finding, compared with the configuration and baseline of the project. */
    enum State {
        NEW("New"),
        EXISTING("Existing"),
        SUPPRESSED("Suppressed"),
        RESOLVED("Resolved"),
        /** Nobody looked, so it may still be there. */
        NOT_CHECKED("Not checked");

        private final String displayName;

        State(String displayName) {
            this.displayName = displayName;
        }

        String displayName() {
            return displayName;
        }
    }

    /** Lists everything that a check found, the most important first. */
    static List<DeveloperRow> from(CheckReport report, List<ExposureCase> cases) {
        List<DeveloperRow> rows = new ArrayList<>();
        report.findings().forEach(item -> rows.add(of(State.NEW, item, report, cases)));
        report.config().baseline().existing()
                .forEach(item -> rows.add(of(State.EXISTING, item, report, cases)));
        report.config().suppressed()
                .forEach(item -> rows.add(of(State.SUPPRESSED, item, report, cases)));
        report.config().baseline().resolved()
                .forEach(item -> rows.add(of(State.RESOLVED, item)));
        report.config().baseline().notChecked()
                .forEach(item -> rows.add(of(State.NOT_CHECKED, item)));
        return rows;
    }

    private static DeveloperRow of(State state, Finding finding, CheckReport report,
            List<ExposureCase> cases) {
        return new DeveloperRow(state, finding.getPlace().id(), finding.getPlace().ruleId(),
                GitText.clean(finding.getRelativePath()), Optional.of(finding),
                Optional.of(report.severityOf(finding)), cases.stream().filter(item ->
                        item.fingerprint().equals(finding.getFingerprint())).findFirst());
    }

    private static DeveloperRow of(State state, Baseline.Entry entry) {
        return new DeveloperRow(state, entry.id(), GitText.clean(entry.rule()),
                GitText.clean(entry.path()), Optional.empty(), Optional.empty(), Optional.empty());
    }

    boolean isInGitHistory() {
        return history().equals(Optional.of(CheckResult.PRESENT));
    }

    /** What the newest investigation says about the credential, or empty if it says nothing. */
    Optional<CheckResult> history() {
        return item.flatMap(found -> found.progress().history());
    }

    String location() {
        return finding.map(found -> path + ":" + found.getLineNumber()).orElse(path);
    }
}
