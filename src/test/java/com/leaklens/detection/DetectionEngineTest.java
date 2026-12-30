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

    /** The file types that only a check for developers includes. PW stands for the password. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '~', value = {
        "main.go        | password := \"PW\"",
        "main.go        | var adminPassword string = \"PW\"",
        "main.go        | cfg := Config{Password: \"PW\"}",
        "app.rb         | password = 'PW'",
        "app.rb         | connect(password: 'PW')",
        "app.php        | $password = 'PW';",
        "app.php        | define('ADMIN_PASSWORD', 'PW');",
        "app.php        | 'password' => 'PW',",
        "App.cs         | private const string Password = \"PW\";",
        "App.kt         | val password: String = \"PW\"",
        "App.scala      | val password = \"PW\"",
        "build.gradle   | password = 'PW'",
        "App.swift      | let password: String = \"PW\"",
        "main.rs        | let password = \"PW\";",
        "main.rs        | const PASSWORD: &str = \"PW\";",
        "main.rs        | static PASSWORD: &'static str = \"PW\";",
        "main.c         | const char *password = \"PW\";",
        "main.c         | char password[] = \"PW\";",
        "main.h         | #define ADMIN_PASSWORD \"PW\"",
        "App.tsx        | <Login password=\"PW\" />",
        "run.sh         | PASSWORD=PW",
        "run.sh         | export ADMIN_PASSWORD='PW'",
        "run.sh         | PASSWORD=PW ./deploy",
        "run.ps1        | $password = \"PW\"",
        "run.bat        | set PASSWORD=PW",
        "run.cmd        | set \"PASSWORD=PW\"",
        "main.tf        | password = \"PW\"",
        "a.tfvars       | admin_password = \"PW\"",
        "a.toml         | password = \"PW\"",
        "a.ini          | password = PW",
        "a.cfg          | password: PW",
        "a.conf         | password=PW",
        "a.sql          | SET password = 'PW';",
        "a.md           | Set `password = \"PW\"` first.",
        "a.html         | <input type=\"password\" name=\"password\" value=\"PW\">",
        "Dockerfile     | ENV ADMIN_PASSWORD=PW",
        "Dockerfile     | ENV ADMIN_PASSWORD PW",
        "Dockerfile     | ARG ADMIN_PASSWORD=PW",
        ".netrc         | machine a.example login me password PW",
        ".pypirc        | password = PW"
    })
    void recognisesPasswordsInMoreLanguages(String file, String line) {
        String password = "Tr4velMug92";
        assertDetects(file, line.replace("PW", password), CredentialType.PASSWORD, password);
    }

    @Test
    void recognisesTheTokenOfAPackageRegistry() {
        assertDetects(".npmrc", "//registry.example/:_authToken=" + SyntheticSecrets.RANDOM_TEXT,
                CredentialType.AUTHENTICATION_TOKEN, SyntheticSecrets.RANDOM_TEXT);
    }

    /** Scripts read most passwords from somewhere else, which is what they should do. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '~', value = {
        "run.sh     | PASSWORD=$1",
        "run.sh     | password=$input",
        "run.sh     | password=\"$input\"",
        "run.sh     | password=\"$(cat file)\"",
        "run.sh     | password=${input:-}",
        "run.sh     | password=`cat file`",
        "run.ps1    | $password = \"$secret\"",
        "run.bat    | set PASSWORD=%1",
        "Dockerfile | ENV PASSWORD=$PASSWORD",
        "Dockerfile | ARG PASSWORD",
        "app.php    | $password = \"$input\";"
    })
    void ignoresValuesThatScriptsReadFromElsewhere(String file, String line) {
        assertNothing(file, line);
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

    /** Each row is a file whose syntax has patterns of its own, and text that almost matches. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '~', ignoreLeadingAndTrailingWhitespace = false,
            value = {
        "a.go|a string ", "a.go|a ", "a.rs|a: &'a ", "a.c|a[0]", "a.c|#define a ", "a.c|# ",
        "a.sh|export ", "a.sh|a=", "a.php|\"$a\"=", "Dockerfile|ENV ",
        "Dockerfile|ENV a ", "a.bat|set ", "a.bat|@ ", ".npmrc|//", ".npmrc|//a:",
        ".netrc|password ", ".netrc| ", "a.html|name=\"a\" "
    })
    void staysFastOnHostileInputInMoreLanguages(String file, String repeated) {
        String content = repeated.repeat(1_000_000 / repeated.length());

        assertTimeoutPreemptively(Duration.ofSeconds(15), () -> detect(file, content));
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
