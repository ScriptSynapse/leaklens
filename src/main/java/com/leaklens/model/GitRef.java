package com.leaklens.model;

/**
 * A name that points to a commit.
 *
 * @param name   name without its prefix, such as "main" or "v1.0"
 * @param kind   what kind of name it is
 * @param commit hash of the commit
 */
public record GitRef(String name, GitRefKind kind, String commit) {
}
