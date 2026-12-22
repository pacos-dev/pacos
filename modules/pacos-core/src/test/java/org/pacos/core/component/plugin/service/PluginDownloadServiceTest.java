package org.pacos.core.component.plugin.service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.pacos.config.property.WorkingDir;
import org.pacos.config.repository.DependencyResolverException;
import org.pacos.config.repository.PomDependencyResolver;
import org.pacos.config.repository.data.AppArtifact;
import org.pacos.config.repository.data.AppRepository;
import org.pacos.config.repository.info.Plugin;
import org.pacos.core.component.plugin.dto.PluginDTO;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;

class PluginDownloadServiceTest {

    @TempDir
    private Path path;
    private AppRepository repository;
    private AppArtifact artifact;
    private Plugin plugin;

    @BeforeEach
    void init() {
        this.artifact = new AppArtifact("org.pacos", "test", "1.0");
        this.plugin = new Plugin("org.pacos", "test", "test", "1.0", "", "");
        this.repository = new AppRepository("id", "https://example.test/repo");
    }

    @Test
    void whenDownloadPluginCalledThenResolveJarFails() {

        PluginDTO pluginDTO = new PluginDTO(plugin);

        try (var workingDir = mockStatic(WorkingDir.class);
             var mockedResolver = mockStatic(PomDependencyResolver.class)) {
            workingDir.when(WorkingDir::getLibPath).thenReturn(path);
            mockedResolver.when(() -> PomDependencyResolver.resolve(artifact, repository, "jar")).thenReturn(false);

            PluginDTO result = PluginDownloadService.downloadPlugin(repository, artifact, pluginDTO);

            assertEquals("Can't resolve jar for plugin " + artifact, result.getErrMsg());
            mockedResolver.verify(() -> PomDependencyResolver.resolve(artifact, repository, "jar"), times(1));
        }
    }

    @Test
    void whenAnyExceptionDuringResolvingJarFileThenSetErrorMsg() {
        PluginDTO pluginDTO = new PluginDTO(plugin);

        try (var workingDir = mockStatic(WorkingDir.class);
             var mockedResolver = mockStatic(PomDependencyResolver.class)) {
            workingDir.when(WorkingDir::getLibPath).thenReturn(path);
            mockedResolver.when(() -> PomDependencyResolver.resolve(artifact, repository, "jar"))
                    .thenThrow(new DependencyResolverException("Resolution failed"));

            PluginDTO resolved = PluginDownloadService.downloadPlugin(repository, artifact, pluginDTO);
            assertEquals("Can't resolve jar for plugin Artifact{groupId='org.pacos', artifactName='test', version='1.0'}", resolved.getErrMsg());
        }
    }

    @Test
    void whenReleaseResolvesThenReturnOriginalPluginWithoutError() {
        PluginDTO pluginDTO = new PluginDTO(plugin);

        try (var workingDir = mockStatic(WorkingDir.class);
             var mockedResolver = mockStatic(PomDependencyResolver.class)) {
            workingDir.when(WorkingDir::getLibPath).thenReturn(path);
            mockedResolver.when(() -> PomDependencyResolver.resolve(artifact, repository, "jar")).thenReturn(true);

            PluginDTO result = PluginDownloadService.downloadPlugin(repository, artifact, pluginDTO);

            assertSame(pluginDTO, result);
            assertNull(result.getErrMsg());
        }
    }

    @Test
    void whenSnapshotResolvesThenReturnPluginWithTimestampedVersion() {
        AppArtifact snapshot = artifact.forVersion("1.0-SNAPSHOT");
        AppArtifact timestampedSnapshot = artifact.forVersion("1.0-20261214.141956-2");
        PluginDTO pluginDTO = new PluginDTO(plugin).forInstalledVersion(snapshot.version());
        pluginDTO.setRepoUrl(repository.url());

        try (var mockedResolver = mockStatic(PomDependencyResolver.class)) {
            mockedResolver.when(() -> PomDependencyResolver.resolveSnapshot(snapshot, repository, "jar"))
                    .thenReturn(timestampedSnapshot);

            PluginDTO result = PluginDownloadService.downloadPlugin(repository, snapshot, pluginDTO);

            assertNotSame(pluginDTO, result);
            assertEquals(timestampedSnapshot, result.toArtifact());
            assertEquals(pluginDTO.getRepoUrl(), result.getRepoUrl());
            assertEquals(snapshot, pluginDTO.toArtifact());
        }
    }

    @Test
    void whenLocalArtifactPathIsInvalidThenReturnErrorWithoutResolving() throws IOException {
        PluginDTO pluginDTO = new PluginDTO(plugin);
        Files.createDirectories(path.resolve(artifact.getJarPath()));

        try (var workingDir = mockStatic(WorkingDir.class);
             var mockedResolver = mockStatic(PomDependencyResolver.class)) {
            workingDir.when(WorkingDir::getLibPath).thenReturn(path);

            PluginDTO result = PluginDownloadService.downloadPlugin(repository, artifact, pluginDTO);

            assertSame(pluginDTO, result);
            assertEquals("Can't resolve jar for plugin " + artifact, result.getErrMsg());
            mockedResolver.verifyNoInteractions();
        }
    }
}
