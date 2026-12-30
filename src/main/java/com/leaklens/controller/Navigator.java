package com.leaklens.controller;

import java.nio.file.Path;

import com.leaklens.model.ScanSummary;
import com.leaklens.model.ScannedFinding;
import com.leaklens.model.Severity;

/** Lets one screen open another without knowing how the window is built. */
interface Navigator {

    void openNewScan();

    void openDeveloperMode();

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

    /** Opens the exposures of the chosen project. */
    void openExposureOverview();

    /** Opens the history of the chosen credential. */
    void openExposureReplay();

    /** Opens the remediation of the chosen credential. */
    void openClosure();

    /** Opens the case of the chosen credential. */
    void openCasebook();

    /** Opens the overview and investigates a project there. */
    void investigate(Path folder);
}
