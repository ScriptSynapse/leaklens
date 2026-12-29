package com.leaklens.detection;

import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Measures how random text looks, using Shannon entropy.
 *
 * <p>Entropy is the average number of bits needed per character. "aaaa" scores 0, English words
 * usually score between 2 and 3.5, and long random keys score about 4 or more.
 */
public final class Entropy {

    private static final int MINIMUM_LENGTH = 20;
    private static final int MAXIMUM_LENGTH = 200;
    private static final int MINIMUM_HEX_LENGTH = 32;
    /** Hexadecimal has 16 symbols, so its entropy cannot exceed 4. */
    private static final double HEX_THRESHOLD = 3.0;
    private static final double MIXED_THRESHOLD = 3.8;
    private static final double MINIMUM_CHANGE_RATE = 0.46;

    private static final Pattern KEY_CHARACTERS = Pattern.compile("[A-Za-z0-9+/_=-]+");
    private static final Pattern HEX = Pattern.compile("[0-9a-f]+|[0-9A-F]+");
    private static final Pattern UUID =
            Pattern.compile("[0-9a-fA-F]{8}(?:-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}");

    private Entropy() {
    }

    public static double bitsPerCharacter(String text) {
        Map<Character, Integer> counts = new HashMap<>();
        for (char character : text.toCharArray()) {
            counts.merge(character, 1, Integer::sum);
        }
        double entropy = 0;
        for (int count : counts.values()) {
            double probability = (double) count / text.length();
            entropy -= probability * (Math.log(probability) / Math.log(2));
        }
        return entropy;
    }

    /** Whether the text has the length, characters and entropy of a generated key. */
    public static boolean looksRandom(String text) {
        if (text.length() < MINIMUM_LENGTH || text.length() > MAXIMUM_LENGTH
                || !KEY_CHARACTERS.matcher(text).matches()
                || UUID.matcher(text).matches()
                || isMostlySequential(text)
                || text.chars().noneMatch(Character::isDigit)
                || text.chars().noneMatch(Character::isLetter)) {
            return false;
        }
        if (isHex(text)) {
            return text.length() >= MINIMUM_HEX_LENGTH && bitsPerCharacter(text) >= HEX_THRESHOLD;
        }
        return text.chars().anyMatch(Character::isUpperCase)
                && text.chars().anyMatch(Character::isLowerCase)
                && bitsPerCharacter(text) >= MIXED_THRESHOLD
                && changeRate(text) >= MINIMUM_CHANGE_RATE;
    }

    /** Hexadecimal text is often a checksum or a mathematical constant, not a secret. */
    static boolean isHex(String text) {
        return HEX.matcher(text).matches();
    }

    /**
     * How often neighbouring characters switch between upper case, lower case, digits and
     * symbols. Random keys switch at about 60% of positions. Technical names made of words,
     * such as PBEWithHmacSHA256AndAES_256, have high entropy too but switch much less often.
     */
    private static double changeRate(String text) {
        int changes = 0;
        for (int i = 1; i < text.length(); i++) {
            if (kindOf(text.charAt(i)) != kindOf(text.charAt(i - 1))) {
                changes++;
            }
        }
        return (double) changes / (text.length() - 1);
    }

    private static int kindOf(char character) {
        if (Character.isUpperCase(character)) {
            return 0;
        }
        if (Character.isLowerCase(character)) {
            return 1;
        }
        return Character.isDigit(character) ? 2 : 3;
    }

    /** Alphabets such as "abc...xyz0123" have high entropy but are not random. */
    private static boolean isMostlySequential(String text) {
        int sequential = 0;
        for (int i = 1; i < text.length(); i++) {
            if (text.charAt(i) == text.charAt(i - 1) + 1) {
                sequential++;
            }
        }
        return sequential > text.length() / 2;
    }
}
