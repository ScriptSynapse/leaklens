package com.leaklens;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * Invented credentials for tests. None of them has ever worked anywhere.
 *
 * <p>Each one is joined from parts so that the complete text never appears in this repository.
 * Otherwise other secret scanners, including GitHub's, could report it.
 */
public final class SyntheticSecrets {

    public static final String RANDOM_TEXT = "q7Rk2Zp9" + "Wx4Lm8Tv" + "3Nb6Yc1H";
    public static final String AWS_ACCESS_KEY = "AKIA" + "Q7ZK3MWT9XBR2LDP";
    public static final String GITHUB_TOKEN = "ghp_" + RANDOM_TEXT + "a5Sd0Fg2Jh7K";
    public static final String GOOGLE_KEY = "AIza" + RANDOM_TEXT + "a5Sd0Fg2Jh7";
    public static final String STRIPE_KEY = "sk_" + "live_" + RANDOM_TEXT;
    public static final String SLACK_TOKEN = "xoxb-" + "7391846205-" + RANDOM_TEXT;
    public static final String GITLAB_TOKEN = "glpat-" + RANDOM_TEXT;
    public static final String PASSWORD = "Tr4vel" + "!Mug92";

    private SyntheticSecrets() {
    }

    public static String jwt() {
        return encode("{\"alg\":\"HS256\",\"typ\":\"JWT\"}") + "." + encode("{\"sub\":\"demo\"}")
                + "." + RANDOM_TEXT;
    }

    /** Has the shape of a private key, but the content is only encoded text. */
    public static String privateKey(String seed) {
        String body = Base64.getEncoder().encodeToString(
                ("not a real key " + seed).repeat(8).getBytes(StandardCharsets.UTF_8));
        return "-----BEGIN " + "PRIVATE KEY-----\n" + body + "\n-----END " + "PRIVATE KEY-----\n";
    }

    private static String encode(String text) {
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(text.getBytes(StandardCharsets.UTF_8));
    }
}
