package com.leaklens.controller;

import com.leaklens.model.ScanSummary;
import com.leaklens.model.Severity;

/** Lets one screen open another without knowing how the window is built. */
interface Navigator {

    void openNewScan();

    void openHistory();

    /** Opens the findings of one scan. */
    void openFindings(ScanSummary scan);

    /** Opens current findings of one severity that still need action, in all projects. */
    void openFindingsNeedingAction(Severity severity);
}
