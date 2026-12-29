package com.leaklens.analysis;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

import com.leaklens.detection.Candidate;
import com.leaklens.detection.Entropy;
import com.leaklens.detection.SensitiveNames;
import com.leaklens.model.CredentialType;
import com.leaklens.scanner.SourceText;

/** Uses the surroundings of a match to judge whether it is likely to be a real credential. */
public class ContextAnalyzer {

    private static final int RANDOM_VALUE_BONUS = 20;
    private static final int CONNECTION_BONUS = 5;
    private static final int COMMON_TEST_VALUE_PENALTY = 30;
    private static final int REPEATS_NAME_PENALTY = 30;
    private static final int TEST_FILE_PENALTY = 15;

    private static final int NEARBY_CHARACTERS = 200;

    private static final Pattern CONNECTION_WORDS = Pattern.compile(
            "(?i)host|user|endpoint|jdbc|login|authoriz|connect|[a-z]://");
    private static final Pattern COMMON_TEST_VALUE = Pattern.compile("(?i)change[-_]?(?:me|it)|test");

    /** Names of values that are random by design but are not secret. */
    private static final Pattern CHECKSUM_NAME = Pattern.compile(
            "integrity|checksum|sha\\d|md5|hash|digest|commit|revision|etag|fingerprint|uuid|guid");
    private static final Pattern CHECKSUM_VALUE = Pattern.compile("^sha\\d{3}-");

    /** Returns an empty result if the candidate is clearly not an exposed credential. */
    public Optional<ContextAssessment> analyze(Candidate candidate, SourceText source) {
        if (isOrdinaryValue(candidate)) {
            return Optional.empty();
        }
        FileContext fileContext = FileContext.of(source.file());
        boolean looksRandom = Entropy.looksRandom(candidate.value());
        boolean connectionNearby = mentionsConnection(candidate, source.content());
        List<String> reasons = new ArrayList<>();
        int confidence = candidate.baseConfidence();

        if (candidate.knownFormat()) {
            reasons.add("matches a known credential format");
        } else if (candidate.type() == CredentialType.HIGH_ENTROPY_STRING) {
            reasons.add("looks random, but nothing else identifies it");
        } else {
            reasons.add("variable name suggests a credential");
            if (looksRandom) {
                confidence += RANDOM_VALUE_BONUS;
                reasons.add("value looks randomly generated");
            }
        }
        if (connectionNearby) {
            confidence += CONNECTION_BONUS;
            reasons.add("connection or login details nearby");
        }
        if (isTyped(candidate) && COMMON_TEST_VALUE.matcher(candidate.value()).find()) {
            confidence -= COMMON_TEST_VALUE_PENALTY;
            reasons.add("value resembles a default or test value");
        }
        if (repeatsItsName(candidate)) {
            confidence -= REPEATS_NAME_PENALTY;
            reasons.add("value repeats its own name");
        }
        if (fileContext == FileContext.TEST_OR_EXAMPLE) {
            confidence -= TEST_FILE_PENALTY;
            reasons.add("test or example file");
        }
        return Optional.of(new ContextAssessment(Math.clamp(confidence, 0, 100), reasons,
                fileContext, candidate.knownFormat(), looksRandom, connectionNearby));
    }

    private static boolean isOrdinaryValue(Candidate candidate) {
        if (!isTyped(candidate)) {
            return false;
        }
        if (candidate.type() == CredentialType.HIGH_ENTROPY_STRING
                && (CHECKSUM_NAME.matcher(SensitiveNames.normalise(candidate.variableName())).find()
                || CHECKSUM_VALUE.matcher(candidate.value()).find())) {
            return true;
        }
        return ValueKind.of(candidate.value()) != ValueKind.POSSIBLE_SECRET;
    }

    /**
     * Keys and JWTs are long encoded data whose structure was already checked. Words such as
     * "test" can appear in them by chance, so word checks do not apply.
     */
    private static boolean isTyped(Candidate candidate) {
        return candidate.type() != CredentialType.PRIVATE_KEY && candidate.type() != CredentialType.JWT;
    }

    /** True for text such as password = "Password", which is usually a label. */
    private static boolean repeatsItsName(Candidate candidate) {
        String value = SensitiveNames.normalise(candidate.value());
        return !value.isEmpty()
                && SensitiveNames.normalise(candidate.variableName()).endsWith(value);
    }

    /** Looks at the text on both sides, limited so that very long lines stay fast. */
    private static boolean mentionsConnection(Candidate candidate, String content) {
        int from = Math.max(0, candidate.start() - NEARBY_CHARACTERS);
        int to = Math.min(content.length(), candidate.end() + NEARBY_CHARACTERS);
        return CONNECTION_WORDS.matcher(content.substring(from, candidate.start())).find()
                || CONNECTION_WORDS.matcher(content.substring(candidate.end(), to)).find();
    }
}
