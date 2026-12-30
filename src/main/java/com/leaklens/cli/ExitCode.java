package com.leaklens.cli;

import com.leaklens.model.Severity;
import com.leaklens.project.CheckReport;

/** How a command ended. Scripts rely on these numbers, so they never change. */
enum ExitCode {

    /** Everything was examined, and no finding reaches the threshold. */
    PASSED(0),
    /** Everything was examined, and at least one finding reaches the threshold. */
    FINDINGS(1),
    /** The arguments are not valid. Nothing was scanned. */
    INVALID_USE(2),
    /** The scan or its report could not be completed because of a problem. */
    FAILED(3),
    /** Something was not examined, whether or not there are findings. */
    INCOMPLETE(4);

    private final int number;

    ExitCode(int number) {
        this.number = number;
    }

    int number() {
        return number;
    }

    static ExitCode of(CheckReport report, Severity failOn) {
        if (!report.coverage().isComplete()) {
            return INCOMPLETE;
        }
        return report.findingsFrom(failOn).isEmpty() ? PASSED : FINDINGS;
    }
}
