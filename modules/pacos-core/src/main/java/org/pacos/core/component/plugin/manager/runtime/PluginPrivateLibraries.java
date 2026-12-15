package org.pacos.core.component.plugin.manager.runtime;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.jar.JarFile;

/** Owns the extracted private libraries of one plugin activation. */
final class PluginPrivateLibraries implements AutoCloseable {

    private static final String PREFIX = "META-INF/pacos/lib/";
    private static final int MAX_LIBRARIES = 256;
    private static final long MAX_BYTES = 256L * 1024 * 1024;

    private final Path directory;

    private PluginPrivateLibraries(Path directory) {
        this.directory = directory;
    }

    // Release the activation directory on any initialization failure, including Error; rethrow the original failure.
    @SuppressWarnings("java:S1181")
    static PluginPrivateLibraries open(Path archive, Path temporaryRoot) throws IOException {
        var libraries = new PluginPrivateLibraries(Files.createTempDirectory(temporaryRoot, "pacos-plugin-libs-"));
        try {
            libraries.extract(archive);
            return libraries;
        } catch (IOException | RuntimeException | Error failure) {
            try {
                libraries.close();
            } catch (IOException cleanupFailure) {
                failure.addSuppressed(cleanupFailure);
            }
            throw failure;
        }
    }

    // Entry count, declared and actual extracted bytes are limited; nested archives are only inspected, not expanded.
    @SuppressWarnings("java:S5042")
    private void extract(Path archive) throws IOException {
        try (var jar = new JarFile(archive.toFile())) {
            var entries = jar.stream().filter(entry -> !entry.isDirectory()
                    && entry.getName().startsWith(PREFIX)).limit(MAX_LIBRARIES + 1L).toList();
            if (entries.isEmpty() || entries.size() > MAX_LIBRARIES) {
                throw new IOException("Invalid number of bundled private libraries in " + archive);
            }
            long remaining = MAX_BYTES;
            for (var entry : entries) {
                String name = entry.getName().substring(PREFIX.length());
                if (!name.matches("[A-Za-z0-9][A-Za-z0-9_.+-]*[.]jar") || entry.getSize() < 0
                        || entry.getSize() > remaining) {
                    throw new IOException("Invalid bundled private library: " + name);
                }
                Path library = directory.resolve(name);
                try (var input = jar.getInputStream(entry)) {
                    remaining -= copyLibrary(input, library, remaining);
                }
                try (var nested = new JarFile(library.toFile())) {
                    if (nested.size() == 0) {
                        throw new IOException("Empty private library: " + name);
                    }
                }
            }
        }
    }

    private static long copyLibrary(InputStream input, Path destination, long limit) throws IOException {
        long copied = 0;
        byte[] buffer = new byte[8192];
        try (var output = Files.newOutputStream(destination, StandardOpenOption.CREATE_NEW,
                StandardOpenOption.WRITE)) {
            int read;
            while ((read = input.read(buffer)) != -1) {
                if (read > limit - copied) {
                    throw new IOException("Bundled private libraries exceed extraction limit");
                }
                output.write(buffer, 0, read);
                copied += read;
            }
        }
        return copied;
    }

    List<URL> urls() throws IOException {
        List<URL> result = new ArrayList<>();
        try (var files = Files.list(directory)) {
            for (Path file : files.sorted().toList()) {
                result.add(file.toUri().toURL());
            }
        }
        return List.copyOf(result);
    }

    @Override
    public void close() throws IOException {
        if (Files.notExists(directory)) {
            return;
        }
        try (var files = Files.list(directory)) {
            for (Path file : files.toList()) {
                Files.deleteIfExists(file);
            }
        }
        Files.deleteIfExists(directory);
    }
}
