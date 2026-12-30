package com.leaklens.controller;

import java.util.HashMap;
import java.util.Map;

import javafx.scene.control.TextArea;

/**
 * Keeps text that was typed but not saved with the case it is about. Without this, choosing
 * another case could add the text to the wrong one.
 */
final class NoteDrafts {

    private final TextArea field;
    private final Map<Long, String> drafts = new HashMap<>();
    private Long shown;

    NoteDrafts(TextArea field) {
        this.field = field;
    }

    void show(long caseId) {
        if (shown != null && shown == caseId) {
            return;
        }
        keep();
        shown = caseId;
        field.setText(drafts.getOrDefault(caseId, ""));
    }

    /** Forgets the text of a case after it was saved, unless the user has changed it since. */
    void saved(long caseId, String text) {
        keep();
        if (drafts.remove(caseId, text) && shown == caseId) {
            field.clear();
        }
    }

    boolean hasUnsaved() {
        keep();
        return !drafts.isEmpty();
    }

    private void keep() {
        if (shown == null) {
            return;
        }
        if (field.getText().isBlank()) {
            drafts.remove(shown);
        } else {
            drafts.put(shown, field.getText());
        }
    }
}
