package com.leaklens.controller;

import java.util.List;

import com.leaklens.model.ScanSummary;
import com.leaklens.util.Formats;

import javafx.scene.control.ComboBox;

/** Fills drop-down lists of scans. */
final class ScanChoices {

    /** Enough to find a scan by hand. Older ones are still counted in the remediation history. */
    static final int LIMIT = 200;

    private ScanChoices() {
    }

    static Choice<ScanSummary> choiceOf(ScanSummary scan) {
        // The number of findings helps to tell scans from the same minute apart.
        return new Choice<>(scan.projectName() + ", " + Formats.dateTime(scan.finishedAt()) + " ("
                + Formats.count(scan.totalFindings(), "finding") + ")", scan);
    }

    /**
     * Replaces the options and selects the scan with the given id. If it is not in the list,
     * the first scan is selected.
     */
    static void fill(ComboBox<Choice<ScanSummary>> box, List<ScanSummary> scans, Long selectedId) {
        List<Choice<ScanSummary>> choices = scans.stream().map(ScanChoices::choiceOf).toList();
        box.getItems().setAll(choices);
        box.setValue(choices.stream()
                .filter(choice -> selectedId != null && choice.value().id() == selectedId)
                .findFirst()
                .orElse(choices.isEmpty() ? null : choices.getFirst()));
    }

    /** Returns the selected scan, or null if there is none. */
    static ScanSummary selected(ComboBox<Choice<ScanSummary>> box) {
        return box.getValue() == null ? null : box.getValue().value();
    }
}
