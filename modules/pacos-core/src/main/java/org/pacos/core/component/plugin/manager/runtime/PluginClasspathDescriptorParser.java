package org.pacos.core.component.plugin.manager.runtime;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;

final class PluginClasspathDescriptorParser {

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    private static final Set<String> ROOT_FIELDS = Set.of("formatVersion", "libraries", "sharedContracts");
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
        JsonNode contracts = root.get("sharedContracts");
        if (!libraries.isArray() || !contracts.isArray()) {
            throw new IOException("Libraries and shared contracts must be arrays");
        }
        List<PluginClasspathDescriptor.Library> parsedLibraries = new ArrayList<>();
        Set<String> paths = new HashSet<>();
        Set<String> coordinates = new HashSet<>();
        for (JsonNode library : libraries) {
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
            if (!paths.add(path) || !coordinates.add(gav)) {
                throw new IOException("Duplicate private library path or GAV: " + path + " / " + gav);
            }
            parsedLibraries.add(new PluginClasspathDescriptor.Library(gav, path, sha256));
        }
        List<String> parsedContracts = new ArrayList<>();
        Set<String> uniqueContracts = new HashSet<>();
        for (JsonNode contract : contracts) {
            String gav = text(contract, "shared contract");
            if (!validGav(gav) || !uniqueContracts.add(gav)) {
                throw new IOException("Invalid or duplicate shared contract: " + gav);
            }
            parsedContracts.add(gav);
        }
        return new PluginClasspathDescriptor(version.intValue(), parsedLibraries, parsedContracts);
    }

    private static boolean validGav(String gav) {
        return gav.matches("[A-Za-z0-9_.-]+:[A-Za-z0-9_.-]+:[A-Za-z0-9][A-Za-z0-9._+-]*");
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
