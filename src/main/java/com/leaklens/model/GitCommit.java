package com.leaklens.model;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * A commit, as it describes itself. Whoever creates a commit chooses its names and times, so
 * they are claims and not proof. The commit message is never read, as it could hold a secret.
 *
 * @param hash        identifies the commit and everything it contains
 * @param parents     hashes of the commits it follows, the main line first
 * @param authorName  who wrote the change, or empty
 * @param authorEmail address of the author, or empty
 * @param authoredAt  when the change was written, if the commit says so
 * @param committedAt when the commit was created, if the commit says so
 */
public record GitCommit(String hash, List<String> parents, String authorName, String authorEmail,
        Optional<Instant> authoredAt, Optional<Instant> committedAt) {

    public GitCommit {
        parents = List.copyOf(parents);
    }

    /** The first characters are enough to recognise a commit. */
    public String shortHash() {
        return hash.substring(0, Math.min(10, hash.length()));
    }
}
