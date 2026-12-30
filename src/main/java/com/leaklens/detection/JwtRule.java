package com.leaklens.detection;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.regex.Pattern;

import com.leaklens.model.CredentialType;

/** Recognises JSON Web Tokens and confirms that the first part really is a JWT header. */
public class JwtRule extends PatternRule {

    private static final Pattern THREE_PARTS = Pattern.compile("(?<![A-Za-z0-9_-])(?<secret>"
            + "eyJ[A-Za-z0-9_-]{5,2000}+[.]eyJ[A-Za-z0-9_-]{2,8000}+[.][A-Za-z0-9_-]{10,1000}+)");

    public JwtRule() {
        super("jwt", "JSON Web Token", CredentialType.JWT, 90, THREE_PARTS, List.of("eyJ"));
    }

    @Override
    protected boolean isPlausible(String value) {
        String header = value.substring(0, value.indexOf('.'));
        try {
            String json = new String(Base64.getUrlDecoder().decode(header), StandardCharsets.UTF_8);
            return json.contains("\"alg\"");
        } catch (IllegalArgumentException e) {
            return false; // Not valid Base64, so not a JWT.
        }
    }
}
