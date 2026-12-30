package com.leaklens.project;

import java.time.LocalDate;
import java.util.Optional;

/**
 * A finding that the developers of a project have accepted. The reason has to be in the
 * configuration, but is not kept, because reports should not repeat free text from there.
 *
 * @param findingId identifier of the finding, which says nothing about the credential
 * @param expires   last day on which it is accepted, or empty for no end
 * @param line      line in the configuration
 */
public record Suppression(String findingId, Optional<LocalDate> expires, int line) {

    boolean isExpired(LocalDate today) {
        return expires.isPresent() && today.isAfter(expires.get());
    }
}
