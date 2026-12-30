package com.leaklens.service;

import java.time.Instant;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;

import com.leaklens.model.CaseEvent;
import com.leaklens.model.CheckResult;
import com.leaklens.model.ExposureTimeline;
import com.leaklens.model.HistoryGap;
import com.leaklens.model.Investigation;
import com.leaklens.model.InvestigationScope;

/**
 * Decides what an investigation proves about a credential.
 *
 * <p>Finding it is always proof. Not finding it only is if the investigation looked everywhere
 * the credential was found before, and if nothing there was skipped. This never says anything
 * about whether the credential still works, because LEAKLENS does not contact the service.
 */
public class RemediationVerificationService {

    /**
     * Checks one credential.
     *
     * @param fingerprint   the credential
     * @param earlierScopes what was searched each time the credential was found
     */
    public CaseEvent check(String fingerprint, Investigation investigation,
            Set<InvestigationScope> earlierScopes, Instant now) {
        Optional<ExposureTimeline> timeline = investigation.timelines().stream()
                .filter(item -> item.fingerprint().equals(fingerprint)).findFirst();
        boolean covered = earlierScopes.stream().allMatch(investigation.scope()::covers);
        Set<HistoryGap> historyGaps = EnumSet.noneOf(HistoryGap.class);
        historyGaps.addAll(investigation.gaps().keySet());
        boolean currentGap = historyGaps.remove(HistoryGap.CURRENT_FILE_NOT_READ);

        CheckResult current = timeline.isPresent() && timeline.get().inCurrentFiles()
                ? CheckResult.PRESENT
                : covered && !currentGap ? CheckResult.ABSENT : CheckResult.INCONCLUSIVE;
        CheckResult history = timeline.isPresent() && timeline.get().inHistory()
                ? CheckResult.PRESENT
                : covered && historyGaps.isEmpty() ? CheckResult.ABSENT : CheckResult.INCONCLUSIVE;
        return CaseEvent.check(current, history,
                describe(investigation, current, history, covered, currentGap, historyGaps), now);
    }

    private static String describe(Investigation investigation, CheckResult current,
            CheckResult history, boolean covered, boolean currentGap, Set<HistoryGap> gaps) {
        StringBuilder text = new StringBuilder("Current files")
                .append(investigation.headBranch().isEmpty() ? ""
                        : " on branch " + investigation.headBranch())
                .append(": ").append(current.displayName().toLowerCase())
                .append(". Git history of this copy: ")
                .append(history.displayName().toLowerCase()).append('.');
        boolean open = current == CheckResult.INCONCLUSIVE || history == CheckResult.INCONCLUSIVE;
        if (open && !covered) {
            text.append(" This investigation included fewer files than one that found the "
                    + "credential.");
        }
        if (current == CheckResult.INCONCLUSIVE && currentGap) {
            text.append(' ').append(HistoryGap.CURRENT_FILE_NOT_READ.description()).append('.');
        }
        if (history == CheckResult.INCONCLUSIVE) {
            gaps.forEach(gap -> text.append(' ').append(gap.description()).append('.'));
        }
        return text.toString();
    }
}
