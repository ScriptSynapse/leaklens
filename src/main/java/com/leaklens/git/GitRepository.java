package com.leaklens.git;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;

import com.leaklens.exception.GitHistoryException;
import com.leaklens.exception.ScanCancelledException;
import com.leaklens.model.GitRef;
import com.leaklens.model.GitRefKind;

/**
 * The parts of a repository that LEAKLENS reads itself: where the objects are, and which names
 * point to them.
 *
 * <p>The repository's own configuration is never used, because it can name programs to run and
 * other files to open, even on another computer. For the same reason, a repository that refers to
 * anything outside the selected folder is refused.
 *
 * @param objects    folder with the commits and files
 * @param refs       every branch, tag and other name. Tags may still point to a tag object
 * @param headBranch the branch that is checked out, or empty
 * @param shallow    commits whose parents were left out when the repository was downloaded
 * @param usesSha256 whether hashes have 64 characters instead of 40, which Git has to be told
 */
public record GitRepository(Path objects, List<GitRef> refs, String headBranch,
        Set<String> shallow, boolean usesSha256) {

    private static final Pattern HASH = Pattern.compile("[0-9a-f]{40}|[0-9a-f]{64}");
    private static final Pattern SHA256_SETTING = Pattern.compile(
            "(?i)\\s*objectformat\\s*=\\s*\"?sha256\"?\\s*");
    private static final String SYMBOLIC = "ref: ";
    private static final String REFS = "refs/";

    /** Far more than real projects need, so only a hostile or broken repository reaches them. */
    private static final int MAXIMUM_REFS = 10_000;
    private static final int MAXIMUM_ENTRIES = 1_000_000;
    private static final long MAXIMUM_LIST_BYTES = 20L * 1024 * 1024;
    private static final long MAXIMUM_REF_BYTES = 4 * 1024;

    public GitRepository {
        refs = List.copyOf(refs);
        shallow = Set.copyOf(shallow);
    }

    /** Whether the folder looks like the top folder of a repository. */
    public static boolean isPresent(Path project) {
        return Files.exists(project.resolve(".git"), LinkOption.NOFOLLOW_LINKS);
    }

    /**
     * Opens the repository of a project.
     *
     * @param project real path of the project's top folder
     */
    public static GitRepository open(Path project)
            throws GitHistoryException, ScanCancelledException {
        Path git = project.resolve(".git");
        if (!isPresent(project)) {
            throw new GitHistoryException("This folder has no Git history.",
                    "Choose the top folder of a Git repository, which contains the folder .git.");
        }
        try {
            if (Files.isRegularFile(git, LinkOption.NOFOLLOW_LINKS)) {
                throw new GitHistoryException("The Git history of this folder is stored elsewhere.",
                        "This is a linked worktree or submodule. Choose the main folder of the "
                                + "repository instead.");
            }
            return open(git, git);
        } catch (IOException e) {
            throw damaged(e);
        }
    }

    /** Returns the commit that is checked out, or empty if the branch has no commit yet. */
    String headCommit() {
        return refs.stream().filter(ref -> ref.kind() == GitRefKind.DETACHED_HEAD
                || ref.kind() == GitRefKind.BRANCH && ref.name().equals(headBranch))
                .map(GitRef::commit).findFirst().orElse("");
    }

    static GitHistoryException damaged(Throwable cause) {
        return new GitHistoryException("The Git history is damaged or incomplete.",
                "Run \"git fsck\" in the repository to find the problem, or use a fresh clone.", cause);
    }

    static boolean isHash(String text) {
        return HASH.matcher(text).matches();
    }

    /**
     * Opens the Git folder of a repository, wherever its files are.
     *
     * @param own    folder with what only belongs to these files, such as HEAD
     * @param common folder with the commits and branches, which is often the same
     */
    static GitRepository open(Path own, Path common)
            throws IOException, GitHistoryException, ScanCancelledException {
        requireNoLinks(common, common.getParent());
        Path objects = common.resolve("objects");
        if (!Files.isDirectory(objects) || !Files.isRegularFile(own.resolve("HEAD"))) {
            throw damaged(null);
        }
        requireOwnObjects(objects);
        if (Files.exists(common.resolve("reftable"))) {
            throw new GitHistoryException("This repository stores its branches in the newer "
                    + "\"reftable\" format, which LEAKLENS cannot read.",
                    "Use a copy of the repository in the usual format.");
        }
        return read(own, common, objects);
    }

    private static GitRepository read(Path own, Path git, Path objects)
            throws IOException, GitHistoryException {
        // Sorted, so the same repository is always described in the same order.
        TreeMap<String, String> found = new TreeMap<>();
        readPackedRefs(git.resolve("packed-refs"), found);
        // A separate file is newer than the packed list, so it replaces that entry.
        readLooseRefs(git, found);
        List<GitRef> refs = new ArrayList<>();
        found.forEach((name, hash) -> refs.add(toRef(name, hash)));

        String head = readSmall(own.resolve("HEAD"));
        String branch = "";
        if (head.startsWith(SYMBOLIC)) {
            branch = shorten(head.substring(SYMBOLIC.length()).strip(), "refs/heads/");
        } else if (isHash(head)) {
            refs.add(new GitRef("HEAD", GitRefKind.DETACHED_HEAD, head));
        } else {
            throw damaged(null);
        }
        if (refs.stream().map(ref -> ref.commit().length()).distinct().count() > 1) {
            throw damaged(null);
        }
        return new GitRepository(objects, refs, branch, readShallow(git.resolve("shallow")),
                refs.isEmpty() ? hasSha256Setting(git.resolve("config"))
                        : refs.getFirst().commit().length() == 64);
    }

    /** Without any commit, only this one setting shows which kind of hash is used. */
    private static boolean hasSha256Setting(Path config) throws IOException {
        return Files.isRegularFile(config) && readList(config).stream()
                .anyMatch(line -> SHA256_SETTING.matcher(line).matches());
    }

    private static void readPackedRefs(Path file, TreeMap<String, String> found)
            throws IOException, GitHistoryException {
        if (!Files.exists(file)) {
            return;
        }
        for (String line : readList(file)) {
            // "#" starts a comment, and "^" the commit behind the tag above it.
            if (line.isBlank() || line.startsWith("#") || line.startsWith("^")) {
                continue;
            }
            int space = line.indexOf(' ');
            if (space < 0 || !isHash(line.substring(0, space))
                    || !line.startsWith(REFS, space + 1)) {
                throw damaged(null);
            }
            add(found, line.substring(space + 1), line.substring(0, space));
        }
    }

    private static void readLooseRefs(Path git, TreeMap<String, String> found)
            throws IOException, GitHistoryException {
        Path folder = git.resolve("refs");
        if (!Files.isDirectory(folder)) {
            return;
        }
        List<Path> files = new ArrayList<>();
        try (var paths = Files.walk(folder)) {
            paths.filter(Files::isRegularFile).limit(MAXIMUM_REFS + 1L).forEach(files::add);
        }
        for (Path file : files) {
            String hash = readSmall(file);
            // A name for another name, such as origin/HEAD, adds nothing.
            if (hash.startsWith(SYMBOLIC) || file.getFileName().toString().endsWith(".lock")) {
                continue;
            }
            if (!isHash(hash)) {
                throw damaged(null);
            }
            add(found, git.relativize(file).toString().replace('\\', '/'), hash);
        }
    }

    private static void add(TreeMap<String, String> found, String name, String hash)
            throws GitHistoryException {
        found.put(name, hash);
        if (found.size() > MAXIMUM_REFS) {
            throw new GitHistoryException("This repository has more than " + MAXIMUM_REFS
                    + " branches and tags.", "Use a clone with fewer branches.");
        }
    }

    private static Set<String> readShallow(Path file) throws IOException, GitHistoryException {
        Set<String> commits = new HashSet<>();
        if (Files.exists(file)) {
            for (String line : readList(file)) {
                if (!isHash(line)) {
                    throw damaged(null);
                }
                commits.add(line);
            }
        }
        return commits;
    }

    private static GitRef toRef(String name, String hash) {
        if (name.startsWith("refs/heads/")) {
            return new GitRef(shorten(name, "refs/heads/"), GitRefKind.BRANCH, hash);
        }
        if (name.startsWith("refs/remotes/")) {
            return new GitRef(shorten(name, "refs/remotes/"), GitRefKind.REMOTE_BRANCH, hash);
        }
        if (name.startsWith("refs/tags/")) {
            return new GitRef(shorten(name, "refs/tags/"), GitRefKind.TAG, hash);
        }
        return new GitRef(shorten(name, REFS), GitRefKind.OTHER, hash);
    }

    private static String shorten(String name, String prefix) {
        return name.startsWith(prefix) ? name.substring(prefix.length()) : name;
    }

    /** Git can borrow objects from any other folder or network share. LEAKLENS does not. */
    private static void requireOwnObjects(Path objects) throws GitHistoryException {
        if (Files.exists(objects.resolve("info/alternates"))
                || Files.exists(objects.resolve("info/http-alternates"))) {
            throw new GitHistoryException("This repository borrows its history from another folder.",
                    "Choose the repository it was copied from, or make a full clone.");
        }
    }

    /** Refuses links, because Git would follow them out of the selected folder. */
    private static void requireNoLinks(Path git, Path project)
            throws IOException, GitHistoryException, ScanCancelledException {
        LinkFinder finder = new LinkFinder(git.resolve("hooks"));
        Files.walkFileTree(git, finder);
        if (finder.cancelled) {
            throw new ScanCancelledException();
        }
        if (finder.found || !git.toRealPath().equals(project.resolve(git.getFileName()))) {
            throw new GitHistoryException("The Git folder contains links to other places.",
                    "Links are not followed. Make a full clone of the repository and choose that.");
        }
        if (finder.entries > MAXIMUM_ENTRIES) {
            throw new GitHistoryException("The Git folder has too many files to read safely.",
                    "Run \"git gc\" in the repository to pack them, then try again.");
        }
    }

    private static final class LinkFinder extends SimpleFileVisitor<Path> {

        /** Often a link to scripts in the project. LEAKLENS never uses it. */
        private final Path hooks;
        private int entries;
        private boolean found;
        private boolean cancelled;

        private LinkFinder(Path hooks) {
            this.hooks = hooks;
        }

        @Override
        public FileVisitResult preVisitDirectory(Path folder, BasicFileAttributes attributes)
                throws IOException {
            return folder.equals(hooks) ? FileVisitResult.SKIP_SUBTREE
                    : check(isLink(folder, attributes));
        }

        @Override
        public FileVisitResult visitFile(Path file, BasicFileAttributes attributes)
                throws IOException {
            return check(!file.equals(hooks) && isLink(file, attributes));
        }

        /**
         * Java calls a junction "other". Files kept in cloud storage can be "other" too, but
         * they really are where they seem to be.
         */
        private static boolean isLink(Path path, BasicFileAttributes attributes)
                throws IOException {
            return attributes.isSymbolicLink()
                    || attributes.isOther() && !path.toRealPath().equals(path);
        }

        private FileVisitResult check(boolean link) {
            entries++;
            found |= link;
            cancelled = Thread.currentThread().isInterrupted();
            return found || cancelled || entries > MAXIMUM_ENTRIES
                    ? FileVisitResult.TERMINATE : FileVisitResult.CONTINUE;
        }
    }

    static String readSmall(Path file) throws IOException {
        return read(file, MAXIMUM_REF_BYTES).strip();
    }

    static List<String> readList(Path file) throws IOException {
        return read(file, MAXIMUM_LIST_BYTES).lines().toList();
    }

    private static String read(Path file, long limit) throws IOException {
        if (Files.size(file) > limit) {
            throw new IOException("A Git file is larger than expected");
        }
        return new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
    }
}
