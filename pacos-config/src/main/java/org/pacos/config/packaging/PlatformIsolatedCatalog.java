package org.pacos.config.packaging;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.jar.JarInputStream;
import java.util.regex.Pattern;

/** Reads the versioned platform private-runtime contract shared by packaging and runtime. */
public final class PlatformIsolatedCatalog {
    private static final String GROUP_ID = "groupId";

    private PlatformIsolatedCatalog() {
    }

    /** Loads embedded private versions and checks that their GA set matches the GA catalog. */
    public static Map<String, String> versions(Set<String> ids) throws IOException {
        try (InputStream input = PlatformIsolatedCatalog.class.getResourceAsStream(
                "/META-INF/pacos/platform-isolated-versions-v1.txt")) {
            if (input == null) {
                throw new IOException("Missing platform isolated versions catalog");
            }
            return parseVersions(new String(input.readAllBytes(), StandardCharsets.UTF_8).lines().toList(), ids);
        }
    }

    /** Validates the versioned GAV catalog against the supplied GA set. */
    public static Map<String, String> parseVersions(List<String> lines, Set<String> ids) throws IOException {
        if (lines.isEmpty() || !"version=1".equals(lines.getFirst())) {
            throw new IOException("Invalid platform isolated versions catalog");
        }
        Map<String, String> result = new LinkedHashMap<>();
        for (String line : lines.subList(1, lines.size())) {
            String[] parts = line.split(":", -1);
            if (parts.length != 3 || !line.matches("[A-Za-z0-9_.-]+:[A-Za-z0-9_.-]+:[A-Za-z0-9_.+-]+")
                    || result.putIfAbsent(parts[0] + ":" + parts[1], parts[2]) != null) {
                throw new IOException("Invalid platform isolated coordinate: " + line);
            }
        }
        if (result.isEmpty() || !result.keySet().equals(ids)) {
            throw new IOException("Platform isolated GA and GAV catalogs differ");
        }
        return Collections.unmodifiableMap(result);
    }

    /** Parses a versioned GA catalog and rejects empty or duplicate coordinates. */
    public static Set<String> parseIds(List<String> lines) throws IOException {
        if (lines.isEmpty() || !"version=1".equals(lines.getFirst())) {
            throw new IOException("Invalid platform isolated GA catalog header");
        }
        Set<String> ids = new LinkedHashSet<>();
        for (String line : lines.subList(1, lines.size())) {
            if (!line.matches("[A-Za-z0-9_.-]+:[A-Za-z0-9_.-]+") || !ids.add(line)) {
                throw new IOException("Invalid or duplicate platform isolated GA: " + line);
            }
        }
        if (ids.isEmpty()) {
            throw new IOException("Empty platform isolated GA catalog");
        }
        return Collections.unmodifiableSet(ids);
    }

    /** Returns the expected unclassified runtime JAR filename. */
    public static String archiveName(String id, String version) {
        return id.substring(id.indexOf(':') + 1) + "-" + version + ".jar";
    }

    /** Checks whether a filename could belong to an artifact, including wrong versions. */
    public static boolean matchesArchiveName(String id, String filename) {
        String artifact = id.substring(id.indexOf(':') + 1);
        return Pattern.matches(Pattern.quote(artifact) + "-[0-9][A-Za-z0-9._+-]*\\.jar", filename);
    }

    /** Checks embedded GAV when present; some valid JARs omit pom.properties. */
    public static void validateArchiveMetadata(String id, String version, InputStream archive) throws IOException {
        String[] coordinate = id.split(":", 2);
        String expected = "META-INF/maven/" + coordinate[0] + "/" + coordinate[1] + "/pom.properties";
        try (JarInputStream jar = new JarInputStream(archive)) {
            for (var entry = jar.getNextJarEntry(); entry != null; entry = jar.getNextJarEntry()) {
                if (!entry.getName().startsWith("META-INF/maven/")
                        || !entry.getName().endsWith("/pom.properties")) {
                    continue;
                }
                Properties properties = new Properties();
                properties.load(jar);
                if (expected.equals(entry.getName()) && (!coordinate[0].equals(properties.getProperty(GROUP_ID))
                        || !coordinate[1].equals(properties.getProperty("artifactId"))
                        || !version.equals(properties.getProperty("version")))) {
                    throw new IOException("Archive Maven metadata mismatch: expected " + id + ":" + version);
                }
                if (coordinate[1].equals(properties.getProperty("artifactId"))
                        && !coordinate[0].equals(properties.getProperty(GROUP_ID))) {
                    throw new IOException("Archive groupId mismatch for " + id + ": "
                            + properties.getProperty(GROUP_ID));
                }
            }
        }
    }
}
