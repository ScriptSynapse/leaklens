package com.leaklens.detection;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.leaklens.SyntheticSecrets;
import com.leaklens.model.CredentialType;
import com.leaklens.model.SourceFile;
import com.leaklens.scanner.SourceText;

class CustomRuleTest {

    private static final String TOKEN = "acme_" + "k3j5h2g8f6d4s1a9";

    @Test
    void findsAFormatThatOnlyTheProjectKnows() {
        List<Candidate> found = engine("(?P<secret>acme_[a-z0-9]{16})", CredentialType.API_KEY)
                .detect(text("# see " + TOKEN + " here"));

        assertEquals(1, found.size());
        assertEquals("custom.acme", found.getFirst().ruleId());
        assertEquals(TOKEN, found.getFirst().value());
        assertEquals(6, found.getFirst().start());
    }

    @Test
    void replacesABuiltInMatchOnlyIfNothingGetsLessSerious() {
        SourceText source = text("password = \"" + TOKEN + "\"");
        String pattern = "(?P<secret>acme_[a-z0-9]{16})";

        assertEquals(List.of("custom.acme"), ids(engine(pattern, CredentialType.API_KEY), source));
        assertEquals(List.of("custom.acme", "named-value"),
                ids(engine(pattern, CredentialType.HIGH_ENTROPY_STRING), source));
    }

    /** A project must not be able to hide a credential behind a rule of its own. */
    @ParameterizedTest
    @ValueSource(strings = {"(?s)(?P<secret>.+)", "(?P<secret>[^\\s]+)", "(?P<secret>[a-zA-Z0-9_]+)",
        "(?P<secret>.)", "(?P<secret>password.*)"})
    void neverHidesABuiltInMatch(String pattern) {
        String content = "password = \"" + SyntheticSecrets.PASSWORD + "\"\ntoken = \""
                + SyntheticSecrets.GITHUB_TOKEN + "\"\n" + SyntheticSecrets.jwt() + "\n";
        List<String> builtIn = values(DetectionEngine.createDefault(), content);
        for (CredentialType type : CredentialType.values()) {
            assertTrue(values(engine(pattern, type), content).containsAll(builtIn), type.name());
        }
        assertTrue(ids(engine(pattern, CredentialType.HIGH_ENTROPY_STRING), text(content))
                .containsAll(List.of("named-value", "github-token", "jwt")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"(", "acme_[a-z]+", "(?P<other>x)", "(?P<secret>x*)", "(?P<secret>)",
        "(?<!a)(?P<secret>b)", "(?P<secret>(a)\\1)", "(?P<secret>(a{1000}){1000})",
        "(?P<secret>x{1000}y{1000}z{1000})"})
    void refusesPatternsThatCannotBeUsed(String pattern) {
        IllegalArgumentException refusal = assertThrows(IllegalArgumentException.class,
                () -> rule(pattern, Duration.ofSeconds(20)));
        assertFalse(refusal.getMessage().contains(pattern), "the file is never quoted");
    }

    /** Java's own expressions would need longer than the age of the universe for the first one. */
    @Test
    void cannotMakeAScanHang() {
        SourceText source = text("a".repeat(1_000_000));
        assertTimeoutPreemptively(Duration.ofSeconds(20), () -> {
            assertEquals(0, rule("(?P<secret>(a+)+)!", Duration.ofSeconds(15)).detect(source).size());
            CustomRuleException stopped = assertThrows(CustomRuleException.class,
                    () -> rule("(?s)(?P<secret>a)(.*b)?", Duration.ofSeconds(1)).detect(source));
            assertTrue(stopped.getMessage().contains("custom.acme"));
            assertTrue(assertThrows(CustomRuleException.class,
                    () -> rule("(?P<secret>a)", Duration.ofSeconds(15)).detect(source))
                    .getMessage().contains("10000 times"));
        });
    }

    @Test
    void stopsWhenTheScanIsCancelled() {
        Thread.currentThread().interrupt();
        try {
            assertThrows(CustomRuleException.class, () -> rule("(?s)(?P<secret>a)(.*b)?",
                    Duration.ofSeconds(20)).detect(text("a".repeat(100_000))));
        } finally {
            assertTrue(Thread.interrupted());
        }
    }

    private static CustomRule rule(String pattern, Duration time) {
        return new CustomRule("custom.acme", "Test", CredentialType.API_KEY, pattern, time);
    }

    private static DetectionEngine engine(String pattern, CredentialType type) {
        return DetectionEngine.createDefault(
                List.of(new CustomRule("custom.acme", "Test", type, pattern)));
    }

    private static List<String> ids(DetectionEngine engine, SourceText source) {
        return engine.detect(source).stream().map(Candidate::ruleId).distinct().sorted().toList();
    }

    private static List<String> values(DetectionEngine engine, String content) {
        return engine.detect(text(content)).stream().map(Candidate::value).toList();
    }

    private static SourceText text(String content) {
        return new SourceText(new SourceFile(Path.of("a.py"), "a.py", "py", content.length()),
                content);
    }
}
