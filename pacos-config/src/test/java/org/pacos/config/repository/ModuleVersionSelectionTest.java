package org.pacos.config.repository;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.pacos.config.repository.data.AppRepository;
import org.pacos.config.repository.metadata.Versioning;
import org.pacos.config.repository.metadata.Versions;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModuleVersionSelectionTest {

    @Test
    void whenDefaultRepositoryContainsOnlySnapshotsThenRejectImplicitDevelopmentBuild() {
        var repository = new AppRepository("production", AppRepository.DEFAULT_MODULE_REPOSITORY_URL + "/");
        var metadata = metadata("3.8.0-SNAPSHOT", null, "3.8.0-SNAPSHOT");

        boolean allowSnapshots = repository.allowsAutomaticSnapshotSelection();
        assertFalse(allowSnapshots);
        assertThrows(DependencyResolverException.class,
                () -> RepositoryClient.selectLatestVersion(metadata, allowSnapshots));
    }

    @Test
    void whenSnapshotOnlyRepositoryIsSelectedThenChooseNewestMavenBaseVersion() {
        var repository = new AppRepository("development", "https://repo.example/snapshots");
        var metadata = metadata("3.9.0-SNAPSHOT", null,
                "3.10.0-SNAPSHOT", "3.9.0-SNAPSHOT", "3.8.0-SNAPSHOT");

        assertTrue(repository.allowsAutomaticSnapshotSelection());
        assertEquals("3.10.0-SNAPSHOT",
                RepositoryClient.selectLatestVersion(metadata, repository.allowsAutomaticSnapshotSelection()));
    }

    @Test
    void whenMixedRepositoryHasReleaseThenPreferRelease() {
        var metadata = metadata("4.0.0-SNAPSHOT", "3.8.1", "3.8.1", "4.0.0-SNAPSHOT");

        assertEquals("3.8.1", RepositoryClient.selectLatestVersion(metadata, true));
    }

    @Test
    void whenMixedRepositoryHasNoReleaseMarkerThenDoNotInferSnapshotOptIn() {
        var metadata = metadata("4.0.0-SNAPSHOT", null, "3.8.1", "4.0.0-SNAPSHOT");

        assertThrows(DependencyResolverException.class, () -> RepositoryClient.selectLatestVersion(metadata, true));
    }

    @Test
    void whenRepositoryMetadataContainsNoVersionsThenRejectSelection() {
        var metadata = metadata(null, null);

        assertThrows(DependencyResolverException.class, () -> RepositoryClient.selectLatestVersion(metadata, true));
    }

    private Versioning metadata(String latest, String release, String... versions) {
        return new Versioning(latest, release, new Versions(List.of(versions)), null);
    }
}
