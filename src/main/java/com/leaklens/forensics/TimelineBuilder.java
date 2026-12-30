package com.leaklens.forensics;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.UnaryOperator;

import com.leaklens.exception.GitHistoryException;
import com.leaklens.exception.ScanCancelledException;
import com.leaklens.git.CommitChanges;
import com.leaklens.git.CommitHistory;
import com.leaklens.git.FileChange;
import com.leaklens.git.GitText;
import com.leaklens.model.CodeLocation;
import com.leaklens.model.CredentialType;
import com.leaklens.model.ExposureEvent;
import com.leaklens.model.ExposureEventKind;
import com.leaklens.model.ExposureTimeline;
import com.leaklens.model.GitCommit;
import com.leaklens.model.GitRef;
import com.leaklens.model.RefExposure;

/**
 * Reconstructs what happened to each credential.
 *
 * <p>Commits are visited from old to new. For each one, the builder knows which files contain
 * which credentials, by starting from the parent's files and applying the commit's changes. It
 * only uses the order of the commits. Their times are chosen by whoever creates them, so they
 * cannot decide what came first.
 */
class TimelineBuilder {

    /** Copying is what costs time and memory. Only a hostile history needs this much. */
    private static final long MAXIMUM_WORK = 50_000_000;
    private static final int MAXIMUM_EVENTS = 500_000;

    /** Where a credential is in one version of a file. */
    private record Spot(int line, int occurrences, boolean byValue) {
    }

    /**
     * What is known about a file in one commit.
     *
     * @param checked false if this version could not be read. The credentials are then those of
     *                the version before it, which may or may not still be there
     */
    private record FileState(Map<String, Spot> credentials, boolean checked) {
    }

    /** A credential in a file. */
    private record Place(String fingerprint, String path) {
    }

    /**
     * What one commit contains, and what it or any earlier commit contained. Commits that change
     * nothing share these collections with their parent, so they are never modified.
     */
    private record CommitState(Map<String, FileState> files, Set<Place> seenPlaces,
            Set<String> seen) {

        private static final CommitState EMPTY = new CommitState(Map.of(), Set.of(), Set.of());

        boolean contains(String fingerprint) {
            return files.values().stream()
                    .anyMatch(file -> file.checked() && file.credentials().containsKey(fingerprint));
        }

        boolean contains(Place place) {
            FileState file = files.get(place.path());
            return file != null && file.credentials().containsKey(place.fingerprint());
        }
    }

    /** Collects the parts of one timeline. */
    private static class Draft {

        private CredentialType type;
        private String preview;
        private final List<ExposureEvent> events = new ArrayList<>();
        private final List<RefExposure> refs = new ArrayList<>();
        private final List<CodeLocation> current = new ArrayList<>();
        private int commits;
        private int lastCommit = -1;
        private int riskScore;

        /** A specific type says more than "looks random", so it is preferred. */
        void describe(CredentialType newType, String newPreview) {
            if (type == null || type == CredentialType.HIGH_ENTROPY_STRING) {
                type = newType;
                preview = newPreview;
            }
        }
    }

    private final CommitHistory history;
    private final VersionResults versions;
    private final UnaryOperator<String> cleaner;
    private final Map<String, Draft> drafts = new TreeMap<>();
    private final Map<String, CommitState> states = new HashMap<>();
    /** The credentials in each different set of files, which many commits can share. */
    private final Map<Map<String, FileState>, Set<String>> contents = new IdentityHashMap<>();
    private final Map<String, GitCommit> cleanCommits = new HashMap<>();
    private final Map<String, String> readablePaths = new HashMap<>();
    private long work;
    private int events;

    /** @param cleaner hides credentials in names from the repository */
    TimelineBuilder(CommitHistory history, VersionResults versions,
            UnaryOperator<String> cleaner) {
        this.history = history;
        this.versions = versions;
        this.cleaner = cleaner;
    }

    /** @param current credentials in the files on disk. Their paths are not clean yet */
    List<ExposureTimeline> build(List<CurrentSighting> current)
            throws GitHistoryException, ScanCancelledException {
        for (CommitChanges commit : history.commits()) {
            if (Thread.currentThread().isInterrupted()) {
                throw new ScanCancelledException();
            }
            states.put(commit.commit().hash(), visit(commit));
        }
        countCommits();
        findRefs();
        for (CurrentSighting item : current) {
            Sighting sighting = item.sighting();
            Draft draft = drafts.computeIfAbsent(sighting.fingerprint(), key -> new Draft());
            draft.describe(sighting.type(), sighting.maskedPreview());
            draft.current.add(new CodeLocation(cleaner.apply(GitText.clean(item.path())),
                    sighting.lineNumber(), sighting.byValue()));
            draft.riskScore = Math.max(draft.riskScore, item.riskScore());
        }
        List<ExposureTimeline> timelines = new ArrayList<>();
        drafts.forEach((fingerprint, draft) -> timelines.add(new ExposureTimeline(fingerprint,
                draft.type, draft.preview, draft.events, draft.commits,
                draft.lastCommit < 0 ? Optional.empty()
                        : Optional.of(clean(history.commits().get(draft.lastCommit).commit())),
                draft.refs, draft.current,
                draft.riskScore == 0 ? Optional.empty() : Optional.of(draft.riskScore))));
        return timelines;
    }

    private CommitState visit(CommitChanges commit) throws GitHistoryException {
        List<CommitState> parents = commit.boundary() ? List.of()
                : commit.commit().parents().stream().map(states::get).toList();
        CommitState before = parents.isEmpty() ? CommitState.EMPTY : parents.getFirst();
        CommitState inherited = combine(before, parents);

        Map<String, FileChange> changes = new LinkedHashMap<>();
        Map<String, FileState> after = new LinkedHashMap<>();
        for (FileChange change : commit.changes()) {
            FileState old = before.files().get(change.path());
            FileState next = examine(change, old);
            if (old != null || !next.credentials().isEmpty()) {
                changes.put(change.path(), change);
                after.put(change.path(), next);
            }
        }
        if (changes.isEmpty()) {
            return inherited;
        }

        Map<String, Deque<String>> lost = findLost(before, after);
        Set<Place> seenPlaces = copy(inherited.seenPlaces());
        Set<String> seen = copy(inherited.seen());
        for (FileChange change : changes.values()) {
            FileState old = before.files().get(change.path());
            FileState next = after.get(change.path());
            for (Map.Entry<String, Spot> entry : next.credentials().entrySet()) {
                String fingerprint = entry.getKey();
                boolean kept = old != null && old.credentials().containsKey(fingerprint);
                ExposureEventKind kind;
                String from = "";
                if (!next.checked()) {
                    kind = ExposureEventKind.UNCHECKED;
                } else if (kept) {
                    kind = ExposureEventKind.CHANGED;
                    if (parents.size() > 1) {
                        continue; // The merged commits already show this change.
                    }
                } else {
                    kind = arrival(commit, fingerprint, change.path(), inherited, parents, lost);
                    if (kind == ExposureEventKind.MOVED) {
                        from = lost.get(fingerprint).poll();
                    }
                }
                add(kind, commit.commit(), fingerprint, change, from, entry.getValue());
                seenPlaces.add(new Place(fingerprint, change.path()));
                seen.add(fingerprint);
            }
        }
        for (Map.Entry<String, Deque<String>> entry : lost.entrySet()) {
            for (String path : entry.getValue()) {
                add(removal(entry.getKey(), path, parents), commit.commit(), entry.getKey(),
                        changes.get(path), "", new Spot(0, 0, false));
            }
        }
        Map<String, FileState> files = new HashMap<>(before.files());
        spend(files.size());
        after.forEach((path, state) -> {
            if (state.credentials().isEmpty()) {
                files.remove(path);
            } else {
                files.put(path, state);
            }
        });
        return new CommitState(files, seenPlaces, seen);
    }

    /** Adds what the other sides of a merge contained to what the main side contained. */
    private CommitState combine(CommitState main, List<CommitState> parents)
            throws GitHistoryException {
        Set<Place> places = main.seenPlaces();
        Set<String> seen = main.seen();
        for (CommitState parent : parents) {
            if (parent.seenPlaces() == places) {
                continue;
            }
            spend(parent.seenPlaces().size());
            if (!places.containsAll(parent.seenPlaces())) {
                places = copy(places);
                places.addAll(parent.seenPlaces());
                seen = copy(seen);
                seen.addAll(parent.seen());
            }
        }
        return new CommitState(main.files(), places, seen);
    }

    /** Finds what a new version of a file contains. */
    private FileState examine(FileChange change, FileState old) {
        if (change.blob().isEmpty()) {
            return new FileState(Map.of(), true);
        }
        if (versions.unread().contains(change.blob())) {
            return new FileState(old == null ? Map.of() : old.credentials(), false);
        }
        List<Sighting> sightings = versions.sightings().getOrDefault(
                new FileVersion(change.blob(), HistoryScanner.extensionOf(change.path())), List.of());
        Map<String, Spot> credentials = new LinkedHashMap<>();
        for (Sighting sighting : sightings) {
            drafts.computeIfAbsent(sighting.fingerprint(), key -> new Draft())
                    .describe(sighting.type(), sighting.maskedPreview());
            credentials.merge(sighting.fingerprint(),
                    new Spot(sighting.lineNumber(), 1, sighting.byValue()),
                    (first, next) -> new Spot(first.line(), first.occurrences() + 1,
                            first.byValue() && next.byValue()));
        }
        return new FileState(credentials, true);
    }

    /** Lists the files that no longer have a credential, for each credential. */
    private static Map<String, Deque<String>> findLost(CommitState before,
            Map<String, FileState> after) {
        Map<String, Deque<String>> lost = new TreeMap<>();
        after.forEach((path, next) -> {
            FileState old = before.files().get(path);
            if (old != null) {
                for (String fingerprint : old.credentials().keySet()) {
                    if (!next.credentials().containsKey(fingerprint)) {
                        lost.computeIfAbsent(fingerprint, key -> new ArrayDeque<>()).add(path);
                    }
                }
            }
        });
        return lost;
    }

    private ExposureEventKind arrival(CommitChanges commit, String fingerprint, String path,
            CommitState inherited, List<CommitState> parents, Map<String, Deque<String>> lost)
            throws GitHistoryException {
        if (commit.boundary()) {
            return ExposureEventKind.ALREADY_PRESENT;
        }
        for (CommitState parent : parents) {
            spend(parent.files().size());
        }
        if (parents.stream().skip(1).anyMatch(parent -> parent.contains(fingerprint))) {
            return ExposureEventKind.MERGED;
        }
        if (!lost.getOrDefault(fingerprint, new ArrayDeque<>()).isEmpty()) {
            return ExposureEventKind.MOVED;
        }
        if (!inherited.seen().contains(fingerprint)) {
            return ExposureEventKind.INTRODUCED;
        }
        boolean elsewhere = parents.getFirst().contains(fingerprint);
        return elsewhere && !inherited.seenPlaces().contains(new Place(fingerprint, path))
                ? ExposureEventKind.COPIED : ExposureEventKind.REINTRODUCED;
    }

    /** A side that had the credential before and lacks it now is where it was removed. */
    private static ExposureEventKind removal(String fingerprint, String path,
            List<CommitState> parents) {
        Place place = new Place(fingerprint, path);
        return parents.stream().skip(1).anyMatch(parent -> parent.seenPlaces().contains(place)
                && !parent.contains(place))
                ? ExposureEventKind.MERGED_REMOVAL : ExposureEventKind.REMOVED;
    }

    private void add(ExposureEventKind kind, GitCommit commit, String fingerprint,
            FileChange change, String from, Spot spot) throws GitHistoryException {
        if (++events > MAXIMUM_EVENTS) {
            throw tooLarge();
        }
        drafts.get(fingerprint).events.add(new ExposureEvent(kind, clean(commit),
                readable(change.path()), from.isEmpty() ? "" : readable(from), spot.line(),
                spot.occurrences(), spot.byValue(), change.blob()));
    }

    /** Commits with the same files share them, so each different set is counted only once. */
    private void countCommits() throws GitHistoryException {
        Map<Map<String, FileState>, int[]> groups = new IdentityHashMap<>();
        for (int i = 0; i < history.commits().size(); i++) {
            int[] group = groups.computeIfAbsent(
                    states.get(history.commits().get(i).commit().hash()).files(), key -> new int[2]);
            group[0]++;
            group[1] = i;
        }
        for (Map.Entry<Map<String, FileState>, int[]> group : groups.entrySet()) {
            Set<String> contained = new HashSet<>();
            for (FileState file : group.getKey().values()) {
                spend(file.credentials().size());
                if (file.checked()) {
                    contained.addAll(file.credentials().keySet());
                }
            }
            contents.put(group.getKey(), contained);
            for (String fingerprint : contained) {
                Draft draft = drafts.get(fingerprint);
                draft.commits += group.getValue()[0];
                draft.lastCommit = Math.max(draft.lastCommit, group.getValue()[1]);
            }
        }
    }

    private void findRefs() throws GitHistoryException {
        for (GitRef ref : history.refs()) {
            CommitState state = states.get(ref.commit());
            if (state == null) {
                continue; // Beyond the limit for commits, which is reported as a gap.
            }
            GitRef readable = new GitRef(cleaner.apply(GitText.clean(ref.name())), ref.kind(),
                    ref.commit());
            Set<String> atTip = contents.get(state.files());
            spend(state.seen().size());
            for (String fingerprint : state.seen()) {
                drafts.get(fingerprint).refs.add(
                        new RefExposure(readable, atTip.contains(fingerprint)));
            }
        }
    }

    private GitCommit clean(GitCommit commit) {
        return cleanCommits.computeIfAbsent(commit.hash(), hash -> new GitCommit(hash,
                commit.parents(), cleaner.apply(commit.authorName()),
                cleaner.apply(commit.authorEmail()), commit.authoredAt(), commit.committedAt()));
    }

    private String readable(String path) {
        return readablePaths.computeIfAbsent(path, key -> cleaner.apply(GitText.decode(key)));
    }

    private <T> Set<T> copy(Set<T> original) throws GitHistoryException {
        spend(original.size());
        return new HashSet<>(original);
    }

    private void spend(long amount) throws GitHistoryException {
        work += amount;
        if (work > MAXIMUM_WORK) {
            throw tooLarge();
        }
    }

    private static GitHistoryException tooLarge() {
        return new GitHistoryException("This history has more credentials and changes than "
                + "LEAKLENS can trace.", "Exclude folders or file types in the settings, then try "
                + "again.");
    }
}
