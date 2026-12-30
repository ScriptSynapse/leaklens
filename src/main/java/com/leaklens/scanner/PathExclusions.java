package com.leaklens.scanner;

import java.util.ArrayList;
import java.util.List;

/**
 * Files and folders that the user leaves out of a scan, such as {@code docs/*.json}.
 *
 * <ul>
 *   <li>{@code *} stands for any text within one name, and {@code ?} for one character.
 *   <li>{@code **} stands for any number of folders.
 *   <li>A pattern without a slash matches that name in every folder.
 * </ul>
 *
 * <p>Upper and lower case are different on every system. A pattern with a wrong letter then
 * excludes nothing, instead of more than intended.
 */
public final class PathExclusions {

    public static final PathExclusions NONE = new PathExclusions(List.of());

    private static final String ANY_FOLDERS = "**";
    private static final int MAXIMUM_LENGTH = 500;

    /** The names in a pattern, and whether it is meant for files, folders or both. */
    private record PathPattern(String[] names, boolean files, boolean folders) {
    }

    private final List<PathPattern> patterns;

    private PathExclusions(List<PathPattern> patterns) {
        this.patterns = List.copyOf(patterns);
    }

    /** @throws IllegalArgumentException if a pattern is not valid. The message explains why */
    public static PathExclusions of(List<String> patterns) {
        return of(patterns, true, true);
    }

    /** Does the same, but a folder with a matching name is still searched. */
    public static PathExclusions ofFiles(List<String> patterns) {
        return of(patterns, true, false);
    }

    /** Does the same, but a file with a matching name is still searched. */
    public static PathExclusions ofFolders(List<String> patterns) {
        return of(patterns, false, true);
    }

    private static PathExclusions of(List<String> patterns, boolean files, boolean folders) {
        return new PathExclusions(patterns.stream()
                .map(pattern -> new PathPattern(parse(pattern), files, folders)).toList());
    }

    /** Leaves out what either of the two leaves out. */
    public PathExclusions and(PathExclusions other) {
        List<PathPattern> all = new ArrayList<>(patterns);
        all.addAll(other.patterns);
        return new PathExclusions(all);
    }

    /** @param relativePath location inside the project with "/" separators */
    public boolean matchesFile(String relativePath) {
        String[] names = relativePath.split("/");
        return patterns.stream().anyMatch(
                pattern -> pattern.files() && matches(pattern.names(), names));
    }

    /** @param relativePath location inside the project with "/" separators */
    public boolean matchesFolder(String relativePath) {
        String[] names = relativePath.split("/");
        return patterns.stream().anyMatch(
                pattern -> pattern.folders() && matches(pattern.names(), names));
    }

    private static String[] parse(String pattern) {
        String text = pattern.strip().replace('\\', '/');
        if (text.length() > MAXIMUM_LENGTH) {
            throw new IllegalArgumentException("it is too long");
        }
        if (text.startsWith("/") || text.matches("[A-Za-z]:.*")) {
            throw new IllegalArgumentException("it must be relative to the scanned folder");
        }
        List<String> names = new ArrayList<>();
        for (String name : text.split("/")) {
            if (name.equals("..")) {
                throw new IllegalArgumentException("it must not leave the scanned folder");
            }
            boolean repeated = name.equals(ANY_FOLDERS) && !names.isEmpty()
                    && names.getLast().equals(ANY_FOLDERS);
            if (!name.isEmpty() && !name.equals(".") && !repeated) {
                names.add(name);
            }
        }
        if (names.stream().allMatch(name -> name.chars().allMatch(c -> c == '*' || c == '?'))) {
            throw new IllegalArgumentException("it would exclude everything");
        }
        if (names.size() == 1) {
            names.addFirst(ANY_FOLDERS);
        }
        return names.toArray(String[]::new);
    }

    /**
     * Remembers for each start of the pattern whether it matches the names so far. The work is
     * limited by the two lengths, however many stars there are.
     */
    private static boolean matches(String[] pattern, String[] names) {
        boolean[] reached = new boolean[pattern.length + 1];
        reached[0] = true;
        skipAnyFolders(pattern, reached);
        for (String name : names) {
            boolean[] next = new boolean[pattern.length + 1];
            for (int i = 0; i < pattern.length; i++) {
                if (reached[i]) {
                    if (pattern[i].equals(ANY_FOLDERS)) {
                        next[i] = true;
                    } else if (matchesName(pattern[i], name)) {
                        next[i + 1] = true;
                    }
                }
            }
            reached = next;
            skipAnyFolders(pattern, reached);
        }
        return reached[pattern.length];
    }

    /** "**" also stands for no folder at all. */
    private static void skipAnyFolders(String[] pattern, boolean[] reached) {
        for (int i = 0; i < pattern.length; i++) {
            if (reached[i] && pattern[i].equals(ANY_FOLDERS)) {
                reached[i + 1] = true;
            }
        }
    }

    /** Only the last star ever has to be tried again, so this cannot take very long either. */
    private static boolean matchesName(String pattern, String name) {
        int p = 0;
        int n = 0;
        int star = -1;
        int resume = 0;
        while (n < name.length()) {
            if (p < pattern.length() && pattern.charAt(p) == '*') {
                star = p++;
                resume = n;
            } else if (p < pattern.length()
                    && (pattern.charAt(p) == '?' || pattern.charAt(p) == name.charAt(n))) {
                p++;
                n++;
            } else if (star >= 0) {
                p = star + 1;
                n = ++resume;
            } else {
                return false;
            }
        }
        while (p < pattern.length() && pattern.charAt(p) == '*') {
            p++;
        }
        return p == pattern.length();
    }
}
