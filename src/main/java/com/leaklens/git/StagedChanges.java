package com.leaklens.git;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.leaklens.exception.GitHistoryException;
import com.leaklens.exception.ScanCancelledException;

/**
 * Reads what is staged for the next commit, and not the files as they are in the folder now.
 *
 * <p>Git calls its list of staged files the index. A copy of it is put into the empty repository
 * of {@link GitCommands}, so the original is never locked, refreshed or changed.
 */
public final class StagedChanges implements AutoCloseable {

    private static final String INDEX = "index";
    /** Git tells its hooks here which index a commit uses. It is not always the usual one. */
    private static final String INDEX_VARIABLE = "GIT_INDEX_FILE";
    private static final String LINK_PREFIX = "gitdir: ";
    /** Enough for several million files. */
    private static final long MAXIMUM_INDEX_BYTES = 1024L * 1024 * 1024;
    private static final int MAXIMUM_PARENTS = 100;

    private final GitCommands commands;
    private final GitHistoryReader reader;
    private final HistoryLimits limits;
    private final String head;
    private final List<String> mergedCommits;

    private StagedChanges(GitCommands commands, GitRepository repository, HistoryLimits limits,
            List<String> mergedCommits) {
        this.commands = commands;
        this.reader = new GitHistoryReader(commands, repository, limits);
        this.limits = limits;
        this.head = repository.headCommit().isEmpty()
                ? ChangeReader.emptyFolder(repository.usesSha256()) : repository.headCommit();
        this.mergedCommits = mergedCommits;
    }

    /**
     * @param program     the installed Git program
     * @param project     real path of the repository's top folder
     * @param environment variables of this program, of which only one is used
     */
    public static StagedChanges open(Path program, Path project, Map<String, String> environment,
            HistoryLimits limits) throws IOException, GitHistoryException, ScanCancelledException {
        Path own = findGitFolder(project);
        // A linked worktree only has a small folder of its own, inside the one they all share.
        Path common = isLinked(project) ? own.getParent().getParent() : own;
        GitRepository repository = GitRepository.open(own, common);
        Path index = findIndex(project, own, environment);
        List<String> merged = readMergedCommits(own.resolve("MERGE_HEAD"));
        GitCommands commands = GitCommands.open(program, repository, limits.time());
        try {
            copyIndex(index, own, commands.folder());
            return new StagedChanges(commands, repository, limits, merged);
        } catch (IOException | GitHistoryException e) {
            commands.close();
            throw e;
        }
    }

    private static boolean isLinked(Path project) {
        return Files.isRegularFile(project.resolve(".git"), LinkOption.NOFOLLOW_LINKS);
    }

    private static Path findGitFolder(Path project) throws IOException, GitHistoryException {
        if (!GitRepository.isPresent(project)) {
            throw new GitHistoryException("This folder is not the top folder of a Git repository.",
                    "Choose the folder that contains .git.");
        }
        return isLinked(project) ? followLink(project) : project.resolve(".git");
    }

    /**
     * Finds the folder of a linked worktree. The file in the project could name any place, so
     * that place has to name this project too. Only Git writes that, and not a download.
     */
    private static Path followLink(Path project) throws IOException, GitHistoryException {
        String link = GitRepository.readSmall(project.resolve(".git"));
        try {
            if (link.startsWith(LINK_PREFIX)) {
                Path target = project.resolve(link.substring(LINK_PREFIX.length())).normalize();
                // Checked first, because only looking at another computer already contacts it.
                if (!isOnAnotherComputer(target, project) && Files.isDirectory(target)) {
                    Path own = target.toRealPath();
                    Path worktrees = own.getParent();
                    if (worktrees != null && worktrees.endsWith("worktrees")
                            && worktrees.getParent() != null
                            && pointsBack(own, project.resolve(".git"))) {
                        return own;
                    }
                }
            }
        } catch (InvalidPathException e) {
            // Treated like any other link that leads nowhere.
        }
        throw new GitHistoryException("The Git folder of this project is stored elsewhere.",
                "Submodules and separate Git folders are not supported. For a linked worktree, "
                        + "run \"git worktree repair\".");
    }

    private static boolean pointsBack(Path own, Path file) throws IOException {
        Path back = own.resolve("gitdir");
        if (!Files.isRegularFile(back, LinkOption.NOFOLLOW_LINKS)) {
            return false;
        }
        Path target = own.resolve(GitRepository.readSmall(back)).normalize();
        return !isOnAnotherComputer(target, file) && Files.exists(target)
                && Files.isSameFile(target, file);
    }

    /** Whether a path is a network share, unless the project is on the same one. */
    private static boolean isOnAnotherComputer(Path target, Path project) {
        return target.getRoot() == null || target.getRoot().toString().startsWith("\\\\")
                && !target.getRoot().equals(project.getRoot());
    }

    private static Path findIndex(Path project, Path own, Map<String, String> environment)
            throws IOException, GitHistoryException {
        String name = environment.get(INDEX_VARIABLE);
        if (name == null || name.isEmpty()) {
            return own.resolve(INDEX);
        }
        try {
            Path index = project.resolve(name).normalize();
            if (!isOnAnotherComputer(index, project) && Files.isDirectory(index.getParent())
                    && Files.isSameFile(index.getParent(), own)) {
                return own.resolve(index.getFileName());
            }
        } catch (InvalidPathException e) {
            // Refused below. The usual index could have different contents.
        }
        throw new GitHistoryException("The variable GIT_INDEX_FILE names a file outside the Git "
                + "folder of this project.", "Only the list of staged files that belongs to the "
                + "project can be checked.");
    }

    private static List<String> readMergedCommits(Path file)
            throws IOException, GitHistoryException {
        if (!Files.exists(file, LinkOption.NOFOLLOW_LINKS)) {
            return List.of();
        }
        List<String> commits = GitRepository.readList(file);
        if (commits.size() > MAXIMUM_PARENTS || !commits.stream().allMatch(GitRepository::isHash)) {
            throw GitRepository.damaged(null);
        }
        return commits;
    }

    /** Also copies the parts that Git splits off a very large index if it is told to. */
    private static void copyIndex(Path index, Path own, Path folder)
            throws IOException, GitHistoryException {
        if (!Files.exists(index, LinkOption.NOFOLLOW_LINKS)) {
            return; // Nothing was ever staged. Git sees it the same way.
        }
        long total = copy(index, folder.resolve(INDEX), MAXIMUM_INDEX_BYTES);
        try (DirectoryStream<Path> parts = Files.newDirectoryStream(own, "sharedindex.*")) {
            for (Path part : parts) {
                total += copy(part, folder.resolve(part.getFileName()),
                        MAXIMUM_INDEX_BYTES - total);
            }
        }
    }

    private static long copy(Path source, Path target, long limit)
            throws IOException, GitHistoryException {
        if (!Files.isRegularFile(source, LinkOption.NOFOLLOW_LINKS)) {
            throw GitRepository.damaged(null);
        }
        long size = Files.size(source);
        if (size > limit) {
            throw new GitHistoryException("The list of staged files is too large to read safely.",
                    "LEAKLENS does not read such a repository, as it could be a trap.");
        }
        try (InputStream input = Files.newInputStream(source, LinkOption.NOFOLLOW_LINKS);
                OutputStream output = Files.newOutputStream(target)) {
            input.transferTo(output);
        }
        return size;
    }

    /**
     * Lists what the next commit would add or change. Files that it only deletes are left out,
     * and so are files that a merge takes over unchanged from one of its sides.
     */
    public List<StagedFile> files()
            throws IOException, GitHistoryException, ScanCancelledException {
        Map<String, StagedFile> files = compareWith(head);
        for (String commit : mergedCommits) {
            Map<String, StagedFile> other = compareWith(commit);
            files.values().removeIf(file -> !other.containsKey(file.path()));
            files.replaceAll((path, file) -> {
                List<StagedFile.Version> previous = new ArrayList<>(file.previous());
                previous.addAll(other.get(path).previous());
                return new StagedFile(path, file.kind(), file.blob(), previous);
            });
        }
        return List.copyOf(files.values());
    }

    private Map<String, StagedFile> compareWith(String commit)
            throws IOException, GitHistoryException, ScanCancelledException {
        Map<String, StagedFile> files = new LinkedHashMap<>();
        GitHistoryReader.requireSuccess(commands.run(List.of(), output -> {
            String fields;
            while ((fields = GitCommands.readUntil(output, 0, GitHistoryReader.MAXIMUM_LINE))
                    != null) {
                add(fields.split(" "), output, files);
                if (files.size() > limits.changes()) {
                    throw new GitHistoryException("There are more staged files than LEAKLENS can "
                            + "examine.", "Commit them in smaller parts.");
                }
            }
        }, "diff-index", "--cached", "--raw", "--no-abbrev", "--find-renames", "-z", commit));
        return files;
    }

    /** Reads one entry, such as ":100644 100644 {@code <old> <new>} M" and then the name. */
    private static void add(String[] fields, InputStream output, Map<String, StagedFile> files)
            throws IOException, GitHistoryException {
        String name = GitCommands.readUntil(output, 0, GitHistoryReader.MAXIMUM_LINE);
        if (fields.length != 5 || !GitRepository.isHash(fields[2])
                || !GitRepository.isHash(fields[3]) || fields[4].isEmpty() || name == null) {
            throw GitRepository.damaged(null);
        }
        char status = fields[4].charAt(0);
        String previousName = name;
        if (status == 'R' || status == 'C') { // The old name comes first.
            name = GitCommands.readUntil(output, 0, GitHistoryReader.MAXIMUM_LINE);
            if (name == null) {
                throw GitRepository.damaged(null);
            }
        }
        if (status == 'U') {
            files.put(name, new StagedFile(name, StagedFile.Kind.CONFLICT, "", List.of()));
        } else if (status != 'D') {
            StagedFile.Kind kind = switch (fields[1]) {
                case "120000" -> StagedFile.Kind.LINK;
                case "160000" -> StagedFile.Kind.SUBMODULE;
                default -> StagedFile.Kind.FILE;
            };
            files.putIfAbsent(name, new StagedFile(name, kind,
                    kind == StagedFile.Kind.FILE ? fields[3] : "",
                    fields[0].startsWith(":100")
                            ? List.of(new StagedFile.Version(previousName, fields[2])) : List.of()));
        }
    }

    /** Reads file versions, each of them once. */
    public void readFiles(Collection<String> blobs, long maximumBytes,
            GitHistoryReader.FileVersions versions)
            throws IOException, GitHistoryException, ScanCancelledException {
        reader.readFiles(blobs, maximumBytes, versions);
    }

    @Override
    public void close() {
        commands.close();
    }
}
