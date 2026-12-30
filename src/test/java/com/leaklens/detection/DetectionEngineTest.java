package com.leaklens.detection;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import com.leaklens.SyntheticSecrets;
import com.leaklens.TestSources;
import com.leaklens.model.CredentialType;

class DetectionEngineTest {

    private final DetectionEngine engine = DetectionEngine.createDefault();

    static Stream<Arguments> knownFormats() {
        return Stream.of(
                Arguments.of(SyntheticSecrets.AWS_ACCESS_KEY, CredentialType.CLOUD_ACCESS_KEY),
                Arguments.of(SyntheticSecrets.GITHUB_TOKEN, CredentialType.AUTHENTICATION_TOKEN),
                Arguments.of(SyntheticSecrets.GITLAB_TOKEN, CredentialType.AUTHENTICATION_TOKEN),
                Arguments.of(SyntheticSecrets.SLACK_TOKEN, CredentialType.AUTHENTICATION_TOKEN),
                Arguments.of(SyntheticSecrets.GOOGLE_KEY, CredentialType.API_KEY),
                Arguments.of(SyntheticSecrets.STRIPE_KEY, CredentialType.API_KEY),
                Arguments.of("sk-" + SyntheticSecrets.RANDOM_TEXT + "a5Sd0Fg2", CredentialType.API_KEY),
                Arguments.of(SyntheticSecrets.jwt(), CredentialType.JWT));
    }

    @ParameterizedTest
    @MethodSource("knownFormats")
    void recognisesKnownFormatsEvenWithoutAUsefulName(String secret, CredentialType type) {
        assertDetects("App.java", "call(\"" + secret + "\");", type, secret);
    }

    /**
     * Files without the texts in "contains" are skipped, so a missing text would hide secrets.
     * Every variant of every format is therefore tried once.
     */
    @ParameterizedTest
    @ValueSource(strings = {"AKIA", "ASIA", "sk_live_", "sk_test_", "rk_live_", "rk_test_", "ghp_",
        "gho_", "ghu_", "ghs_", "ghr_", "github_pat_", "xoxa-", "xoxb-", "xoxp-", "xoxr-", "xoxs-"})
    void recognisesEveryVariantOfAFormat(String start) {
        String rest = start.length() == 4 && start.endsWith("A")
                ? SyntheticSecrets.AWS_ACCESS_KEY.substring(4)
                : SyntheticSecrets.RANDOM_TEXT.repeat(3);

        List<Candidate> candidates = detect("App.java", "call(\"" + start + rest + "\");");

        assertEquals(1, candidates.size());
        assertTrue(candidates.getFirst().knownFormat());
    }

    @ParameterizedTest
    @ValueSource(strings = {"postgres", "postgresql", "mysql", "mariadb", "mongodb", "mongodb+srv",
        "redis", "rediss", "amqp", "amqps"})
    void recognisesEveryKindOfDatabaseAddress(String protocol) {
        assertDetects("App.java", "open(\"" + protocol + "://app:Tr4velMug92@db/shop\");",
                CredentialType.DATABASE_PASSWORD, "Tr4velMug92");
    }

    /** Each row is a file name and a line in which PW stands for the password. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '~', value = {
        "App.java       | String password = \"PW\";",
        "App.java       | props.put(\"password\", \"PW\");",
        "app.py         | password: str = 'PW'",
        "app.js         | const cfg = { user: 'a', password: 'PW' };",
        "app.ts         | const password: string = `PW`;",
        "app.json       | {\"user\": \"a\", \"password\": \"PW\"}",
        "app.yml        | password: PW",
        "app.yml        | password: PW # change later",
        "app.properties | mail.password=PW",
        ".env           | export SMTP_PASSWORD=PW",
        "web.config     | <add key=\"Password\" value=\"PW\"/>",
        "app.xml        | <password>PW</password>",
        "app.xml        | <property name=\"password\">PW</property>"
    })
    void recognisesPasswordsInEverySupportedSyntax(String file, String line) {
        assertDetects(file, line.replace("PW", SyntheticSecrets.PASSWORD),
                CredentialType.PASSWORD, SyntheticSecrets.PASSWORD);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "url=postgresql://app:PW@db.internal/shop",
        "url=Server=db;User=app;Password=PW;Port=1",
        "url=jdbc:mysql://db/shop?user=app&password=PW"
    })
    void recognisesPasswordsInsideConnectionStrings(String line) {
        String password = "Tr4velMug92";
        assertDetects("app.properties", line.replace("PW", password),
                CredentialType.DATABASE_PASSWORD, password);
    }

    @Test
    void usesYamlNestingToIdentifyTheType() {
        String yaml = """
                spring:
                  datasource:
                    url: none
                    password: Tr4velMug92
                  mail:
                    password: "Tr4velMug93"
                jwt:
                  secret: Tr4velMug94
                """;

        assertEquals(List.of(CredentialType.DATABASE_PASSWORD, CredentialType.PASSWORD,
                CredentialType.JWT_SIGNING_SECRET),
                detect("app.yml", yaml).stream().map(Candidate::type).toList());
    }

    @Test
    void doesNotPairNeighboursInAList() {
        assertNothing("App.java", "List.of(\"id\", \"token\", \"entity\");");
    }

    @Test
    void reportsHexadecimalOnlyWhenItHasAName() {
        String hex = "9f3c1ab27e" + "d84056bb19" + "ce73fa0d2864";

        assertNothing("App.java", "add(\"" + hex + "\");");
        assertDetects("App.java", "seed = \"" + hex + "\"", CredentialType.HIGH_ENTROPY_STRING, hex);
    }

    @Test
    void doesNotTreatCodeExpressionsAsValues() {
        assertNothing("App.java", "password = loadPassword();\nif (password == \"abcd\") {}");
    }

    @Test
    void reportsARandomValueThatNothingElseIdentifies() {
        assertDetects("App.java", "connect(\"" + SyntheticSecrets.RANDOM_TEXT + "\");",
                CredentialType.HIGH_ENTROPY_STRING, SyntheticSecrets.RANDOM_TEXT);
    }

    @Test
    void reportsOneSecretOnceEvenIfSeveralRulesMatch() {
        String line = "GITHUB_API_TOKEN=" + SyntheticSecrets.GITHUB_TOKEN;

        List<Candidate> candidates = detect(".env", line);

        assertEquals(1, candidates.size());
        assertEquals(true, candidates.getFirst().knownFormat());
    }

    @Test
    void rejectsTextThatOnlyResemblesAJwt() {
        // Starts like a JWT, but the first part does not decode to a JWT header.
        String lookalike = "eyJ" + "hYmNkZWZn" + ".eyJ" + "hYmNk" + ".abcdefghijkl";

        assertNothing("notes.txt", lookalike);
    }

    @Test
    void givesDifferentPrivateKeysDifferentValues() {
        List<Candidate> keys = detect("keys.txt",
                SyntheticSecrets.privateKey("one") + SyntheticSecrets.privateKey("two"));

        assertEquals(2, keys.size());
        assertEquals(CredentialType.PRIVATE_KEY, keys.getFirst().type());
        assertFalse(keys.get(0).value().equals(keys.get(1).value()));
    }

    @Test
    void findsAPrivateKeyWrittenAsAStringLiteral() {
        String literal = "String pem = \"" + SyntheticSecrets.privateKey("one").replace("\n", "\\n") + "\";";

        List<Candidate> keys = detect("App.java", literal);

        assertEquals(1, keys.size());
        assertEquals(CredentialType.PRIVATE_KEY, keys.getFirst().type());
    }

    @Test
    void ignoresCodeThatOnlyMentionsAPrivateKeyHeader() {
        assertNothing("App.java", "if (pem.startsWith(\"-----BEGIN PRIVATE KEY-----\")) {}");
    }

    @Test
    void neverPrintsTheDetectedValue() {
        Candidate candidate = detect("a.yml", "password: " + SyntheticSecrets.PASSWORD).getFirst();

        assertFalse(candidate.toString().contains(SyntheticSecrets.PASSWORD));
    }

    /** Scanned files are untrusted, so text built to slow down matching must not succeed. */
    @ParameterizedTest
    @CsvSource(quoteCharacter = '~', value = {
        "a", "a=", "a:", "\"", "\"a\":", "eyJ", "sk-", "postgres://", "-----BEGIN PRIVATE KEY-----",
        "password=\"abcd\",", "<name>", ";pwd=", "~ ~"
    })
    void staysFastOnHostileInput(String repeated) {
        String content = repeated.repeat(1_000_000 / repeated.length());

        assertTimeoutPreemptively(Duration.ofSeconds(15), () -> detect("bad.config", content));
    }

    @Test
    void staysFastOnDeeplyNestedYaml() {
        StringBuilder yaml = new StringBuilder();
        for (int depth = 0; depth < 1_500; depth++) {
            yaml.append(" ".repeat(depth)).append("password:\n");
        }

        assertTimeoutPreemptively(Duration.ofSeconds(15), () -> detect("bad.yml", yaml.toString()));
    }

    private void assertDetects(String file, String content, CredentialType type, String value) {
        List<Candidate> candidates = detect(file, content);

        assertEquals(1, candidates.size(), "Number of candidates");
        assertEquals(type, candidates.getFirst().type());
        assertEquals(value, candidates.getFirst().value());
    }

    private void assertNothing(String file, String content) {
        assertEquals(List.of(), detect(file, content));
    }

    private List<Candidate> detect(String file, String content) {
        return engine.detect(TestSources.source(file, content));
    }
}
