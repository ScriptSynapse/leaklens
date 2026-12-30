package com.leaklens.project;

import java.time.LocalDate;
import java.util.Optional;

import com.leaklens.git.GitText;

/** Prepares an entry that a person can paste into {@value ProjectConfig#FILE}. */
public final class SuppressionText {

    private SuppressionText() {
    }

    /**
     * Returns the entry, with the lines before it that the configuration does not have yet.
     *
     * @param reason  why the finding is accepted, which must not be blank
     * @param expires last day on which it is accepted, or empty for no end
     */
    public static String create(ProjectConfig config, String findingId, String reason,
            Optional<LocalDate> expires) {
        if (reason.isBlank()) {
            throw new IllegalArgumentException("A suppression needs a reason");
        }
        String quoted = GitText.clean(reason.strip()).replace("\\", "\\\\").replace("\"", "\\\"");
        return (config.present() ? "" : "version: 1\n")
                + (config.suppressions().isEmpty() ? "suppressions:\n" : "")
                + "  - id: " + findingId + "\n    reason: \"" + quoted + "\"\n"
                + expires.map(day -> "    expires: " + day + "\n").orElse("");
    }
}
