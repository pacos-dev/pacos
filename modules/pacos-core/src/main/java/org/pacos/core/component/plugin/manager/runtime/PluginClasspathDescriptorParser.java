package org.pacos.core.component.plugin.manager.runtime;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

final class PluginClasspathDescriptorParser {

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    private static final Set<String> ROOT_FIELDS = Set.of("formatVersion", "libraries");
    private static final Set<String> LIBRARY_FIELDS = Set.of("gav", "path", "sha256");
    private static final String LIBRARY_PREFIX = "META-INF/pacos/lib/";

    private PluginClasspathDescriptorParser() { }

    static PluginClasspathDescriptor parse(String json) throws IOException {
        JsonNode root;
        try {
            root = MAPPER.readTree(json);
        } catch (RuntimeException failure) {
            throw new IOException("Invalid plugin classpath JSON", failure);
        }
        if (root == null || !root.isObject() || !fields(root).equals(ROOT_FIELDS)) {
            throw new IOException("Invalid plugin classpath descriptor fields");
        }
        JsonNode version = root.get("formatVersion");
        if (!version.isIntegralNumber() || !version.canConvertToInt()
                || version.intValue() != PluginClasspathDescriptor.VERSION) {
            throw new IOException("Unsupported plugin classpath format version: " + version);
        }
        JsonNode libraries = root.get("libraries");
        if (!libraries.isArray()) {
            throw new IOException("Libraries must be an array");
        }
        List<PluginClasspathDescriptor.Library> parsedLibraries = new ArrayList<>();
        Set<String> paths = new HashSet<>();
        Set<String> coordinates = new HashSet<>();
        for (JsonNode library : libraries) {
            PluginClasspathDescriptor.Library parsed = parseLibrary(library);
            String path = parsed.path();
            String gav = parsed.gav();
            if (!paths.add(path) || !coordinates.add(gav)) {
                throw new IOException("Duplicate private library path or GAV: " + path + " / " + gav);
            }
            parsedLibraries.add(parsed);
        }
        return new PluginClasspathDescriptor(version.intValue(), parsedLibraries);
    }

    private static PluginClasspathDescriptor.Library parseLibrary(JsonNode library) throws IOException {
        if (!library.isObject() || !fields(library).equals(LIBRARY_FIELDS)) {
            throw new IOException("Invalid private library fields");
        }
        String gav = text(library.get("gav"), "library gav");
        String path = text(library.get("path"), "library path");
        String sha256 = text(library.get("sha256"), "library sha256");
        if (!validGav(gav) || !path.startsWith(LIBRARY_PREFIX)
                || !path.substring(LIBRARY_PREFIX.length()).matches("[A-Za-z0-9][A-Za-z0-9_.+-]*[.]jar")
                || !sha256.matches("[0-9a-f]{64}")) {
            throw new IOException("Invalid private library declaration: " + path);
        }
        return new PluginClasspathDescriptor.Library(gav, path, sha256);
    }

    private static boolean validGav(String gav) {
        return gav.matches("[A-Za-z0-9_.-]+:[A-Za-z0-9_.-]+:[A-Za-z0-9][A-Za-z0-9._+-]*(:[A-Za-z0-9][A-Za-z0-9._+-]*)?");
    }

    private static String text(JsonNode node, String label) throws IOException {
        if (node == null || !node.isTextual() || node.textValue().isBlank()) {
            throw new IOException("Missing or invalid " + label);
        }
        return node.textValue();
    }

    private static Set<String> fields(JsonNode node) {
        Set<String> fields = new HashSet<>();
        Iterator<String> names = node.fieldNames();
        names.forEachRemaining(fields::add);
        return fields;
    }
}
