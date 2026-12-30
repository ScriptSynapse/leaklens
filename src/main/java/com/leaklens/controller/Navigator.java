package com.leaklens.controller;

import com.leaklens.model.ScanSummary;
import com.leaklens.model.ScannedFinding;
import com.leaklens.model.Severity;

/** Lets one screen open another without knowing how the window is built. */
interface Navigator {

    void openNewScan();

    void openHistory();

    /** Compares a scan with the one before it. */
    void openComparison(ScanSummary scan);

    /** Prepares a report of one scan. */
    void openReport(ScanSummary scan);

    /** Opens the findings of one scan. */
    void openFindings(ScanSummary scan);

    /** Opens the scan of a finding, with that finding selected. */
    void openFinding(ScannedFinding finding);

    /** Opens current findings of one severity that still need action, in all projects. */
    void openFindingsNeedingAction(Severity severity);
}
