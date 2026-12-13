package org.pacos.core.system.service;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.List;

import org.config.ProxyMock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.mockito.MockedStatic;
import org.pacos.config.repository.DependencyResolverException;
import org.pacos.config.repository.PomDependencyResolver;
import org.pacos.config.repository.data.AppArtifact;
import org.pacos.config.repository.data.ModuleConfiguration;
import org.pacos.core.component.plugin.proxy.PluginProxy;
import org.pacos.core.component.registry.proxy.RegistryProxy;
import org.pacos.core.component.registry.service.RegistryName;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class SystemUpdateServiceTest {

    private static final String INSTALLED_VERSION = "1.0";
    private static final String NEW_VERSION = "1.0.1";
    private static final ModuleConfiguration UPDATE = new ModuleConfiguration(
            NEW_VERSION, List.of(new AppArtifact("org.pacos", "pacos-core", NEW_VERSION)));

    private RegistryProxy registryProxy;
    private SystemUpdateService systemUpdateService;
    private PluginProxy pluginProxy;
    private DataSource dataSource;

    @BeforeEach
    void setUp() {
        pluginProxy = ProxyMock.pluginProxyMock();
        registryProxy = pluginProxy.getRegistryProxy();
        dataSource = mock(DataSource.class);
        systemUpdateService = new SystemUpdateService(pluginProxy, dataSource);
        when(registryProxy.readRegistryOrDefault(RegistryName.SYSTEM_VERSION, INSTALLED_VERSION))
                .thenReturn(INSTALLED_VERSION);
    }

    @Test
    void whenUpdateSystemThenDisableOldPluginsAndCommitModuleConfiguration() throws SQLException {
        Connection connection = mock(Connection.class);
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.prepareStatement(anyString())).thenAnswer(invocation -> mock(PreparedStatement.class));

        try (MockedStatic<PomDependencyResolver> resolver = mockStatic(PomDependencyResolver.class)) {
            assertTrue(systemUpdateService.updateSystem(UPDATE).isToUpdate());

            resolver.verify(() -> PomDependencyResolver.resolve(UPDATE.modules()));
        }
        verify(registryProxy).saveRegistry(RegistryName.AVAILABLE_SYSTEM_VERSION, NEW_VERSION);
        verify(registryProxy).saveRegistry(RegistryName.SYSTEM_VERSION, NEW_VERSION);
        verify(pluginProxy.getPluginService()).disablePluginWithDifferentMajorVersion(new SemanticVersion(NEW_VERSION));
        verify(connection).commit();
    }

    @Test
    void whenUpdateSystemWithInstalledVersionThenKeepCurrentConfiguration() {
        ModuleConfiguration installed = new ModuleConfiguration(INSTALLED_VERSION, List.of());

        assertFalse(systemUpdateService.updateSystem(installed).isToUpdate());

        verify(registryProxy).readRegistryOrDefault(RegistryName.SYSTEM_VERSION, INSTALLED_VERSION);
        verifyNoMoreInteractions(registryProxy);
        verifyNoInteractions(dataSource, pluginProxy.getPluginService());
    }

    @Test
    void whenDependencyResolutionFailsThenKeepCurrentConfiguration() {
        var failure = new DependencyResolverException("Artifact not found");

        try (MockedStatic<PomDependencyResolver> resolver = mockStatic(PomDependencyResolver.class)) {
            resolver.when(() -> PomDependencyResolver.resolve(UPDATE.modules())).thenThrow(failure);

            assertSame(failure, assertThrows(DependencyResolverException.class,
                    () -> systemUpdateService.updateSystem(UPDATE)));
        }
        InOrder calls = inOrder(registryProxy);
        calls.verify(registryProxy).readRegistryOrDefault(RegistryName.SYSTEM_VERSION, INSTALLED_VERSION);
        calls.verify(registryProxy).saveRegistry(RegistryName.AVAILABLE_SYSTEM_VERSION, NEW_VERSION);
        verifyNoMoreInteractions(registryProxy);
        verifyNoInteractions(dataSource, pluginProxy.getPluginService());
    }
}
