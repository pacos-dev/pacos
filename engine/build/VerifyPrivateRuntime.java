package org.pacos.core;

import org.pacos.config.packaging.PlatformIsolatedCatalog;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.jar.JarFile;

/** Verifies that every cataloged private library is present in the packaged engine. */
public final class VerifyPrivateRuntime {
    private static final String BOOT_LIB = "BOOT-INF/lib/";
    private VerifyPrivateRuntime() { }

    public static void main(String[] args) throws Exception {
        verify(Path.of(args[0]), Path.of(args[1]));
    }

    /** Checks GA/GAV catalogs, archive versions, ambiguity, and optional Maven metadata. */
    public static void verify(Path enginePath, Path source) throws IOException {
        var ids = PlatformIsolatedCatalog.parseIds(readCatalog(source, "platform-isolated-artifacts-v1.txt"));
        var versions = PlatformIsolatedCatalog.parseVersions(
                readCatalog(source, "platform-isolated-versions-v1.txt"), ids);
        var owned = new HashSet<String>();
        try (var engine = new JarFile(enginePath.toFile())) {
            for (var coordinate : versions.entrySet()) {
                String id = coordinate.getKey();
                String version = coordinate.getValue();
                List<String> matches = engine.stream().map(entry -> entry.getName())
                        .filter(name -> name.startsWith(BOOT_LIB)
                                && PlatformIsolatedCatalog.matchesArchiveName(id, name.substring(BOOT_LIB.length())))
                        .toList();
                if (matches.size() != 1)
                    throw new IOException("Expected one engine runtime archive for " + id + ", found " + matches);
                String expected = BOOT_LIB + PlatformIsolatedCatalog.archiveName(id, version);
                if (!expected.equals(matches.getFirst()))
                    throw new IOException("Engine runtime version mismatch for " + id + ": " + matches.getFirst());
                if (!owned.add(expected))
                    throw new IOException("Ambiguous engine runtime archive ownership: " + expected);
                try (var input = engine.getInputStream(engine.getJarEntry(expected))) {
                    PlatformIsolatedCatalog.validateArchiveMetadata(id, version, input);
                }
            }
        }
        System.out.println("Verified engine private runtime artifacts: " + versions.size());
    }

    private static List<String> readCatalog(Path source, String name) throws IOException {
        String location = "META-INF/pacos/" + name;
        if (Files.isDirectory(source)) return Files.readAllLines(source.resolve(location));
        try (var config = new JarFile(source.toFile())) {
            var entry = config.getJarEntry(location);
            if (entry == null) throw new IOException("Missing " + location + " in " + source);
            try (var input = config.getInputStream(entry)) {
                return new String(input.readAllBytes(), StandardCharsets.UTF_8).lines().toList();
            }
        }
    }
}
