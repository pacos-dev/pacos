package org.pacos.core.component.plugin.service;

import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.pacos.config.repository.PomDependencyResolver;
import org.pacos.config.repository.RepositoryClient;
import org.pacos.config.repository.data.AppRepository;
import org.pacos.config.repository.info.Plugin;
import org.pacos.core.component.plugin.dto.PluginDTO;
import org.pacos.core.component.plugin.service.data.PluginsToUpdate;
import org.pacos.core.component.registry.service.RegistryName;
import org.pacos.core.component.registry.service.RegistryService;
import org.pacos.core.component.repository.domain.PluginRepository;
import org.pacos.core.component.repository.service.PluginRepositoryService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PluginVersionCheckerTest {

    private PluginVersionChecker pluginVersionChecker;

    private PluginService pluginService;
    private RegistryService registryService;
    private PluginRepositoryService pluginRepositoryService;

    @BeforeEach
    void setUp() {
        this.pluginService = Mockito.mock(PluginService.class);
        this.registryService = Mockito.mock(RegistryService.class);
        this.pluginRepositoryService = Mockito.mock(PluginRepositoryService.class);
        configureRepositories(AppRepository.pluginRepo());
        this.pluginVersionChecker = new PluginVersionChecker(pluginService, registryService, pluginRepositoryService);
    }

    private void configureRepositories(AppRepository... repositories) {
        var configured = new java.util.ArrayList<PluginRepository>();
        for (var repository : repositories) {
            var entity = new PluginRepository(repository.id(), repository.url());
            configured.add(entity);
            when(pluginRepositoryService.toAppRepository(entity)).thenReturn(repository);
        }
        when(pluginRepositoryService.findAll()).thenReturn(configured);
    }

    @Test
    void whenCheckIfPluginToUpdateButAnyPluginInstalledThenReturnEmptyResult() {
        //given
        when(pluginService.findEnabledPlugin()).thenReturn(Collections.emptyList());
        //when
        PluginsToUpdate pluginsToUpdate = pluginVersionChecker.checkPluginsToUpdate();
        //then
        assertTrue(pluginsToUpdate.plugins().isEmpty());
    }

    @Test
    void whenNoPluginToUpdateThenUpdateRegistryValue() {
        //given
        when(pluginService.findEnabledPlugin()).thenReturn(Collections.emptyList());
        //when
        pluginVersionChecker.checkPluginsToUpdate();
        //then
        verify(registryService).saveRegistryImmediately(RegistryName.AVAILABLE_PLUGINS_COUNT_TO_UPDATE, 0);
    }

    @Test
    void whenCheckPluginsToUpdateThenUseSourceRepository() {
        PluginDTO installed = new PluginDTO(new Plugin("org.pacos", "test", "", "1.0", "", ""));
        AppRepository selectedRepository = new AppRepository("partner", "https://repo.example.com/maven");
        when(pluginService.findEnabledPlugin()).thenReturn(List.of(installed));
        configureRepositories(selectedRepository);
        installed.setRepoUrl(selectedRepository.url());

        try (MockedStatic<RepositoryClient> repositoryClient = mockStatic(RepositoryClient.class)) {
            repositoryClient.when(() -> RepositoryClient.loadPluginList(selectedRepository)).thenReturn(List.of());

            PluginsToUpdate result = pluginVersionChecker.checkPluginsToUpdate();

            assertTrue(result.plugins().isEmpty());
            assertEquals(selectedRepository, result.repositories().get(selectedRepository.url()));
            repositoryClient.verify(() -> RepositoryClient.loadPluginList(selectedRepository));
        }
    }

    @Test
    void whenCheckSnapshotPluginUpdatesThenCompareResolvedBuilds() {
        var listed = new Plugin("org.pacos", "test", "", "3.2-SNAPSHOT", "", "");
        var artifact = listed.toAppArtifact();
        var installedBuild = artifact.forVersion("3.2-20261217.123123-4");
        var newBuild = artifact.forVersion("3.2-20261217.123123-5");
        var installed = new PluginDTO(listed).forInstalledVersion(installedBuild.version());
        var repository = new AppRepository("snapshots", "https://repo.example.com/snapshots");
        when(pluginService.findEnabledPlugin()).thenReturn(List.of(installed));
        configureRepositories(repository);
        installed.setRepoUrl(repository.url());
        try (var catalog = mockStatic(RepositoryClient.class);
             var resolver = mockStatic(PomDependencyResolver.class)) {
            catalog.when(() -> RepositoryClient.loadPluginList(repository)).thenReturn(List.of(listed));
            resolver.when(() -> PomDependencyResolver.resolveSnapshotVersion(artifact, repository, "jar"))
                    .thenReturn(installedBuild, newBuild);

            assertTrue(pluginVersionChecker.checkPluginsToUpdate().plugins().isEmpty());
            assertEquals(newBuild, pluginVersionChecker.checkPluginsToUpdate().plugins().getFirst().toArtifact());
        }
    }

    @Test
    void whenCheckUpdatesWithMultipleInstalledVersionsThenCompareAgainstNewest() {
        var listed = new Plugin("org.pacos", "test", "", "3.2-SNAPSHOT", "", "");
        var artifact = listed.toAppArtifact();
        var older = new PluginDTO(listed).forInstalledVersion("3.2-20261217.123123-4");
        var newer = new PluginDTO(listed).forInstalledVersion("3.2-20261217.123123-6");
        var repository = AppRepository.pluginRepo();
        older.setRepoUrl(repository.url());
        newer.setRepoUrl(repository.url());
        when(pluginService.findEnabledPlugin()).thenReturn(List.of(older, newer));
        try (var catalog = mockStatic(RepositoryClient.class);
             var resolver = mockStatic(PomDependencyResolver.class)) {
            catalog.when(() -> RepositoryClient.loadPluginList(repository)).thenReturn(List.of(listed));
            resolver.when(() -> PomDependencyResolver.resolveSnapshotVersion(artifact, repository, "jar"))
                    .thenReturn(artifact.forVersion("3.2-20261217.123123-5"));
            assertTrue(pluginVersionChecker.checkPluginsToUpdate().plugins().isEmpty());
        }
    }

    @Test
    void whenCheckPluginsWithFailedRepositoryThenReturnUpdatesFromHealthySource() {
        var bad = new AppRepository("bad", "https://bad.example/repo");
        var good = new AppRepository("good", "https://good.example/repo");
        configureRepositories(bad, good);
        var first = new PluginDTO(new Plugin("org.pacos", "first", "", "1.0", "", ""));
        first.setRepoUrl(bad.url());
        var second = new PluginDTO(new Plugin("org.pacos", "second", "", "1.0", "", ""));
        second.setRepoUrl(good.url());
        when(pluginService.findEnabledPlugin()).thenReturn(List.of(first, second));
        try (var catalog = mockStatic(RepositoryClient.class)) {
            catalog.when(() -> RepositoryClient.loadPluginList(bad)).thenThrow(new IllegalStateException("Unavailable"));
            catalog.when(() -> RepositoryClient.loadPluginList(good)).thenReturn(List.of(
                    new Plugin("org.pacos", "first", "", "2.0", "", ""),
                    new Plugin("org.pacos", "second", "", "2.0", "", "")));
            var result = pluginVersionChecker.checkPluginsToUpdate();
            assertEquals(1, result.plugins().size());
            assertEquals("second", result.plugins().getFirst().getArtifactName());
            assertEquals(good, result.repositoryFor(result.plugins().getFirst()));
        }
    }

    @Test
    void whenCheckManualPluginThenNeverQueryRepository() {
        var installed = new PluginDTO(new Plugin("org.pacos", "manual", "", "1.0", "", ""));
        when(pluginService.findEnabledPlugin()).thenReturn(List.of(installed));
        try (var catalog = mockStatic(RepositoryClient.class)) {
            assertTrue(pluginVersionChecker.checkPluginsToUpdate().plugins().isEmpty());
            catalog.verifyNoInteractions();
        }
    }

    @Test
    void whenCheckPluginWithRemovedSourceThenNeverUseOtherRepository() {
        var installed = new PluginDTO(new Plugin("org.pacos", "external", "", "1.0", "", ""));
        installed.setRepoUrl("https://removed.example/repo");
        when(pluginService.findEnabledPlugin()).thenReturn(List.of(installed));
        try (var catalog = mockStatic(RepositoryClient.class)) {
            assertTrue(pluginVersionChecker.checkPluginsToUpdate().plugins().isEmpty());
            catalog.verifyNoInteractions();
        }
    }

    @ParameterizedTest
    @CsvSource({
            "1.1, 1",
            "2.0, 1",
            "1.0, 0"
    })
    void whenMarketVersionComparedThenExpectedUpdateCountIsReturned(String marketVersion, int expectedUpdateCount) {
        PluginDTO installed = new PluginDTO(new Plugin("org.pacos", "test", "", "1.0", "", ""));
        installed.setRepoUrl(AppRepository.pluginRepo().url());
        Plugin inMarket = new Plugin("org.pacos", "test", "", marketVersion, "", "");
        when(pluginService.findEnabledPlugin()).thenReturn(List.of(installed));

        try (MockedStatic<RepositoryClient> repositoryClientMock = mockStatic(RepositoryClient.class)) {
            repositoryClientMock.when(() -> RepositoryClient.loadPluginList(any())).thenReturn(List.of(inMarket));
            PluginsToUpdate pluginsToUpdate = pluginVersionChecker.checkPluginsToUpdate();
            assertEquals(expectedUpdateCount, pluginsToUpdate.plugins().size());
        }

        verify(registryService).saveRegistryImmediately(
                RegistryName.AVAILABLE_PLUGINS_COUNT_TO_UPDATE, expectedUpdateCount);
    }
}