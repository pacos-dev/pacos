package org.pacos.core.system.service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.pacos.config.repository.data.AppArtifact;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ArtifactCleanupServiceTest {

    @TempDir
    Path root;

    private final ArtifactCleanupService service = new ArtifactCleanupService();
    private final AppArtifact active = new AppArtifact("org.pacos", "engine", "3.9.0");

    @Test
    void whenInventoryContainsOldAndNewVersionsThenSelectInactiveArchives() throws IOException {
        var old = active.forVersion("3.8.0");
        var archive = write(old);
        write(active);
        write(active.forVersion("4.0.0"));
        write(new AppArtifact("other", "unknown", "1.0"));
        var result = service.inventory(root, Set.of(active));
        assertEquals(2, result.size());
        assertEquals(archive, result.getFirst().path());
        assertEquals(3, result.getFirst().bytes());
    }

    @Test
    void whenOldVersionIsProtectedThenExcludeIt() throws IOException {
        var old = active.forVersion("3.8.0");
        write(old);
        assertTrue(service.inventory(root, Set.of(active, old)).isEmpty());
    }

    @Test
    void whenArchiveIsSymbolicLinkThenExcludeIt() throws IOException {
        var old = active.forVersion("3.8.0");
        var target = write(active);
        Files.createSymbolicLink(old.getLocalFile(root, "jar", true), target);
        assertTrue(service.inventory(root, Set.of(active)).isEmpty());
    }

    @Test
    void whenTimestampedSnapshotIsOlderThenSelectIt() throws IOException {
        var newest = active.forVersion("3.9.0-20261221.120000-2");
        var older = newest.forVersion("3.9.0-20261221.120000-1");
        write(older);
        assertEquals(older, service.inventory(root, Set.of(newest)).getFirst().artifact());
    }

    @Test
    void whenCleanThenDeleteOnlyApprovedObsoleteArchive() throws IOException {
        var old = write(active.forVersion("3.8.0"));
        var current = write(active);
        var approved = service.inventory(root, Set.of(active));
        var later = write(active.forVersion("3.7.0"));
        assertEquals(3, service.clean(root, Set.of(active), approved));
        assertTrue(Files.notExists(old));
        assertTrue(Files.exists(current));
        assertTrue(Files.exists(later));
        assertEquals(0, service.clean(root, Set.of(active), approved));
    }

    @Test
    void whenApprovedArtifactBecomesProtectedThenKeepArchive() throws IOException {
        var old = active.forVersion("3.8.0");
        var archive = write(old);
        var approved = service.inventory(root, Set.of(active));
        assertEquals(0, service.clean(root, Set.of(active, old), approved));
        assertTrue(Files.exists(archive));
    }

    @Test
    void whenScanContainsUninstalledPluginAndUnknownFileThenReportSeparately() throws IOException {
        var orphan = write(new AppArtifact("org.pacos.plugin", "removed", "1.0"));
        Files.write(root.resolve("unknown.jar"), new byte[5]);
        var scan = service.scan(root, Set.of(active));
        assertEquals(1, scan.candidates().size());
        assertEquals(orphan, scan.candidates().getFirst().path());
        assertEquals(1, scan.unknownCount());
        assertEquals(5, scan.unknownBytes());
        assertEquals(8, scan.totalBytes());
    }

    @Test
    void whenLogicalSnapshotIsProtectedThenKeepTimestampedVersions() throws IOException {
        var logical = active.forVersion("3.9.0-SNAPSHOT");
        write(logical.forVersion("3.9.0-20261221.120000-1"));
        assertTrue(service.inventory(root, Set.of(logical)).isEmpty());
    }

    private Path write(AppArtifact artifact) throws IOException {
        return Files.write(artifact.getLocalFile(root, "jar", true), new byte[]{1, 2, 3});
    }
}
