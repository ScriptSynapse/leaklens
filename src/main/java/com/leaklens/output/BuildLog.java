package com.leaklens.output;

import java.util.regex.Pattern;

/**
 * Makes text safe for the log of a build system. Some of them run commands that they find in it:
 * Azure DevOps after "##" anywhere in a line, and GitHub after "::" at the start of one. Whoever
 * adds a file to a project can choose its name, so names must not contain such a command.
 */
public final class BuildLog {

    private static final Pattern HASHES = Pattern.compile("#(?=#)");
    private static final Pattern COLONS = Pattern.compile("^(\\s*):(?=:)", Pattern.MULTILINE);

    private BuildLog() {
    }

    /** Separates the characters with a space, so that a person still recognises the name. */
    public static String disarm(String text) {
        return COLONS.matcher(HASHES.matcher(text).replaceAll("# ")).replaceAll("$1: ");
    }
}
