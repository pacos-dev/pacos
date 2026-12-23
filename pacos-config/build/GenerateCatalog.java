package org.pacos.config.packaging; // NOSONAR: build/ source is launched before Maven compilation

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;

/** Generates the private runtime GA and GAV catalogs from Maven resolved dependencies. */
// Source-file launch runs in generate-resources, before Maven compiles this source.
public final class GenerateCatalog {
    private GenerateCatalog() { }

    public static void main(String[] args) throws IOException {
        generate(Path.of(args[0]), Path.of(args[1]), Path.of(args[2]));
    }

    /** Validates the resolved graph and writes deterministic catalogs. */
    public static void generate(Path graph, Path sharedCatalog, Path output) throws IOException {
        Files.createDirectories(output);
        Path ids = output.resolve("platform-isolated-artifacts-v1.txt");
        Path versions = output.resolve("platform-isolated-versions-v1.txt");
        Files.deleteIfExists(ids);
        Files.deleteIfExists(versions);
        boolean complete = false;
        try {
            writeCatalogs(graph, sharedCatalog, output, ids, versions);
            complete = true;
        } finally {
            if (!complete) {
                Files.deleteIfExists(ids);
                Files.deleteIfExists(versions);
            }
        }
    }

    private static void writeCatalogs(Path graph, Path sharedCatalog, Path output,
                                      Path ids, Path versions) throws IOException {
        Set<String> contracts = readContracts(sharedCatalog);
        Map<String, String> artifacts = readArtifacts(graph, contracts);
        if (artifacts.isEmpty()) throw new IllegalArgumentException("Empty private runtime catalog");
        Path idsTemp = Files.createTempFile(output, "isolated-ids-", ".tmp");
        Path versionsTemp = null;
        try {
            versionsTemp = Files.createTempFile(output, "isolated-versions-", ".tmp");
            Files.writeString(idsTemp, "version=1\n" + String.join("\n", artifacts.keySet()) + "\n");
            Files.writeString(versionsTemp, "version=1\n" + String.join("\n", artifacts.entrySet().stream()
                    .map(e -> e.getKey() + ":" + e.getValue()).toList()) + "\n");
            move(idsTemp, ids);
            move(versionsTemp, versions);
        } finally {
            Files.deleteIfExists(idsTemp);
            if (versionsTemp != null) Files.deleteIfExists(versionsTemp);
        }
    }

    private static Set<String> readContracts(Path sharedCatalog) throws IOException {
        var shared = Files.readAllLines(sharedCatalog);
        if (shared.isEmpty() || !shared.getFirst().equals("version=1")) {
            throw new IllegalArgumentException("Invalid shared catalog");
        }
        var contracts = new HashSet<String>();
        for (String contract : shared.subList(1, shared.size())) {
            if (!contract.matches("[A-Za-z0-9_.-]+:[A-Za-z0-9_.-]+") || !contracts.add(contract)) {
                throw new IllegalArgumentException("Invalid or duplicate shared contract: " + contract);
            }
        }
        if (contracts.isEmpty()) throw new IllegalArgumentException("Empty shared catalog");
        return contracts;
    }

    private static Map<String, String> readArtifacts(Path graph, Set<String> contracts) throws IOException {
        var artifacts = new TreeMap<String, String>();
        var pattern = Pattern.compile("^\\s*([\\w.-]+):([\\w.-]+):jar:([\\w.+-]+):(compile|runtime)(?:\\s|$|\\x1b).*");
        for (String line : Files.readAllLines(graph)) {
            if (!line.isBlank() && !line.trim().equals("The following files have been resolved:")) {
                addArtifact(line, pattern, contracts, artifacts);
            }
        }
        return artifacts;
    }

    private static void addArtifact(String line, Pattern pattern, Set<String> contracts,
                                    Map<String, String> artifacts) {
        var matcher = pattern.matcher(line);
        if (!matcher.matches()) throw new IllegalArgumentException("Invalid resolved artifact: " + line);
        String ga = matcher.group(1) + ":" + matcher.group(2);
        if (!contracts.contains(ga) && artifacts.putIfAbsent(ga, matcher.group(3)) != null) {
            throw new IllegalArgumentException("Duplicate or conflicting resolved artifact: " + ga);
        }
    }

    private static void move(Path source, Path target) throws IOException {
        try {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException unsupported) {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
