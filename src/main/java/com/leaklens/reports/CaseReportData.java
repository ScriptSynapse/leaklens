package com.leaklens.reports;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import com.leaklens.model.CaseEvent;
import com.leaklens.model.CaseFile;
import com.leaklens.model.CaseProgress;
import com.leaklens.model.CheckResult;
import com.leaklens.model.ExposureEvent;
import com.leaklens.model.ExposureTimeline;
import com.leaklens.model.Severity;
import com.leaklens.util.Formats;

/**
 * Everything the report of a case shows, whatever its format. It is made from saved data, which
 * holds no credential values.
 *
 * @param file           the case and its evidence
 * @param includeNotes   whether to include text the user typed
 * @param includeAuthors whether to include names and addresses from commits
 * @param createdAt      when the report was created
 */
public record CaseReportData(CaseFile file, boolean includeNotes, boolean includeAuthors,
        Instant createdAt) {

    static final String DISCLAIMER = "Detected values are never included. Rotation is stated by "
            + "the user, and LEAKLENS cannot verify it. A verified absence covers this copy of the "
            + "repository and the files that were searched, not servers, forks or other copies. "
            + "Names and times in commits are chosen by whoever creates them.";

    /** Facts about the case, in display order. */
    Map<String, String> facts() {
        Map<String, String> facts = describe(file);
        facts.put("Report created", Formats.dateTime(createdAt));
        return facts;
    }

    /** Describes a case in the same words for reports and the screen. */
    public static Map<String, String> describe(CaseFile file) {
        CaseProgress progress = file.exposureCase().progress();
        Map<String, String> facts = new LinkedHashMap<>();
        facts.put("Case", file.exposureCase().number());
        facts.put("Project", file.exposureCase().projectName());
        facts.put("Credential", file.exposureCase().type().displayName());
        facts.put("Value (masked)", file.exposureCase().maskedPreview());
        facts.put("Credential ID", file.exposureCase().fingerprint().substring(0, 8));
        facts.put("State", progress.describe());
        facts.put("Rotation", progress.rotationAttested() ? "Stated by the user, not verified"
                : progress.rotation().isPresent() ? "Requested" : "Not stated");
        facts.put("Current files", progress.current().map(CheckResult::displayName).orElse("-"));
        facts.put("Git history", progress.history().map(CheckResult::displayName).orElse("-"));
        facts.put("Risk of current findings", file.stillFound()
                ? file.timeline().flatMap(ExposureTimeline::riskScore).map(score ->
                        score + " (" + Severity.fromScore(score).displayName() + ")").orElse("None")
                : "None");
        file.radius().ifPresent(radius -> facts.put("Blast radius",
                radius.score() + " of 100 (" + radius.level() + ")"));
        facts.put("Opened", Formats.dateTime(file.exposureCase().openedAt()));
        file.latest().ifPresent(saved -> {
            var investigation = saved.investigation();
            facts.put("Newest investigation", Formats.dateTime(investigation.finishedAt()) + ", "
                    + Formats.count(investigation.commits(), "commit"));
            facts.put("Not examined", investigation.complete() ? "Nothing within its settings"
                    : investigation.gaps().keySet().stream().map(gap -> gap.description() + ".")
                            .collect(Collectors.joining(" ")));
            facts.put("File types", String.join(", ", investigation.scope().extensions()));
            facts.put("Excluded folders",
                    String.join(", ", investigation.scope().excludedDirectories()));
        });
        return facts;
    }

    List<ExposureEvent> events() {
        return file.timeline().map(ExposureTimeline::events).orElse(List.of());
    }

    /** What the user typed is only included if they chose that. */
    String detail(CaseEvent event) {
        return !event.byUser() || includeNotes ? event.detail()
                : event.detail().isEmpty() ? "" : "(text not included)";
    }

    String describeAuthor(ExposureEvent event) {
        if (!includeAuthors) {
            return "";
        }
        List<String> parts = new ArrayList<>();
        if (!event.commit().authorName().isEmpty()) {
            parts.add(event.commit().authorName());
        }
        if (!event.commit().authorEmail().isEmpty()) {
            parts.add("<" + event.commit().authorEmail() + ">");
        }
        return String.join(" ", parts);
    }

    static String describeTime(ExposureEvent event) {
        return event.commit().committedAt().map(Formats::dateTime).orElse("No date");
    }

    static String describePlace(ExposureEvent event) {
        return event.relativePath() + (event.lineNumber() == 0 ? "" : ":" + event.lineNumber());
    }
}
