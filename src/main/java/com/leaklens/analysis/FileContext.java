package com.leaklens.analysis;

import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

import com.leaklens.model.SourceFile;

/** The role a file appears to have, judged from its folders, name and extension. */
public enum FileContext {

    PRODUCTION("Production file", 20),
    ENVIRONMENT("Environment file", 20),
    CONFIGURATION("Configuration file", 16),
    SOURCE_CODE("Source code", 14),
    PLAIN_TEXT("Plain text file", 8),
    TEST_OR_EXAMPLE("Test or example file", 5);

    /** Most risk points a file's context can contribute. */
    public static final int MAXIMUM_POINTS = 20;

    private static final Set<String> TEST_FOLDERS = Set.of("test", "tests", "__tests__", "spec",
            "fixtures", "mocks", "__mocks__", "testdata", "example", "examples", "samples");

    /** Matches AppTest.java, test_app.py, app.spec.ts and .env.example. */
    private static final Pattern TEST_NAME = Pattern.compile(
            "(?:Tests?|IT)[.]java$|^test_|_test[.]|[.](?:test|spec|example|sample|template)(?:[.]|$)");
    private static final Pattern PRODUCTION_PATH =
            Pattern.compile("(?:^|[/._-])prod(?:uction)?(?:[/._-]|$)");

    private final String displayName;
    private final int riskPoints;

    FileContext(String displayName, int riskPoints) {
        this.displayName = displayName;
        this.riskPoints = riskPoints;
    }

    public static FileContext of(SourceFile file) {
        String path = file.relativePath();
        String[] parts = path.split("/");
        String fileName = parts[parts.length - 1];
        // Checks folders only, so the file name itself is left out.
        boolean inTestFolder = Arrays.stream(parts, 0, parts.length - 1)
                .anyMatch(folder -> TEST_FOLDERS.contains(folder.toLowerCase(Locale.ROOT)));
        if (inTestFolder || TEST_NAME.matcher(fileName).find()) {
            return TEST_OR_EXAMPLE;
        }
        if (PRODUCTION_PATH.matcher(path.toLowerCase(Locale.ROOT)).find()) {
            return PRODUCTION;
        }
        return switch (file.extension()) {
            case "env" -> ENVIRONMENT;
            case "properties", "yaml", "yml", "json", "xml", "config", "ini", "cfg", "conf", "toml",
                    "tfvars", "npmrc", "netrc", "pypirc", "pem", "key" -> CONFIGURATION;
            case "txt", "md", "html" -> PLAIN_TEXT;
            default -> SOURCE_CODE;
        };
    }

    public String displayName() {
        return displayName;
    }

    public int riskPoints() {
        return riskPoints;
    }
}
