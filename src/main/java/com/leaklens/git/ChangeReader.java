package com.leaklens.git;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.leaklens.exception.GitHistoryException;
import com.leaklens.exception.ScanCancelledException;

/**
 * Finds the files that differ between two versions of a project.
 *
 * <p>Git could compare all folders inside each other at once, but it then collects the whole list
 * before it prints anything. A repository of a few kilobytes, whose folders contain the same
 * folder again and again, makes that list so long that the computer runs out of memory. So Git
 * only compares single folders here, each pair once, and LEAKLENS joins the results. That way its
 * limits apply before the memory is used.
 */
final class ChangeReader {

    /** What Git calls a folder without files. It knows this one even if it is not stored. */
    private static final String EMPTY_FOLDER = "4b825dc642cb6eb9a060e54bf8d69288fbee4904";
    private static final String EMPTY_FOLDER_SHA256 =
            "6ef19b41225c5369f1c104d45d8d85efa9b057b53b14b4b9b939dd74decc5321";
    private static final String FOLDER_MODE = "040000";
    private static final String NOTHING_MODE = "000000";
    /** Folders inside each other. Real projects have a few dozen at most. */
    private static final int MAXIMUM_DEPTH = 100;
    /** Changed folders for each file change that is allowed. */
    private static final int FOLDERS_FOR_EACH_CHANGE = 4;
    /** Characters in all different paths together. */
    private static final long MAXIMUM_PATH_CHARACTERS = 200_000_000;

    /** Two versions of a folder, as the hashes of their contents. */
    record Folders(String before, String after) {
    }

    /** A difference directly in a folder: a file if there are no folders, or a folder. */
    private record Entry(String name, String blob, Folders folders) {
    }

    private final GitCommands commands;
    private final FileChoice choice;
    private final int maximumChanges;
    private final Map<Folders, List<Entry>> known = new HashMap<>();
    /** The same names, paths and hashes appear in many commits, but are only stored once. */
    private final Map<String, String> texts = new HashMap<>();
    private long entries;
    private long folders;
    private long changes;
    private long pathCharacters;

    ChangeReader(GitCommands commands, FileChoice choice, int maximumChanges) {
        this.commands = commands;
        this.choice = choice;
        this.maximumChanges = maximumChanges;
    }

    /** Returns the contents of a folder that does not exist, for hashes of the same length. */
    static String emptyFolder(String hash) {
        return emptyFolder(hash.length() != EMPTY_FOLDER.length());
    }

    static String emptyFolder(boolean sha256) {
        return sha256 ? EMPTY_FOLDER_SHA256 : EMPTY_FOLDER;
    }

    /** Compares all pairs of folders, and the folders inside them, one level after another. */
    void compare(Iterable<Folders> pairs)
            throws IOException, GitHistoryException, ScanCancelledException {
        Set<Folders> waiting = new LinkedHashSet<>();
        pairs.forEach(pair -> addIfNew(waiting, pair));
        for (int depth = 1; !waiting.isEmpty(); depth++) {
            if (depth > MAXIMUM_DEPTH) {
                throw new GitHistoryException("This repository has more than " + MAXIMUM_DEPTH
                        + " folders inside each other.",
                        "LEAKLENS does not read such a repository, as it could be a trap.");
            }
            List<Folders> level = List.copyOf(waiting);
            waiting.clear();
            GitHistoryReader.requireSuccess(commands.run(
                    level.stream().map(pair -> pair.before() + " " + pair.after()).toList(),
                    output -> read(output, waiting),
                    "diff-tree", "--stdin", "--raw", "--no-abbrev", "--no-renames", "-z"));
            if (!known.keySet().containsAll(level)) {
                throw GitRepository.damaged(null);
            }
            waiting.removeAll(known.keySet());
        }
    }

    private void addIfNew(Set<Folders> waiting, Folders pair) {
        if (!pair.before().equals(pair.after()) && !known.containsKey(pair)) {
            waiting.add(pair);
        }
    }

    /** Reads one entry after another. The first character shows what follows. */
    private void read(InputStream output, Set<Folders> waiting)
            throws IOException, GitHistoryException {
        List<Entry> current = null;
        while (true) {
            output.mark(1);
            int first = output.read();
            if (first < 0) {
                return;
            }
            output.reset();
            if (first != ':') {
                // The two folders on a line of their own, and then their differences.
                String[] pair = GitCommands.readUntil(output, '\n', GitHistoryReader.MAXIMUM_LINE)
                        .split(" ");
                if (pair.length != 2 || !GitRepository.isHash(pair[0])
                        || !GitRepository.isHash(pair[1])) {
                    throw GitRepository.damaged(null);
                }
                current = new ArrayList<>();
                known.put(new Folders(share(pair[0]), share(pair[1])), current);
                continue;
            }
            String[] fields = GitCommands.readUntil(output, 0, GitHistoryReader.MAXIMUM_LINE)
                    .split(" ");
            // For example ":100644 040000 <old hash> <new hash> M", and then the name.
            String name = GitCommands.readUntil(output, 0, GitHistoryReader.MAXIMUM_LINE);
            if (current == null || fields.length != 5 || name == null) {
                throw GitRepository.damaged(null);
            }
            add(fields, name, current, waiting);
        }
    }

    private void add(String[] fields, String name, List<Entry> current, Set<Folders> waiting)
            throws GitHistoryException {
        String modeBefore = fields[0].substring(1);
        String modeAfter = fields[1];
        boolean folderBefore = modeBefore.equals(FOLDER_MODE);
        boolean folderAfter = modeAfter.equals(FOLDER_MODE);
        String readable = GitText.decodeFully(name);
        if ((folderBefore || folderAfter) && choice.includesFolder(readable)) {
            String empty = emptyFolder(fields[2]);
            Folders pair = new Folders(share(folderBefore ? fields[2] : empty),
                    share(folderAfter ? fields[3] : empty));
            addIfNew(waiting, pair);
            keep(current, new Entry(share(name), "", pair));
        }
        boolean fileBefore = !folderBefore && !modeBefore.equals(NOTHING_MODE);
        boolean fileAfter = !folderAfter && !modeAfter.equals(NOTHING_MODE);
        if ((fileBefore || fileAfter) && choice.includesFile(readable)) {
            // Links and submodules also have a mode and hash, but no contents of their own.
            boolean contents = modeAfter.startsWith("100");
            keep(current, new Entry(share(name), contents ? share(fields[3]) : "", null));
        }
    }

    private void keep(List<Entry> current, Entry entry) throws GitHistoryException {
        if (++entries > (long) maximumChanges * (1 + FOLDERS_FOR_EACH_CHANGE)) {
            throw tooManyChanges();
        }
        current.add(entry);
    }

    /** Lists the changed files in a pair of folders that was compared before. */
    List<FileChange> changes(Folders pair) throws GitHistoryException, ScanCancelledException {
        List<FileChange> found = new ArrayList<>();
        collect(pair, "", found);
        return found;
    }

    private void collect(Folders pair, String parent, List<FileChange> found)
            throws GitHistoryException, ScanCancelledException {
        if (++folders > (long) maximumChanges * FOLDERS_FOR_EACH_CHANGE) {
            throw tooManyChanges();
        }
        if (Thread.currentThread().isInterrupted()) {
            throw new ScanCancelledException();
        }
        for (Entry entry : known.getOrDefault(pair, List.of())) {
            String path = parent + entry.name();
            if (entry.folders() != null) {
                collect(entry.folders(), path + "/", found);
                continue;
            }
            if (++changes > maximumChanges) {
                throw tooManyChanges();
            }
            String shared = share(path);
            if (shared == path) { // The first time this path appears.
                pathCharacters += path.length();
                if (pathCharacters > MAXIMUM_PATH_CHARACTERS) {
                    throw tooManyChanges();
                }
            }
            found.add(new FileChange(shared, entry.blob()));
        }
    }

    private String share(String text) {
        String existing = texts.putIfAbsent(text, text);
        return existing == null ? text : existing;
    }

    private static GitHistoryException tooManyChanges() {
        return new GitHistoryException("This history has more file changes than LEAKLENS can "
                + "examine.", "Exclude folders or file types in the settings, or use a smaller "
                + "clone.");
    }
}
