package org.pacos.config.repository.data;

import java.io.File;
import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.regex.Pattern;

public record AppArtifact(

        String groupId,

        String artifactName,

        String version) {

    private static final Pattern GROUP_ID = Pattern.compile("[A-Za-z0-9_-]++(?:\\.[A-Za-z0-9_-]++)*+");
    private static final Pattern ARTIFACT_NAME = Pattern.compile("[A-Za-z0-9][A-Za-z0-9_.-]*");
    private static final Pattern VERSION_PATTERN = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._+-]*+");
    private static final Pattern EXTENSION = Pattern.compile("[A-Za-z0-9][A-Za-z0-9.-]*");

    public String getJarFileName() {
        return getFileName("jar");
    }

    public String getPomFileName() {
        return getFileName("pom");
    }

    public String getFileName(String extension) {
        validateCoordinates();
        if (extension == null || !EXTENSION.matcher(extension).matches()) {
            throw new IllegalArgumentException("Invalid artifact file extension");
        }
        return artifactName + "-" + version + "." + extension;
    }

    public String getJarPath() {
        return buildPath(getDirPath(), getJarFileName());
    }

    public String getDirPath() {
        validateCoordinates();
        String groupPart = groupId.replace(".", File.separator);
        return buildPath(groupPart, artifactName, version);
    }

    /** Resolves a library entry without accepting links or special files below the library root. */
    public Path getLocalFile(Path libraryRoot, String extension, boolean createDirectories) throws IOException {
        libraryRoot = libraryRoot.toAbsolutePath().normalize();
        Path directory = Path.of(getDirPath());
        String fileName = getFileName(extension);
        if (!Files.isDirectory(libraryRoot, LinkOption.NOFOLLOW_LINKS)) {
            if (!createDirectories && Files.notExists(libraryRoot, LinkOption.NOFOLLOW_LINKS)) {
                return libraryRoot.resolve(directory).resolve(fileName);
            }
            throw new IOException("Invalid library directory: " + libraryRoot);
        }
        Path current = libraryRoot;
        for (Path component : directory) {
            current = current.resolve(component).normalize();
            if (!current.startsWith(libraryRoot) || current.equals(libraryRoot)) {
                throw new IOException("Artifact directory escapes library root");
            }
            createDirIfNeeded(createDirectories, current);
            Path resolvedLibraryRoot = resolveDirectory(libraryRoot, createDirectories, current, directory, fileName);
            if (resolvedLibraryRoot != null) {
                return resolvedLibraryRoot;
            }
        }
        Path file = current.resolve(fileName).normalize();
        if (!file.startsWith(libraryRoot) || !current.equals(file.getParent())) {
            throw new IOException("Artifact file escapes library directory");
        }
        try {
            if (!Files.readAttributes(file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS).isRegularFile()) {
                throw new IOException("Invalid artifact file: " + file);
            }
        } catch (NoSuchFileException missing) {
            return file;
        }
        return file;
    }

    private static Path resolveDirectory(Path libraryRoot, boolean createDirectories, Path current, Path directory, String fileName) throws IOException {
        try {
            if (!Files.readAttributes(current, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS).isDirectory()) {
                throw new IOException("Invalid artifact directory: " + current);
            }
        } catch (NoSuchFileException missing) {
            if (createDirectories) {
                throw missing;
            }
            return libraryRoot.resolve(directory).resolve(fileName);
        }
        return null;
    }

    private static void createDirIfNeeded(boolean createDirectories, Path current) throws IOException {
        if (createDirectories) {
            try {
                Files.createDirectory(current);
            } catch (FileAlreadyExistsException existing) {
                // Validate the existing entry below, including links.
            }
        }
    }

    private void validateCoordinates() {
        if (groupId == null || !GROUP_ID.matcher(groupId).matches()
                || artifactName == null || !ARTIFACT_NAME.matcher(artifactName).matches()
                || version == null || !VERSION_PATTERN.matcher(version).matches()) {
            throw new IllegalArgumentException("Invalid Maven artifact coordinates; unsafe path components are not allowed");
        }
    }

    private String buildPath(String... args) {
        StringBuilder builder = new StringBuilder();
        for (String val : args) {
            builder.append(val);
            builder.append(File.separator);
        }
        builder.deleteCharAt(builder.length() - 1);
        return builder.toString();
    }

    /** Identifies an unresolved or timestamped Maven snapshot. */
    public boolean isSnapshot() {
        return version != null && (version.endsWith("-SNAPSHOT") || isTimestampedSnapshot());
    }

    public boolean isTimestampedSnapshot() {
        return version != null && version.matches("[A-Za-z0-9][A-Za-z0-9._+-]*-\\d{8}\\.\\d{6}-\\d+");
    }

    public String baseVersion() {
        return isTimestampedSnapshot() ? version.replaceFirst("-\\d{8}\\.\\d{6}-\\d+$", "-SNAPSHOT") : version;
    }

    public AppArtifact forVersion(String newVersion) {
        return new AppArtifact(groupId, artifactName, newVersion);
    }

    @Override
    public String toString() {
        return "Artifact{" +
                "groupId='" + groupId + '\'' +
                ", artifactName='" + artifactName + '\'' +
                ", version='" + version + '\'' +
                '}';
    }
}
