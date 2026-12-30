package com.leaklens.project;

import java.util.HashMap;
import java.util.Map;

/**
 * Files and folders, with a quick answer to the question whether a path is one of them or inside
 * one. The time only depends on the length of the path, which can come from a hostile project.
 */
final class PathSet {

    private final Map<String, PathSet> children = new HashMap<>();
    private boolean included;

    void add(String path) {
        PathSet current = this;
        for (String name : path.split("/")) {
            current = current.children.computeIfAbsent(name, ignored -> new PathSet());
        }
        current.included = true;
    }

    boolean covers(String path) {
        PathSet current = this;
        for (String name : path.split("/")) {
            current = current.children.get(name);
            if (current == null) {
                return false;
            }
            if (current.included) {
                return true;
            }
        }
        return false;
    }
}
