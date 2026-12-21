package org.pacos.core.component.plugin.service;

import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;
import org.pacos.base.exception.PacosException;
import org.pacos.config.property.WorkingDir;
import org.pacos.core.component.plugin.domain.AppPlugin;
import org.pacos.core.component.plugin.dto.PluginDTO;
import org.pacos.core.component.plugin.manager.PluginState;
import org.pacos.core.component.plugin.manager.type.PluginStatusEnum;
import org.pacos.core.component.plugin.repository.PacosPluginRepository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PluginServiceTest {

    private PacosPluginRepository repository;
    private PluginService pluginService;
    private PluginState pluginState;

    @TempDir
    Path tempDir;

    @BeforeEach
    void setUp() {
        repository = mock(PacosPluginRepository.class);
        pluginState = new PluginState();
        pluginService = new PluginService(repository, pluginState);
    }

    @Test
    void disablePluginMarksDtoAndEntityDisabled() {
        PluginDTO dto = plugin("1.0");
        AppPlugin entity = new AppPlugin("com.example", "plugin", "1.0");
        when(repository.findByGroupIdAndArtifactNameAndDisabled("com.example", "plugin", false))
                .thenReturn(Optional.of(entity));

        pluginService.disablePlugin(dto);

        assertTrue(dto.isDisabled());
        assertTrue(entity.isDisabled());
        verify(repository).save(entity);
    }

    @Test
    void enablePluginMarksDtoAndEntityEnabled() {
        PluginDTO dto = plugin("1.0");
        dto.setDisabled(true);
        AppPlugin entity = new AppPlugin("com.example", "plugin", "1.0");
        entity.setDisabled(true);
        when(repository.findByGroupIdAndArtifactNameAndDisabled("com.example", "plugin", true))
                .thenReturn(Optional.of(entity));

        pluginService.enablePlugin(dto);

        assertFalse(dto.isDisabled());
        assertFalse(entity.isDisabled());
        verify(repository).save(entity);
    }

    @Test
    void enableOrDisableMissingPluginThrowsPacosException() {
        PluginDTO dto = plugin("1.0");
        when(repository.findByGroupIdAndArtifactNameAndDisabled("com.example", "plugin", true))
                .thenReturn(Optional.empty());

        assertThrows(PacosException.class, () -> pluginService.enablePlugin(dto));
    }

    @Test
    void whenRemovePluginVersionThenDeleteOnlyMatchingArchive() throws Exception {
        PluginDTO dto = plugin("1.0");
        AppPlugin matching = new AppPlugin("com.example", "plugin", "1.0");
        AppPlugin otherVersion = new AppPlugin("com.example", "plugin", "2.0");
        when(repository.findByArtifactNameAndGroupId("plugin", "com.example"))
                .thenReturn(List.of(matching, otherVersion));

        Path jar = tempDir.resolve(dto.toArtifact().getJarPath());
        Path other = tempDir.resolve(plugin("2.0").toArtifact().getJarPath());
        Files.createDirectories(jar.getParent());
        Files.createDirectories(other.getParent());
        Files.writeString(jar, "old archive");
        Files.writeString(other, "other archive");

        try (MockedStatic<WorkingDir> workingDir = mockStatic(WorkingDir.class)) {
            workingDir.when(WorkingDir::getLibPath).thenReturn(tempDir);
            pluginService.removePluginVersion(dto);
        }

        verify(repository).deleteAll(List.of(matching));
        assertFalse(Files.exists(jar));
        assertEquals("other archive", Files.readString(other));
    }

    @Test
    void whenRemovePluginVersionThroughSymbolicLinkThenPreserveTargetAndRegistration() throws Exception {
        PluginDTO dto = plugin("1.0");
        var library = Files.createDirectory(tempDir.resolve("lib"));
        var outside = Files.createDirectory(tempDir.resolve("outside"));
        Path jar = outside.resolve(dto.toArtifact().getJarPath());
        Files.createDirectories(jar.getParent());
        Files.writeString(jar, "other archive");
        Files.createSymbolicLink(library.resolve("com"), outside.resolve("com"));
        try (var workingDir = mockStatic(WorkingDir.class)) {
            workingDir.when(WorkingDir::getLibPath).thenReturn(library);
            assertThrows(UncheckedIOException.class, () -> pluginService.removePluginVersion(dto));
        }
        assertEquals("other archive", Files.readString(jar));
        verify(repository, never()).deleteAll(any());
    }

    @Test
    void removePluginDeletesAllVersionsAndFiles() {
        PluginDTO dto = plugin("1.0");
        AppPlugin v1 = new AppPlugin("com.example", "plugin", "1.0");
        AppPlugin v2 = new AppPlugin("com.example", "plugin", "2.0");
        when(repository.findByArtifactNameAndGroupId("plugin", "com.example")).thenReturn(List.of(v1, v2));

        try (MockedStatic<WorkingDir> workingDir = mockStatic(WorkingDir.class)) {
            workingDir.when(WorkingDir::getLibPath).thenReturn(tempDir);
            pluginService.removePlugin(dto);
        }

        verify(repository).deleteAll(List.of(v1, v2));
    }

    @Test
    void findMethodsMapRepositoryEntitiesToDtos() {
        AppPlugin entity = new AppPlugin("com.example", "plugin", "1.0");
        when(repository.findAll()).thenReturn(List.of(entity));
        when(repository.findAllByDisabled(false)).thenReturn(List.of(entity));
        when(repository.findAllByRemoved(false)).thenReturn(List.of(entity));
        when(repository.findByArtifactNameAndGroupId("plugin", "com.example")).thenReturn(List.of(entity));

        assertEquals(1, pluginService.findAll().size());
        assertEquals(1, pluginService.findEnabledPlugin().size());
        assertEquals(1, pluginService.findNotRemovedPlugin().size());
        assertEquals(1, pluginService.findByArtifactNameAndGroupId("plugin", "com.example").size());
    }

    @Test
    void whenVersionHasRetainedRuntimeThenKeepItsDatabaseEntryAndJar() throws Exception {
        PluginDTO dto = plugin("1.0");
        pluginState.addPlugin(dto);
        pluginState.setState(dto, PluginStatusEnum.STOP_FAILED);
        Path jar = tempDir.resolve(dto.toArtifact().getJarPath());
        Files.createDirectories(jar.getParent());
        Files.writeString(jar, "archive");
        try (var workingDir = mockStatic(WorkingDir.class)) {
            workingDir.when(WorkingDir::getLibPath).thenReturn(tempDir);

            assertThrows(IllegalStateException.class, () -> pluginService.removePluginVersion(dto));

            assertTrue(Files.exists(jar));
            verify(repository, never()).deleteAll(any());
        }
    }

    @Test
    void whenRemovingAllVersionsAndOneIsRetainedThenRejectWholeRemoval() {
        var requested = plugin("1.0");
        var retained = plugin("2.0");
        pluginState.addPlugin(requested);
        pluginState.addPlugin(retained);
        pluginState.setState(retained, PluginStatusEnum.STOP_FAILED);

        assertThrows(IllegalStateException.class, () -> pluginService.removePlugin(requested));

        verify(repository, never()).deleteAll(any());
    }

    private static PluginDTO plugin(String version) {
        PluginDTO dto = new PluginDTO();
        dto.setGroupId("com.example");
        dto.setArtifactName("plugin");
        dto.setVersion(version);
        return dto;
    }
}
