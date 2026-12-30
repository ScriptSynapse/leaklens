package com.leaklens.detection;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.leaklens.model.CredentialType;
import com.leaklens.scanner.SourceText;

/**
 * Recognises private keys in PEM format, including keys inside string literals.
 *
 * <p>The header alone is not enough, because code that reads keys also mentions it. Key
 * material must follow. That material is also what makes each key's fingerprint unique.
 */
public class PrivateKeyRule extends DetectionRule {

    private static final Pattern HEADER =
            Pattern.compile("-----BEGIN (?:[A-Z0-9]{1,10} ){0,2}PRIVATE KEY(?: BLOCK)?-----");
    private static final String MARKER = "-----";
    private static final String FOOTER = MARKER + "END ";
    private static final Pattern KEY_MATERIAL = Pattern.compile("[A-Za-z0-9+/=]{16,}+");

    private static final int MINIMUM_KEY_MATERIAL = 40;

    public PrivateKeyRule() {
        super("private-key", 95);
    }

    @Override
    public String description() {
        return "Private key in PEM format";
    }

    @Override
    public List<Candidate> detect(SourceText source) {
        List<Candidate> candidates = new ArrayList<>();
        String content = source.content();
        Matcher header = HEADER.matcher(content);
        while (header.find()) {
            // Only read as far as the next marker. Text is then never read twice, however many
            // headers a hostile file contains.
            int end = content.indexOf(MARKER, header.end());
            if (end < 0 || !content.startsWith(FOOTER, end)) {
                continue;
            }
            String material = extractKeyMaterial(content.substring(header.end(), end));
            if (material.length() >= MINIMUM_KEY_MATERIAL) {
                candidates.add(new Candidate(id(), CredentialType.PRIVATE_KEY, "",
                        material, header.start(), end, baseConfidence(), true));
            }
        }
        return candidates;
    }

    /** Joins the Base64 parts, leaving out line breaks, quotes and written "\n" sequences. */
    private static String extractKeyMaterial(String body) {
        StringBuilder material = new StringBuilder();
        Matcher matcher = KEY_MATERIAL.matcher(body.replace("\\r", " ").replace("\\n", " "));
        while (matcher.find()) {
            material.append(matcher.group());
        }
        return material.toString();
    }
}
