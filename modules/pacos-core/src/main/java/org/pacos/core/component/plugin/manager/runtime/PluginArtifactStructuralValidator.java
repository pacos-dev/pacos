package org.pacos.core.component.plugin.manager.runtime;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.zip.CRC32;

/** Validates V2 archive structure and owns extracted libraries until the caller closes the result. */
public final class PluginArtifactStructuralValidator {

    private static final String LIBRARY_PREFIX = "META-INF/pacos/lib/";
    private static final int MAX_DESCRIPTOR_BYTES = 64 * 1024;
    private static final int MAX_ARCHIVE_ENTRIES = 100_000;
    private static final long MAX_ARCHIVE_BYTES = 512L * 1024 * 1024;

    private PluginArtifactStructuralValidator() { }

    // PreparedArtifact transfers ownership of the libraries to the runtime, which closes them on shutdown.
    // Class loading and initialization may fail with LinkageError.
    // Cleanup must also run for these failures before the original error is propagated.
    @SuppressWarnings({ "java:S2095", "java:S1181" })
    public static PreparedArtifact prepare(Path archive, Path temporaryRoot) throws IOException {
        PluginClasspathDescriptor descriptor;
        try (JarFile jar = new JarFile(archive.toFile(), true)) {
            JarEntry descriptorEntry = jar.getJarEntry(PluginClasspathDescriptor.ENTRY);
            if (descriptorEntry == null) {
                throw new IOException("Missing " + PluginClasspathDescriptor.ENTRY);
            }
            byte[] json = readLimited(jar.getInputStream(descriptorEntry), MAX_DESCRIPTOR_BYTES);
            descriptor = PluginClasspathDescriptorParser.parse(decodeUtf8(json));
            checkLibraryEntries(jar, descriptor);
            verifyArchive(jar, MAX_ARCHIVE_BYTES);
        } catch (SecurityException failure) {
            throw new IOException("Invalid signature in plugin archive " + archive, failure);
        }
        PluginPrivateLibraries libraries = PluginPrivateLibraries.openV2(archive, temporaryRoot, descriptor);
        try {
            verifyPrivateLibraries(libraries.paths(descriptor));
            return new PreparedArtifact(descriptor, libraries);
        } catch (IOException | RuntimeException | Error failure) {
            try {
                libraries.close();
            } catch (IOException cleanupFailure) {
                failure.addSuppressed(cleanupFailure);
            }
            if (failure instanceof SecurityException) {
                throw new IOException("Invalid signature in private library", failure);
            }
            throw failure;
        }
    }

    // Nested archives are streamed without extraction. Verification enforces a combined size limit
    // of 512 MiB and validates entry names, entry counts, checksums and signatures.
    @SuppressWarnings("java:S5042")
    private static void verifyPrivateLibraries(List<Path> libraries) throws IOException {
        long remaining = MAX_ARCHIVE_BYTES;
        for (Path library : libraries) {
            try (JarFile nested = new JarFile(library.toFile(), true)) {
                if (nested.size() == 0) {
                    throw new IOException("Empty private library: " + library);
                }
                remaining -= verifyArchive(nested, remaining);
            }
        }
    }

    private static void checkLibraryEntries(JarFile jar, PluginClasspathDescriptor descriptor) throws IOException {
        if (descriptor.libraries().size() > PluginPrivateLibraries.MAX_LIBRARIES) {
            throw new IOException("Too many private libraries");
        }
        Set<String> declared = new HashSet<>();
        descriptor.libraries().forEach(library -> declared.add(library.path()));
        Set<String> actual = new HashSet<>();
        for (var iterator = jar.entries(); iterator.hasMoreElements();) {
            JarEntry entry = iterator.nextElement();
            if (entry.getName().startsWith(LIBRARY_PREFIX) && !entry.isDirectory()) {
                actual.add(entry.getName());
            }
        }
        if (!actual.equals(declared)) {
            Set<String> missing = new TreeSet<>(declared);
            missing.removeAll(actual);
            Set<String> extra = new TreeSet<>(actual);
            extra.removeAll(declared);
            throw new IOException("Private libraries differ: missing=" + missing + ", undeclared=" + extra);
        }
    }

    // Archive entries are streamed with a fixed buffer and a cumulative size limit.
    // Verification rejects duplicate names, unsafe paths and excessive entry counts.
    @SuppressWarnings("java:S5042")
    private static long verifyArchive(JarFile jar, long limit) throws IOException {
        Set<String> names = new HashSet<>();
        int count = 0;
        long remaining = limit;
        for (var iterator = jar.entries(); iterator.hasMoreElements();) {
            JarEntry entry = iterator.nextElement();
            validateEntry(jar, entry, ++count, names);
            if (!entry.isDirectory()) {
                remaining = verifyEntryIntegrity(jar, entry, remaining);
            }
        }
        return limit - remaining;
    }

    private static void validateEntry(JarFile jar, JarEntry entry, int count, Set<String> names) throws IOException {
        if (count > MAX_ARCHIVE_ENTRIES || !names.add(entry.getName())) {
            throw new IOException("Too many or duplicate archive entries in " + jar.getName());
        }
        if (unsafePath(entry.getName())) {
            throw new IOException("Unsafe archive path: " + entry.getName());
        }
    }

    private static long verifyEntryIntegrity(JarFile jar, JarEntry entry, long remaining) throws IOException {
        CRC32 crc = new CRC32();
        try (InputStream input = jar.getInputStream(entry)) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = input.read(buffer)) != -1) {
                remaining = consumeArchiveBytes(jar, remaining, read);
                crc.update(buffer, 0, read);
            }
        }
        if (entry.getCrc() >= 0 && crc.getValue() != entry.getCrc()) {
            throw new IOException("CRC mismatch in " + jar.getName() + ": " + entry.getName());
        }
        return remaining;
    }

    private static long consumeArchiveBytes(JarFile jar, long remaining, int read) throws IOException {
        if (read > remaining) {
            throw new IOException("Archive exceeds uncompressed size limit: " + jar.getName());
        }
        return remaining - read;
    }

    private static boolean unsafePath(String name) {
        if (name.isEmpty() || name.startsWith("/") || name.contains("\\")
                || name.contains(":") || name.contains("//") || name.indexOf('\0') >= 0) {
            return true;
        }
        for (String segment : name.split("/")) {
            if (segment.equals(".") || segment.equals("..")) {
                return true;
            }
        }
        return false;
    }

    private static byte[] readLimited(InputStream input, int limit) throws IOException {
        try (input; ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = input.read(buffer)) != -1) {
                if (read > limit - output.size()) {
                    throw new IOException("Plugin classpath descriptor exceeds size limit");
                }
                output.write(buffer, 0, read);
            }
            return output.toByteArray();
        }
    }

    private static String decodeUtf8(byte[] bytes) throws IOException {
        try {
            String decoded = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes)).toString();
            if (decoded.indexOf('\0') >= 0 || decoded.startsWith("\uFEFF")) {
                throw new IOException("Plugin classpath descriptor must be UTF-8 JSON without BOM");
            }
            return decoded;
        } catch (CharacterCodingException failure) {
            throw new IOException("Plugin classpath descriptor must be UTF-8", failure);
        }
    }

    public static final class PreparedArtifact implements AutoCloseable {
        private final PluginClasspathDescriptor descriptor;
        private final PluginPrivateLibraries libraries;

        private PreparedArtifact(PluginClasspathDescriptor descriptor, PluginPrivateLibraries libraries) {
            this.descriptor = descriptor;
            this.libraries = libraries;
        }

        public PluginClasspathDescriptor descriptor() {
            return descriptor;
        }

        public List<Path> privateLibraries() {
            return libraries.paths(descriptor);
        }

        @Override
        public void close() throws IOException {
            libraries.close();
        }
    }
}
