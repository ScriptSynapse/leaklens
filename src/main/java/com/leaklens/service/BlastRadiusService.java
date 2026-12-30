package com.leaklens.service;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

import com.leaklens.analysis.FileContext;
import com.leaklens.model.BlastRadius;
import com.leaklens.model.ExposureEvent;
import com.leaklens.model.ExposureEventKind;
import com.leaklens.model.ExposureTimeline;
import com.leaklens.model.GitCommit;
import com.leaklens.model.RiskFactor;
import com.leaklens.model.SourceFile;
import com.leaklens.util.FileTypes;
import com.leaklens.util.Formats;

/**
 * Scores how far a credential spread, using only what an investigation found. It says nothing
 * about access from outside, because a repository cannot show that.
 */
public class BlastRadiusService {

    private static final String CURRENT_NAME = "Current code";
    private static final String FILES_NAME = "Files";
    private static final String REFS_NAME = "Branches and tags";
    private static final String HISTORY_NAME = "Git history";
    private static final String DEPLOYMENT_NAME = "Deployment files";
    private static final String COMMITS_NAME = "Commits";
    private static final String DURATION_NAME = "Duration";

    private static final int CURRENT = 20;
    private static final int FILES = 15;
    private static final int REFS = 15;
    private static final int HISTORY = 15;
    private static final int DEPLOYMENT = 15;
    private static final int CONFIGURATION = 8;
    private static final int COMMITS = 10;
    private static final int DURATION = 10;

    /** Files that describe how software is built or installed. */
    private static final Pattern DEPLOYMENT_PATH = Pattern.compile(
            "(?:^|/)(?:docker-compose|compose|kubernetes|k8s|helm|deploy(?:ment)?|"
                    + "\\.github/workflows|\\.gitlab-ci|jenkinsfile|ansible|terraform)");

    /** @param investigatedAt when the investigation ended, for credentials that are still there */
    public BlastRadius assess(ExposureTimeline timeline, Instant investigatedAt) {
        return new BlastRadius(List.of(current(timeline), files(timeline), refs(timeline),
                history(timeline), deployment(timeline), commits(timeline),
                duration(timeline, investigatedAt)));
    }

    /**
     * Lists what a factor was counted from, so that the user can check it.
     *
     * @param factor one of the factors of this timeline's score
     */
    public List<String> evidence(RiskFactor factor, ExposureTimeline timeline) {
        return switch (factor.name()) {
            case CURRENT_NAME -> timeline.current().stream()
                    .map(place -> place.relativePath() + ":" + place.lineNumber()).toList();
            case FILES_NAME -> timeline.paths();
            case REFS_NAME -> timeline.refs().stream().map(ref -> ref.ref().kind().displayName()
                    + " " + ref.ref().name() + (ref.atTip() ? " (newest commit)"
                            : " (older commits)")).toList();
            case DEPLOYMENT_NAME -> timeline.paths().stream()
                    .filter(path -> isDeployment(path) || contextOf(path) == FileContext.CONFIGURATION)
                    .toList();
            case HISTORY_NAME, COMMITS_NAME, DURATION_NAME -> timeline.events().stream()
                    .map(event -> event.commit().shortHash() + " " + event.commit().committedAt()
                            .map(Formats::dateTime).orElse("no date") + ": "
                            + event.kind().displayName()).distinct().toList();
            default -> throw new IllegalArgumentException("Unknown factor " + factor.name());
        };
    }

    private static RiskFactor current(ExposureTimeline timeline) {
        long places = timeline.current().size();
        return new RiskFactor(CURRENT_NAME, places > 0 ? CURRENT : 0, CURRENT, places > 0
                ? "in " + Formats.count(places, "place") + " in the files on disk"
                : "not found in the files on disk");
    }

    private static RiskFactor files(ExposureTimeline timeline) {
        int files = timeline.paths().size();
        return new RiskFactor(FILES_NAME, grow(files, FILES, 1, 2, 5), FILES,
                Formats.count(files, "file") + " contained it, now or earlier");
    }

    private static RiskFactor refs(ExposureTimeline timeline) {
        int refs = timeline.refs().size();
        return new RiskFactor(REFS_NAME, grow(refs, REFS, 1, 3, 8), REFS, refs == 0
                ? "no branch or tag leads to it"
                : refs == 1 ? "1 branch or tag leads to it"
                : Formats.number(refs) + " branches or tags lead to it");
    }

    private static RiskFactor history(ExposureTimeline timeline) {
        return new RiskFactor(HISTORY_NAME, timeline.inHistory() ? HISTORY : 0, HISTORY,
                timeline.inHistory() ? "anyone with a copy of the repository can still read it"
                        : "not found in a commit");
    }

    private static RiskFactor deployment(ExposureTimeline timeline) {
        for (String path : timeline.paths()) {
            if (isDeployment(path)) {
                return new RiskFactor(DEPLOYMENT_NAME, DEPLOYMENT, DEPLOYMENT,
                        "it was in " + path + ", which looks like a file for running the "
                                + "software");
            }
        }
        for (String path : timeline.paths()) {
            if (contextOf(path) == FileContext.CONFIGURATION) {
                return new RiskFactor(DEPLOYMENT_NAME, CONFIGURATION, DEPLOYMENT,
                        "it was in the configuration file " + path);
            }
        }
        return new RiskFactor(DEPLOYMENT_NAME, 0, DEPLOYMENT,
                "no configuration or deployment file contained it");
    }

    private static boolean isDeployment(String path) {
        FileContext context = contextOf(path);
        return context == FileContext.PRODUCTION || context == FileContext.ENVIRONMENT
                || context != FileContext.TEST_OR_EXAMPLE
                && DEPLOYMENT_PATH.matcher(path.toLowerCase(Locale.ROOT)).find();
    }

    private static FileContext contextOf(String path) {
        String extension = FileTypes.extensionOf(path.substring(path.lastIndexOf('/') + 1));
        // Only the relative path and extension matter here, and a path from Git need not be valid.
        return FileContext.of(new SourceFile(Path.of(""), path, extension, 0));
    }

    private static RiskFactor commits(ExposureTimeline timeline) {
        return new RiskFactor(COMMITS_NAME, grow(timeline.commits(), COMMITS, 1, 10, 100), COMMITS,
                Formats.count(timeline.commits(), "commit") + " contain"
                        + (timeline.commits() == 1 ? "s" : "") + " it");
    }

    private static RiskFactor duration(ExposureTimeline timeline, Instant investigatedAt) {
        Optional<Duration> duration = measure(timeline, investigatedAt);
        if (duration.isEmpty()) {
            return new RiskFactor(DURATION_NAME, 0, DURATION, timeline.inHistory()
                    ? "the commits have no usable times" : "it was never committed");
        }
        long days = duration.get().toDays();
        return new RiskFactor(DURATION_NAME, grow((int) Math.min(days, 100_000), DURATION, 1, 30, 365),
                DURATION, (days == 0 ? "less than a day" : Formats.count(days, "day"))
                        + " in the code, going by the times in the commits");
    }

    /**
     * Measures from the first commit with the credential until its last removal, or until now if
     * a file still has it. Anyone can choose the times of a commit, so impossible ones are not
     * used.
     */
    private static Optional<Duration> measure(ExposureTimeline timeline, Instant investigatedAt) {
        Optional<Instant> start = timeline.firstSeen().map(ExposureEvent::commit)
                .flatMap(GitCommit::committedAt);
        Optional<Instant> end = timeline.inCurrentFiles() ? Optional.of(investigatedAt)
                : timeline.events().reversed().stream()
                        .filter(event -> event.kind() == ExposureEventKind.REMOVED
                                || event.kind() == ExposureEventKind.MERGED_REMOVAL)
                        .findFirst().map(ExposureEvent::commit).or(timeline::lastSeenIn)
                        .flatMap(GitCommit::committedAt);
        return start.isPresent() && end.isPresent() && !end.get().isBefore(start.get())
                ? Optional.of(Duration.between(start.get(), end.get())) : Optional.empty();
    }

    /** Gives a third of the points from the first limit, two thirds from the second, and all. */
    private static int grow(int amount, int points, int first, int second, int third) {
        int steps = amount >= third ? 3 : amount >= second ? 2 : amount >= first ? 1 : 0;
        return points * steps / 3;
    }
}
