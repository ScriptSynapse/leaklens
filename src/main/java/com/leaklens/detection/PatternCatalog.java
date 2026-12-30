package com.leaklens.detection;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.TreeSet;
import java.util.regex.Pattern;

import com.leaklens.model.CredentialType;

/** Loads detection patterns from configuration, so they can change without changing code. */
public class PatternCatalog {

    private static final String DEFAULT_RESOURCE = "/detection/patterns.properties";
    private static final String FORMAT = "format.";
    private static final String TYPE = ".type";
    private static final String NAME = "name.";
    private static final String EXCLUDE = "exclude";

    private final Properties properties;

    PatternCatalog(Properties properties) {
        this.properties = properties;
    }

    /** Loads the patterns that are built into the application. */
    public static PatternCatalog loadDefault() {
        try (InputStream input = PatternCatalog.class.getResourceAsStream(DEFAULT_RESOURCE)) {
            if (input == null) {
                throw new IllegalStateException("Missing application resource: " + DEFAULT_RESOURCE);
            }
            Reader reader = new InputStreamReader(input, StandardCharsets.UTF_8);
            Properties properties = new Properties();
            properties.load(reader);
            return new PatternCatalog(properties);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Creates one rule for each configured format. */
    public List<DetectionRule> createFormatRules() {
        List<DetectionRule> rules = new ArrayList<>();
        // A TreeSet gives a fixed order, because Properties does not keep the file's order.
        for (String key : new TreeSet<>(properties.stringPropertyNames())) {
            if (key.startsWith(FORMAT) && key.endsWith(TYPE)) {
                String prefix = key.substring(0, key.length() - TYPE.length());
                rules.add(new PatternRule(prefix.substring(FORMAT.length()),
                        required(prefix + ".description"),
                        CredentialType.valueOf(required(key)),
                        Integer.parseInt(required(prefix + ".confidence")),
                        Pattern.compile(required(prefix + ".pattern")),
                        readList(prefix + ".contains")));
            }
        }
        return rules;
    }

    public SensitiveNames createSensitiveNames() {
        Map<CredentialType, Pattern> patterns = new EnumMap<>(CredentialType.class);
        for (CredentialType type : CredentialType.values()) {
            if (properties.containsKey(NAME + type)) {
                patterns.put(type, Pattern.compile(required(NAME + type)));
            }
        }
        return new SensitiveNames(patterns, Pattern.compile(required(NAME + EXCLUDE)));
    }

    private List<String> readList(String key) {
        return Arrays.stream(properties.getProperty(key, "").split(","))
                .map(String::strip)
                .filter(text -> !text.isEmpty())
                .toList();
    }

    private String required(String key) {
        String value = properties.getProperty(key);
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Missing detection setting: " + key);
        }
        return value.strip();
    }
}
