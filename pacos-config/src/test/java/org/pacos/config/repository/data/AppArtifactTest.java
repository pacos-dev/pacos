package org.pacos.config.repository.data;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AppArtifactTest {

    @TempDir
    private Path temp;

    @Test
    void whenGetJarFileNameThenReturnPathWithExtension() {
        AppArtifact artifact = new AppArtifact("group", "name", "version");

        assertEquals("name-version.jar", artifact.getJarFileName());
    }

    @Test
    void whenGetPomFileNameThenReturnPathWithExtension() {
        AppArtifact artifact = new AppArtifact("group", "name", "version");

        assertEquals("name-version.pom", artifact.getPomFileName());
    }

    @Test
    void whenGetDirPathThenReturnPathWithoutFileName() {
        AppArtifact artifact = new AppArtifact("group", "name", "version");
        String dirPath = "group" + File.separator + "name" + File.separator + "version";

        assertEquals(dirPath, artifact.getDirPath());
    }

    @Test
    void whenGetFilePathThenReturnJarLocalisation() {
        AppArtifact artifact = new AppArtifact("group", "name", "version");
        String dirPath = "group" + File.separator + "name" + File.separator + "version";

        assertEquals(dirPath + File.separator + artifact.getJarFileName(), artifact.getJarPath());
    }

    @Test
    void whenGetJarPathThenRejectPathSeparatorsInGroupId() {
        AppArtifact artifact = new AppArtifact("org.pacos/../../outside", "name", "1.0");

        assertThrows(IllegalArgumentException.class, artifact::getJarPath);
    }

    @Test
    void whenGetJarPathThenRejectPathTraversalInArtifactName() {
        AppArtifact artifact = new AppArtifact("org.pacos", "../outside", "1.0");

        assertThrows(IllegalArgumentException.class, artifact::getJarPath);
    }

    @Test
    void whenGetJarPathThenRejectPathTraversalInVersion() {
        AppArtifact artifact = new AppArtifact("org.pacos", "name", "../outside");

        assertThrows(IllegalArgumentException.class, artifact::getJarPath);
    }

    @Test
    void whenGetFileNameThenRejectPathSeparatorInExtension() {
        AppArtifact artifact = new AppArtifact("org.pacos", "name", "1.0");

        assertThrows(IllegalArgumentException.class, () -> artifact.getFileName("../outside"));
        assertThrows(IllegalArgumentException.class, () -> artifact.getFileName("..\\outside"));
    }

    @Test
    void whenGetFileNameThenRejectNullOrEmptyExtension() {
        AppArtifact artifact = new AppArtifact("org.pacos", "name", "1.0");

        assertThrows(IllegalArgumentException.class, () -> artifact.getFileName(null));
        assertThrows(IllegalArgumentException.class, () -> artifact.getFileName(""));
    }

    @Test
    void whenGetFileNameThenRejectInvalidArtifactCoordinates() {
        AppArtifact nullGroupId = new AppArtifact(null, "name", "1.0");
        AppArtifact nullArtifactName = new AppArtifact("org.pacos", null, "1.0");
        AppArtifact nullVersion = new AppArtifact("org.pacos", "name", null);
        AppArtifact emptyGroupId = new AppArtifact("", "name", "1.0");
        AppArtifact emptyVersion = new AppArtifact("org.pacos", "name", "");

        assertThrows(IllegalArgumentException.class, () -> nullGroupId.getFileName("jar"));
        assertThrows(IllegalArgumentException.class, () -> nullArtifactName.getFileName("jar"));
        assertThrows(IllegalArgumentException.class, () -> nullVersion.getFileName("jar"));
        assertThrows(IllegalArgumentException.class, () -> emptyGroupId.getFileName("jar"));
        assertThrows(IllegalArgumentException.class, () -> emptyVersion.getFileName("jar"));
    }

    @Test
    void whenToStringThenReturnFormattedValue() {
        AppArtifact artifact = new AppArtifact("group", "name", "version");

        assertEquals("Artifact{groupId='group', artifactName='name', version='version'}", artifact.toString());
    }

    @ParameterizedTest
    @CsvSource({
            "1.2.3, false, false, 1.2.3",
            "1.2.3-SNAPSHOT, true, false, 1.2.3-SNAPSHOT",
            "1.2.3-20261214.141956-2, true, true, 1.2.3-SNAPSHOT",
            ", false, false,"
    })
    void whenClassifyingVersionThenIdentifySnapshotAndBaseVersion(
            String version, boolean snapshot, boolean timestamped, String baseVersion) {
        AppArtifact artifact = new AppArtifact("org.pacos", "name", version);

        assertEquals(snapshot, artifact.isSnapshot());
        assertEquals(timestamped, artifact.isTimestampedSnapshot());
        assertEquals(baseVersion, artifact.baseVersion());
        assertEquals(new AppArtifact("org.pacos", "name", "2.0"), artifact.forVersion("2.0"));
    }

    @Test
    void whenLibraryPathIsMissingThenResolveWithoutCreatingDirectories() throws IOException {
        AppArtifact artifact = new AppArtifact("org.pacos", "name", "1.0");
        Path library = temp.resolve("lib");
        Path expected = library.resolve(Path.of("org", "pacos", "name", "1.0", "name-1.0.jar"));

        assertEquals(expected, artifact.getLocalFile(library, "jar", false));
        assertFalse(Files.exists(library));
        assertThrows(IOException.class, () -> artifact.getLocalFile(library, "jar", true));

        Files.createDirectory(library);
        assertEquals(expected, artifact.getLocalFile(library, "jar", false));
        assertFalse(Files.exists(library.resolve("org")));
    }

    @Test
    void whenPreparingArtifactPathThenCreateParentDirectoriesAndAcceptExistingFile() throws IOException {
        AppArtifact artifact = new AppArtifact("org.pacos", "name", "1.0");
        Path expected = temp.resolve(Path.of("org", "pacos", "name", "1.0", "name-1.0.jar"));

        assertEquals(expected, artifact.getLocalFile(temp, "jar", true));
        assertTrue(Files.isDirectory(expected.getParent()));
        Files.createFile(expected);
        assertEquals(expected, artifact.getLocalFile(temp, "jar", true));
    }

    @Test
    void whenArtifactPathContainsUnexpectedFileTypesThenRejectIt() throws IOException {
        AppArtifact artifact = new AppArtifact("org.pacos", "name", "1.0");
        Path library = Files.createDirectory(temp.resolve("lib"));
        Path group = Files.createFile(library.resolve("org"));

        assertThrows(IOException.class, () -> artifact.getLocalFile(group, "jar", false));
        assertThrows(IOException.class, () -> artifact.getLocalFile(library, "jar", true));

        Files.delete(group);
        Files.createDirectories(library.resolve(Path.of("org", "pacos", "name", "1.0", "name-1.0.jar")));
        assertThrows(IOException.class, () -> artifact.getLocalFile(library, "jar", false));
    }
}
