package com.leaklens.scanner;

import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Settings that control which files are discovered.
 *
 * @param extensions          file types to include, with or without a leading dot
 * @param excludedDirectories folder names to skip wherever they appear
 * @param maxFileSizeBytes    largest file to include
 */
public record ScanOptions(Set<String> extensions, Set<String> excludedDirectories,
        long maxFileSizeBytes) {

    private static final Set<String> DEFAULT_EXTENSIONS = Set.of("java", "py", "js", "ts", "json",
            "xml", "yaml", "yml", "properties", "env", "config", "txt");

    /** Other languages, scripts and files that often hold credentials. */
    private static final Set<String> MORE_EXTENSIONS = Set.of("bash", "bat", "c", "cfg", "cjs",
            "cmd", "conf", "cpp", "cs", "dockerfile", "go", "gradle", "groovy", "h", "hpp", "html",
            "ini", "jsx", "key", "kt", "kts", "md", "mjs", "netrc", "npmrc", "pem", "php", "ps1",
            "psm1", "pypirc", "rb", "rs", "scala", "sh", "sql", "swift", "tf", "tfvars", "toml",
            "tsx", "vue");

    /** Version control data, downloaded dependencies and generated output. */
    private static final Set<String> DEFAULT_EXCLUDED_DIRECTORIES = Set.of(".git", ".svn", ".hg",
            "node_modules", "target", "build", "dist", ".gradle", ".venv", "venv", "__pycache__");

    private static final long DEFAULT_MAX_FILE_SIZE_BYTES = 5L * 1024 * 1024;

    public ScanOptions {
        extensions = normalise(extensions, true);
        excludedDirectories = normalise(excludedDirectories, false);
        if (extensions.isEmpty()) {
            throw new IllegalArgumentException("Select at least one file extension");
        }
        if (maxFileSizeBytes < 1) {
            throw new IllegalArgumentException("Maximum file size must be at least 1 byte");
        }
    }

    public static ScanOptions defaults() {
        return new ScanOptions(DEFAULT_EXTENSIONS, DEFAULT_EXCLUDED_DIRECTORIES,
                DEFAULT_MAX_FILE_SIZE_BYTES);
    }

    /**
     * Also covers the other languages and scripts that developers use. The desktop application
     * keeps the shorter list, so that its new scans can be compared with earlier ones.
     */
    public static ScanOptions forDevelopers() {
        Set<String> extensions = new HashSet<>(DEFAULT_EXTENSIONS);
        extensions.addAll(MORE_EXTENSIONS);
        return new ScanOptions(extensions, DEFAULT_EXCLUDED_DIRECTORIES,
                DEFAULT_MAX_FILE_SIZE_BYTES);
    }

    public boolean includesExtension(String extension) {
        return extensions.contains(extension.toLowerCase(Locale.ROOT));
    }

    public boolean excludesDirectory(String directoryName) {
        return excludedDirectories.contains(directoryName.toLowerCase(Locale.ROOT));
    }

    /** A HashSet removes duplicates and answers "is this included?" in constant time. */
    private static Set<String> normalise(Set<String> values, boolean removeLeadingDot) {
        Set<String> result = new HashSet<>();
        for (String value : values) {
            String text = value.strip().toLowerCase(Locale.ROOT);
            if (removeLeadingDot && text.startsWith(".")) {
                text = text.substring(1);
            }
            if (text.isEmpty()) {
                throw new IllegalArgumentException("Extensions and folder names must not be blank");
            }
            result.add(text);
        }
        return Collections.unmodifiableSet(result);
    }
}
