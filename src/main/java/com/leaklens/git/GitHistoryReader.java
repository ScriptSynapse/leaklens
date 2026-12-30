package com.leaklens.git;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;

import com.leaklens.exception.GitHistoryException;
import com.leaklens.exception.ScanCancelledException;
import com.leaklens.model.GitCommit;
import com.leaklens.model.GitRef;
import com.leaklens.model.HistoryGap;

/** Reads the commits of a repository, and the old file versions they contain. */
public final class GitHistoryReader implements AutoCloseable {

    /** Receives old file versions, one at a time. */
    public interface FileVersions {

        void onFile(String blob, byte[] content) throws InterruptedException;

        void onUnread(String blob, HistoryGap reason);
    }

    private static final int MAXIMUM_LINE = 1024 * 1024;
    private static final int MAXIMUM_NAME = 200;
    /** Separated by zero bytes, which cannot occur in any of these fields. */
    private static final String FIELDS = "%H%x00%P%x00%an%x00%ae%x00%at%x00%ct";
    private static final int FIELD_COUNT = 6;
    /** Milliseconds of the year 9999. A later time can only be nonsense. */
    private static final long LATEST_SECOND = 253_402_300_799L;
    /** How often reading continues after a damaged object, which makes Git stop. */
    private static final int MAXIMUM_RESTARTS = 50;

    private final GitCommands commands;
    private final GitRepository repository;
    private final HistoryLimits limits;

    private GitHistoryReader(GitCommands commands, GitRepository repository, HistoryLimits limits) {
        this.commands = commands;
        this.repository = repository;
        this.limits = limits;
    }

    public static GitHistoryReader open(Path program, GitRepository repository,
            HistoryLimits limits) throws IOException {
        return new GitHistoryReader(GitCommands.open(program, repository, limits.time()),
                repository, limits);
    }

    /**
     * Reads all reachable commits.
     *
     * @param relevant decides by its readable path whether a file matters
     */
    public CommitHistory readCommits(Predicate<String> relevant)
            throws IOException, GitHistoryException, ScanCancelledException {
        Map<HistoryGap, Integer> gaps = new EnumMap<>(HistoryGap.class);
        List<GitRef> refs = resolveRefs(gaps);
        List<GitCommit> commits = listCommits(refs);
        Set<String> boundaries = findBoundaries(commits, gaps);
        Map<String, List<FileChange>> changes = listChanges(commits, boundaries, relevant);
        List<CommitChanges> history = new ArrayList<>();
        for (GitCommit commit : commits) {
            history.add(new CommitChanges(commit, boundaries.contains(commit.hash()),
                    changes.getOrDefault(commit.hash(), List.of())));
        }
        return new CommitHistory(history, refs, gaps);
    }

    /** Follows each tag to its commit, and leaves out names whose commit is missing. */
    private List<GitRef> resolveRefs(Map<HistoryGap, Integer> gaps)
            throws IOException, GitHistoryException, ScanCancelledException {
        List<GitRef> refs = repository.refs();
        if (refs.isEmpty()) {
            return refs;
        }
        List<GitRef> resolved = new ArrayList<>();
        requireSuccess(commands.run(
                refs.stream().map(ref -> ref.commit() + "^{commit}").toList(),
                output -> {
                    for (GitRef ref : refs) {
                        String hash = readLine(output);
                        if (GitRepository.isHash(hash)) {
                            resolved.add(new GitRef(ref.name(), ref.kind(), hash));
                        } else {
                            gaps.merge(HistoryGap.MISSING_COMMIT, 1, Integer::sum);
                        }
                    }
                }, "cat-file", "--batch-check=%(objectname)"));
        return resolved;
    }

    private List<GitCommit> listCommits(List<GitRef> refs)
            throws IOException, GitHistoryException, ScanCancelledException {
        List<GitCommit> commits = new ArrayList<>();
        if (refs.isEmpty()) {
            return commits;
        }
        requireSuccess(commands.run(refs.stream().map(GitRef::commit).distinct().toList(),
                output -> {
                    String line;
                    while ((line = GitCommands.readUntil(output, '\n', MAXIMUM_LINE)) != null) {
                        commits.add(toCommit(line.split("\0", -1)));
                    }
                }, "rev-list", "--topo-order", "--no-commit-header", "--format=" + FIELDS,
                "--max-count=" + limits.commits(), "--stdin"));
        // Git starts with the newest commit.
        return commits.reversed();
    }

    private static GitCommit toCommit(String[] fields) throws GitHistoryException {
        if (fields.length != FIELD_COUNT || !GitRepository.isHash(fields[0])) {
            throw GitRepository.damaged(null);
        }
        List<String> parents = fields[1].isEmpty() ? List.of() : List.of(fields[1].split(" "));
        return new GitCommit(fields[0], parents, toName(fields[2]), toName(fields[3]),
                toTime(fields[4]), toTime(fields[5]));
    }

    private static String toName(String bytes) {
        String name = GitText.decode(bytes).strip();
        return name.length() > MAXIMUM_NAME ? name.substring(0, MAXIMUM_NAME) : name;
    }

    private static Optional<Instant> toTime(String text) {
        try {
            long seconds = Long.parseLong(text);
            // Git reports 0 when a commit has no readable time.
            return seconds > 0 && seconds <= LATEST_SECOND
                    ? Optional.of(Instant.ofEpochSecond(seconds)) : Optional.empty();
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }

    /** Finds the commits whose parents are not available, and tells Git to start there. */
    private Set<String> findBoundaries(List<GitCommit> commits, Map<HistoryGap, Integer> gaps)
            throws IOException {
        Set<String> known = new HashSet<>();
        commits.forEach(commit -> known.add(commit.hash()));
        Set<String> boundaries = new HashSet<>();
        for (GitCommit commit : commits) {
            if (repository.shallow().contains(commit.hash())) {
                boundaries.add(commit.hash());
                gaps.merge(HistoryGap.SHALLOW, 1, Integer::sum);
            } else if (!known.containsAll(commit.parents())) {
                boundaries.add(commit.hash());
                gaps.merge(HistoryGap.TOO_MANY_COMMITS, 1, Integer::sum);
            }
        }
        commands.startHistoryAt(boundaries);
        return boundaries;
    }

    /** Compares every commit with its first parent, which is the line it was added to. */
    private Map<String, List<FileChange>> listChanges(List<GitCommit> commits,
            Set<String> boundaries, Predicate<String> relevant)
            throws IOException, GitHistoryException, ScanCancelledException {
        Map<String, List<FileChange>> changes = new HashMap<>();
        if (commits.isEmpty()) {
            return changes;
        }
        List<String> pairs = commits.stream().map(commit ->
                commit.parents().isEmpty() || boundaries.contains(commit.hash())
                        ? commit.hash() : commit.hash() + " " + commit.parents().getFirst()).toList();
        requireSuccess(commands.run(pairs,
                output -> readChanges(output, relevant, changes),
                "diff-tree", "--stdin", "-r", "--root", "--raw", "--no-abbrev", "--no-renames", "-z"));
        return changes;
    }

    private void readChanges(InputStream output, Predicate<String> relevant,
            Map<String, List<FileChange>> changes) throws IOException, GitHistoryException {
        List<FileChange> current = null;
        int total = 0;
        String text;
        while ((text = GitCommands.readUntil(output, 0, MAXIMUM_LINE)) != null) {
            if (!text.startsWith(":")) {
                if (!GitRepository.isHash(text)) {
                    throw GitRepository.damaged(null);
                }
                current = changes.computeIfAbsent(text, hash -> new ArrayList<>());
                continue;
            }
            // For example ":100644 100755 <old hash> <new hash> M", and then the path.
            String[] fields = text.split(" ");
            String path = GitCommands.readUntil(output, 0, MAXIMUM_LINE);
            if (current == null || fields.length != 5 || path == null) {
                throw GitRepository.damaged(null);
            }
            if (relevant.test(GitText.decode(path))) {
                if (++total > limits.changes()) {
                    throw new GitHistoryException("This history has more file changes than "
                            + "LEAKLENS can examine.", "Exclude folders or file types in the "
                            + "settings, or use a smaller clone.");
                }
                // Links and submodules also have a mode and hash, but no contents of their own.
                boolean file = fields[1].startsWith("100");
                current.add(new FileChange(path, file ? fields[3] : ""));
            }
        }
    }

    /**
     * Reads file versions, each of them once.
     *
     * @param blobs        hashes of the versions
     * @param maximumBytes largest version to read
     */
    public void readFiles(Collection<String> blobs, long maximumBytes, FileVersions versions)
            throws IOException, GitHistoryException, ScanCancelledException {
        List<String> waiting = new ArrayList<>(
                findSizes(blobs, maximumBytes, versions).keySet());
        for (int attempt = 0; !waiting.isEmpty(); attempt++) {
            int[] done = {0};
            List<String> batch = waiting;
            GitCommands.Result result = commands.run(batch, output -> {
                for (String blob : batch) {
                    byte[] content = readFile(output, blob, maximumBytes);
                    if (content == null) {
                        return;
                    }
                    if (matches(blob, content)) {
                        versions.onFile(blob, content);
                    } else {
                        versions.onUnread(blob, HistoryGap.MISSING_FILE);
                    }
                    done[0]++;
                }
            }, "cat-file", "--batch");
            if (done[0] == batch.size()) {
                return;
            }
            waiting = batch.subList(done[0], batch.size());
            if (result == GitCommands.Result.OUT_OF_TIME || attempt == MAXIMUM_RESTARTS) {
                HistoryGap reason = result == GitCommands.Result.OUT_OF_TIME
                        ? HistoryGap.OUT_OF_TIME : HistoryGap.MISSING_FILE;
                waiting.forEach(blob -> versions.onUnread(blob, reason));
                return;
            }
            // Git stops at a damaged object. The rest may be fine.
            versions.onUnread(waiting.getFirst(), HistoryGap.MISSING_FILE);
            waiting = waiting.subList(1, waiting.size());
        }
    }

    /** Asks for the sizes first, so a huge file is never read. */
    private Map<String, Long> findSizes(Collection<String> blobs, long maximumBytes,
            FileVersions versions) throws IOException, GitHistoryException, ScanCancelledException {
        Map<String, Long> sizes = new LinkedHashMap<>();
        if (blobs.isEmpty()) {
            return sizes;
        }
        long[] total = {0};
        int[] answers = {0};
        GitCommands.Result result = commands.run(blobs, output -> {
            for (String blob : blobs) {
                String line = GitCommands.readUntil(output, '\n', MAXIMUM_LINE);
                if (line == null) {
                    return;
                }
                answers[0]++;
                String[] fields = line.split(" ");
                if (fields.length != 3 || !fields[1].equals("blob")) {
                    versions.onUnread(blob, HistoryGap.MISSING_FILE);
                    continue;
                }
                long size = Long.parseLong(fields[2]);
                if (size > maximumBytes) {
                    versions.onUnread(blob, HistoryGap.FILE_TOO_LARGE);
                } else if (total[0] + size > limits.totalBytes()) {
                    versions.onUnread(blob, HistoryGap.TOO_MUCH_DATA);
                } else {
                    total[0] += size;
                    sizes.put(blob, size);
                }
            }
        }, "cat-file", "--batch-check=%(objectname) %(objecttype) %(objectsize)");
        if (answers[0] < blobs.size()) {
            HistoryGap reason = result == GitCommands.Result.OUT_OF_TIME
                    ? HistoryGap.OUT_OF_TIME : HistoryGap.MISSING_FILE;
            Iterator<String> rest = blobs.stream().skip(answers[0]).iterator();
            rest.forEachRemaining(blob -> versions.onUnread(blob, reason));
        }
        return sizes;
    }

    /** Returns null if Git stopped before the file was complete. */
    private static byte[] readFile(InputStream output, String blob, long maximumBytes)
            throws IOException, GitHistoryException {
        String header = GitCommands.readUntil(output, '\n', MAXIMUM_LINE);
        if (header == null) {
            return null;
        }
        String[] fields = header.split(" ");
        if (fields.length != 3 || !fields[0].equals(blob) || Long.parseLong(fields[2]) > maximumBytes) {
            throw GitRepository.damaged(null);
        }
        int size = Integer.parseInt(fields[2]);
        byte[] content = output.readNBytes(size);
        return content.length == size && output.read() == '\n' ? content : null;
    }

    /**
     * Calculates the hash again. Git does not do that while reading, so contents that were
     * swapped afterwards would otherwise count as evidence.
     */
    private static boolean matches(String blob, byte[] content) {
        try {
            MessageDigest digest = MessageDigest.getInstance(blob.length() == 64 ? "SHA-256" : "SHA-1");
            digest.update(("blob " + content.length + "\0").getBytes(StandardCharsets.US_ASCII));
            return Arrays.equals(digest.digest(content), HexFormat.of().parseHex(blob));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e); // Every Java version has both.
        }
    }

    private static String readLine(InputStream output) throws IOException, GitHistoryException {
        String line = GitCommands.readUntil(output, '\n', MAXIMUM_LINE);
        if (line == null) {
            throw GitRepository.damaged(null);
        }
        return line;
    }

    private static void requireSuccess(GitCommands.Result result) throws GitHistoryException {
        if (result == GitCommands.Result.OUT_OF_TIME) {
            throw new GitHistoryException("Reading the Git history took too long.",
                    "Try again when the computer is less busy, or use a smaller clone.");
        }
        if (result == GitCommands.Result.FAILED) {
            throw GitRepository.damaged(null);
        }
    }

    @Override
    public void close() {
        commands.close();
    }
}
