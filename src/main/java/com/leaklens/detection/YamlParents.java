package com.leaklens.detection;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.leaklens.scanner.SourceText;

/**
 * Knows which keys each line of a YAML file is nested under.
 *
 * <p>YAML shows nesting by indentation, so "password" below "datasource" means the same as
 * "datasource.password". Other file types have no parents here.
 */
final class YamlParents {

    private static final Set<String> YAML_TYPES = Set.of("yaml", "yml");
    private static final Pattern KEY_LINE =
            Pattern.compile("^( *+)([A-Za-z_][\\w.-]{0,79}+):", Pattern.MULTILINE);
    /** Deeper nesting is ignored, which limits the work a hostile file can cause. */
    private static final int MAXIMUM_DEPTH = 10;

    private final SourceText source;
    /** Parent path for each line, or an empty list if the file is not YAML. */
    private final List<String> paths;

    private YamlParents(SourceText source, List<String> paths) {
        this.source = source;
        this.paths = paths;
    }

    static YamlParents of(SourceText source) {
        List<String> paths = new ArrayList<>();
        if (YAML_TYPES.contains(source.file().extension())) {
            // A stack: the most recent key is on top, and is removed when its block ends.
            Deque<Key> open = new ArrayDeque<>();
            Matcher matcher = KEY_LINE.matcher(source.content());
            while (matcher.find()) {
                int indent = matcher.group(1).length();
                while (!open.isEmpty() && open.peek().indent() >= indent) {
                    open.pop();
                }
                int line = source.lineNumberAt(matcher.start());
                while (paths.size() < line - 1) {
                    paths.add("");
                }
                // Lines in the same block share one parent path instead of each building a copy.
                String parentPath = open.isEmpty() ? "" : open.peek().path();
                paths.add(parentPath);
                if (open.size() < MAXIMUM_DEPTH) {
                    open.push(new Key(indent, parentPath + matcher.group(2) + "."));
                }
            }
        }
        return new YamlParents(source, paths);
    }

    /** Returns text such as "spring.datasource.", or an empty string at the top level. */
    String pathAt(int position) {
        int index = source.lineNumberAt(position) - 1;
        return index < paths.size() ? paths.get(index) : "";
    }

    private record Key(int indent, String path) {
    }
}
