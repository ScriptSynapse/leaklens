package com.leaklens.model;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * Which rule reported a finding, and exactly where.
 *
 * <p>There is no end position, because it would reveal the length of the credential.
 *
 * @param ruleId rule that reported it, or empty if the finding comes from the scan history
 * @param column position in the line, starting at 1, or 0 if it is not known
 * @param id     name that stays the same on every computer, or empty if it is not known
 */
public record FindingPlace(String ruleId, int column, String id) {

    /** For findings from the scan history, which does not keep these details. */
    public static final FindingPlace UNKNOWN = new FindingPlace("", 0, "");

    private static final String ID_PREFIX = "LL-";
    private static final int ID_BYTES = 6;

    /**
     * Describes a place. The identifier is meant for files that everyone can read, so nothing in
     * it comes from the credential. It therefore also stays the same if the credential changes.
     *
     * @param name   name the credential is assigned to, or empty
     * @param number position among the findings of the file that are otherwise equal, from 1
     */
    public static FindingPlace of(String ruleId, String relativePath, String name, int number,
            int column) {
        String text = String.join("\n", ruleId, relativePath, name, String.valueOf(number));
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                    .digest(text.getBytes(StandardCharsets.UTF_8));
            return new FindingPlace(ruleId, column,
                    ID_PREFIX + HexFormat.of().withUpperCase().formatHex(hash, 0, ID_BYTES));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Every Java runtime has SHA-256", e);
        }
    }
}
