package org.pacos.base.file.archive.zip;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;

import org.pacos.base.file.archive.ArchiveException;
import org.pacos.base.file.archive.ArchiveType;
import org.pacos.base.file.archive.UncompressedNameGenerator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class UnZipArchive {

    private static final Logger LOG = LoggerFactory.getLogger(UnZipArchive.class);
    private static final long DEFAULT_MAX_BYTES = 10L * 1024 * 1024 * 1024;
    private static final int DEFAULT_MAX_ENTRIES = 100_000;

    private UnZipArchive() {
    }

    public static Path uncompress(Path archivePath, Path destinationDir) throws IOException {
        return uncompress(archivePath, destinationDir,
                Long.getLong("pacos.archive.zip.max-uncompressed-bytes", DEFAULT_MAX_BYTES),
                Integer.getInteger("pacos.archive.zip.max-entries", DEFAULT_MAX_ENTRIES));
    }

    // Central-directory count, normalized output paths and actual written bytes are all bounded.
    @SuppressWarnings("java:S5042")
    static Path uncompress(Path archivePath, Path destinationDir, long maxBytes, int maxEntries) throws IOException {
        LOG.debug("Start uncompressing {} to {}", archivePath, destinationDir);
        validate(archivePath, destinationDir);
        if (maxBytes <= 0 || maxEntries <= 0) {
            throw new IllegalArgumentException("ZIP extraction limits must be positive");
        }

        try (ZipFile zip = new ZipFile(archivePath.toFile())) {
            if (zip.size() == 0) {
                throw new ArchiveException("Is not a zip file");
            }
            if (zip.size() > maxEntries) {
                throw new ArchiveException("Archive exceeds entry count limit");
            }

            Path outputPath = UncompressedNameGenerator.generateDirectoryName(archivePath, destinationDir, ArchiveType.ZIP);
            Path outputRoot = outputPath.toAbsolutePath().normalize();
            Files.createDirectory(outputRoot);
            long remaining = maxBytes;

            var entries = zip.entries();
            while (entries.hasMoreElements()) {
                var entry = entries.nextElement();
                Path targetPath = outputRoot.resolve(entry.getName()).normalize();
                if (!targetPath.startsWith(outputRoot)) {
                    throw new ArchiveException("Archive entry escapes destination directory: " + entry.getName());
                }

                if (entry.isDirectory()) {
                    Files.createDirectories(targetPath);
                } else {
                    if (entry.getSize() > remaining) {
                        throw new ArchiveException("Archive exceeds uncompressed size limit");
                    }
                    Files.createDirectories(targetPath.getParent());
                    try (var input = zip.getInputStream(entry)) {
                        remaining -= copyEntry(input, targetPath, remaining);
                    }
                }
            }
            return outputPath;
        } catch (ZipException e) {
            throw new ArchiveException(e);
        }
    }

    private static long copyEntry(InputStream input, Path target, long limit) throws IOException {
        byte[] buffer = new byte[8192];
        long copied = 0;
        try (var output = Files.newOutputStream(target)) {
            int read;
            while ((read = input.read(buffer)) != -1) {
                if (read > limit - copied) {
                    throw new ArchiveException("Archive exceeds uncompressed size limit");
                }
                output.write(buffer, 0, read);
                copied += read;
            }
        }
        return copied;
    }

    private static void validate(Path compressed, Path destinationDir) {
        if (!destinationDir.toFile().isDirectory()) {
            throw new ArchiveException("Destination directory not exists");
        }
        if (!compressed.toFile().isFile()) {
            throw new ArchiveException("Is not a file");
        }
    }
}
