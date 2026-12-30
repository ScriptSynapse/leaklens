package com.leaklens.config;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

/** Facts about this copy of LEAKLENS. */
public final class AppInfo {

    private static final String FILE = "/app/application.properties";
    private static final String UNKNOWN = "unknown";

    private AppInfo() {
    }

    /**
     * Whether this copy is still being worked on. A build without Maven has no version, so it
     * cannot be a release either.
     */
    public static boolean isDevelopmentVersion() {
        return isDevelopmentVersion(version());
    }

    static boolean isDevelopmentVersion(String version) {
        return version.equals(UNKNOWN) || version.endsWith("-SNAPSHOT");
    }

    /** Returns the version from pom.xml, so that it is written down in only one place. */
    public static String version() {
        try (InputStream stream = AppInfo.class.getResourceAsStream(FILE)) {
            if (stream == null) {
                return UNKNOWN;
            }
            Properties properties = new Properties();
            properties.load(stream);
            String version = properties.getProperty("version", UNKNOWN);
            // An IDE that builds without Maven leaves the placeholder in the file.
            return version.startsWith("$") ? UNKNOWN : version;
        } catch (IOException e) {
            return UNKNOWN;
        }
    }
}
