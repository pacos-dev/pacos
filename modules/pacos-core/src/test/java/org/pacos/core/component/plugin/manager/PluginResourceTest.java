package org.pacos.core.component.plugin.manager;

import java.nio.file.Path;
import java.util.Optional;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.pacos.base.component.setting.SettingTab;
import org.pacos.base.session.UserSession;
import org.pacos.base.window.config.WindowConfig;
import org.pacos.core.component.plugin.dto.PluginDTO;
import org.pacos.core.component.plugin.manager.data.PluginDataLoader;
import org.pacos.core.component.plugin.manager.data.PluginJar;
import org.pacos.base.listener.PluginListener;
import org.pacos.base.listener.PluginDependencyShutdownPreparation;
import org.pacos.core.component.plugin.manager.runtime.PluginHttpEndpoint;
import org.springframework.context.ApplicationContext;
import org.vaadin.addons.variablefield.provider.VariableProvider;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;

class PluginResourceTest {

    private ApplicationContext coreContext;
    private PluginResource pluginResource;

    @BeforeEach
    void setUp() {
        coreContext = mock(ApplicationContext.class);
        when(coreContext.getBeansOfType(PluginListener.class)).thenReturn(java.util.Collections.emptyMap());
        when(coreContext.getBeansOfType(WindowConfig.class)).thenReturn(java.util.Collections.emptyMap());
        when(coreContext.getBeansOfType(SettingTab.class)).thenReturn(java.util.Collections.emptyMap());
        when(coreContext.getBeansOfType(VariableProvider.class)).thenReturn(java.util.Collections.emptyMap());
        when(coreContext.getBeansOfType(com.vaadin.flow.server.RequestHandler.class)).thenReturn(java.util.Collections.emptyMap());
        pluginResource = new PluginResource(coreContext);
    }

    @Test
    void whenAddPluginThenItIsStored() {
        PluginDTO pluginDTO = mock(PluginDTO.class);
        ApplicationContext pluginContext = mock(ApplicationContext.class);
        PluginJar pluginJar = mock(PluginJar.class);
        when(pluginJar.getLibPath()).thenReturn(Path.of("/"));
        when(pluginContext.getBeansOfType(PluginListener.class)).thenReturn(java.util.Collections.emptyMap());
        when(pluginContext.getBeansOfType(WindowConfig.class)).thenReturn(java.util.Collections.emptyMap());
        when(pluginContext.getBeansOfType(SettingTab.class)).thenReturn(java.util.Collections.emptyMap());
        when(pluginContext.getBeansOfType(VariableProvider.class)).thenReturn(java.util.Collections.emptyMap());
        when(pluginContext.getBeansOfType(com.vaadin.flow.server.RequestHandler.class)).thenReturn(java.util.Collections.emptyMap());

        PluginDataLoader pluginData = pluginResource.add(pluginDTO, pluginContext, pluginJar);

        assertNotNull(pluginData);
        assertEquals(pluginContext, pluginData.context());
        assertEquals(pluginData, pluginResource.get(pluginDTO));
    }

    @Test
    void whenRemoveMissingPluginThenNoExceptionIsThrown() {
        PluginDTO pluginDTO = mock(PluginDTO.class);

        pluginResource.remove(pluginDTO);

        assertNull(pluginResource.get(pluginDTO));
    }

    @Test
    void whenRemovePluginThenItIsNoLongerAvailableAndListenersAreNotified() {
        PluginDTO pluginDTO = mock(PluginDTO.class);
        ApplicationContext pluginContext = mock(ApplicationContext.class);
        PluginJar pluginJar = mock(PluginJar.class);
        PluginListener listener = mock(PluginListener.class);
        when(pluginJar.getLibPath()).thenReturn(Path.of("/"));
        when(coreContext.getBeansOfType(PluginListener.class)).thenReturn(java.util.Map.of("listener", listener));
        when(pluginContext.getBeansOfType(PluginListener.class)).thenReturn(java.util.Collections.emptyMap());
        when(pluginContext.getBeansOfType(WindowConfig.class)).thenReturn(java.util.Collections.emptyMap());
        when(pluginContext.getBeansOfType(SettingTab.class)).thenReturn(java.util.Collections.emptyMap());
        when(pluginContext.getBeansOfType(VariableProvider.class)).thenReturn(java.util.Collections.emptyMap());
        when(pluginContext.getBeansOfType(com.vaadin.flow.server.RequestHandler.class)).thenReturn(java.util.Collections.emptyMap());
        pluginResource = new PluginResource(coreContext);
        pluginResource.add(pluginDTO, pluginContext, pluginJar);

        pluginResource.remove(pluginDTO);

        assertNull(pluginResource.get(pluginDTO));
        verify(listener).pluginRemoved(pluginContext);
    }

    @Test
    void whenRemovePluginAndPluginListenerFailsThenRemovalStillCompletes() {
        PluginDTO pluginDTO = mock(PluginDTO.class);
        ApplicationContext pluginContext = mock(ApplicationContext.class);
        PluginJar pluginJar = mock(PluginJar.class);
        PluginListener listener = mock(PluginListener.class);
        when(pluginJar.getLibPath()).thenReturn(Path.of("/"));
        when(coreContext.getBeansOfType(PluginListener.class)).thenReturn(java.util.Map.of("listener", listener));
        when(pluginContext.getBeansOfType(PluginListener.class)).thenReturn(java.util.Collections.emptyMap());
        when(pluginContext.getBeansOfType(WindowConfig.class)).thenReturn(java.util.Collections.emptyMap());
        when(pluginContext.getBeansOfType(SettingTab.class)).thenReturn(java.util.Collections.emptyMap());
        when(pluginContext.getBeansOfType(VariableProvider.class)).thenReturn(java.util.Collections.emptyMap());
        when(pluginContext.getBeansOfType(com.vaadin.flow.server.RequestHandler.class)).thenReturn(java.util.Collections.emptyMap());
        doThrow(new IllegalStateException()).when(listener).pluginRemoved(pluginContext);
        pluginResource = new PluginResource(coreContext);
        pluginResource.add(pluginDTO, pluginContext, pluginJar);

        pluginResource.remove(pluginDTO);

        assertNull(pluginResource.get(pluginDTO));
        verify(listener).pluginRemoved(pluginContext);
    }


    @Test
    void whenDependencyPreparationFailsThenAttemptOtherConsumersAndPreserveTarget() {
        PluginDTO plugin = mock(PluginDTO.class);
        ApplicationContext target = mock(ApplicationContext.class);
        PluginJar jar = mock(PluginJar.class);
        when(jar.getLibPath()).thenReturn(Path.of("/"));
        var failure = new IllegalStateException("Delegate still executing");
        var first = mock(PluginDependencyShutdownPreparation.class);
        var second = mock(PluginDependencyShutdownPreparation.class);
        var self = mock(PluginDependencyShutdownPreparation.class);
        doThrow(failure).when(first).prepareForDependencyShutdown(target);
        when(coreContext.getBeansOfType(PluginDependencyShutdownPreparation.class))
                .thenReturn(Map.of("a", first, "b", second));
        when(target.getBeansOfType(PluginDependencyShutdownPreparation.class))
                .thenReturn(Map.of("self", self));
        var data = pluginResource.add(plugin, target, jar);

        var thrown = assertThrows(IllegalStateException.class,
                () -> pluginResource.prepareDependentsForShutdown(data));

        assertSame(failure, thrown.getSuppressed()[0].getCause());
        verify(first).prepareForDependencyShutdown(target);
        verify(second).prepareForDependencyShutdown(target);
        verify(self, never()).prepareForDependencyShutdown(target);
        assertSame(data, pluginResource.get(plugin));
    }

    @Test
    void whenShutdownAdmissionIsClosedThenHideRestAndSettingsDiscoveryUntilCancelled() {
        PluginDTO plugin = mock(PluginDTO.class);
        when(plugin.getArtifactName()).thenReturn("test-plugin");
        ApplicationContext context = mock(ApplicationContext.class);
        PluginJar jar = mock(PluginJar.class);
        SettingTab setting = mock(SettingTab.class);
        UserSession session = mock(UserSession.class);
        when(jar.getLibPath()).thenReturn(Path.of("/"));
        when(context.getBeansOfType(SettingTab.class)).thenReturn(Map.of("settings", setting));
        when(setting.shouldBeDisplayed(session)).thenReturn(true);
        var data = pluginResource.add(plugin, context, jar);
        assertTrue(PluginResource.loadAvailableSettingTabs(session).contains(setting));

        data.beginWindowShutdown();

        assertFalse(PluginResource.loadAvailableSettingTabs(session).contains(setting));
        assertTrue(PluginResource.loadHttpEndpointForPluginName("test-plugin").isEmpty());

        data.cancelWindowShutdown();
        assertTrue(PluginResource.loadAvailableSettingTabs(session).contains(setting));
        assertTrue(PluginResource.loadHttpEndpointForPluginName("test-plugin").isPresent());
    }

    @Test
    void whenLoadAvailableSettingTabsThenReturnsSet() {
        UserSession session = mock(UserSession.class);
        Set<SettingTab> settingTabs = PluginResource.loadAvailableSettingTabs(session);
        assertNotNull(settingTabs);
    }

    @Test
    void whenGetAllWindowConfigThenReturnsSet() {
        assertNotNull(PluginResource.getAllWindowConfig());
    }

    @Test
    void whenGetAllVariableProviderThenReturnsSet() {
        assertNotNull(PluginResource.getAllVariableProvider());
    }

    @Test
    void whenLoadRequestMappingForExistingPluginThenReturnsOptional() {
        PluginDTO pluginDTO = mock(PluginDTO.class);
        when(pluginDTO.getArtifactName()).thenReturn("test-plugin");
        ApplicationContext context = mock(ApplicationContext.class);
        PluginJar pluginJar = mock(PluginJar.class);
        when(pluginJar.getLibPath()).thenReturn(Path.of("/"));
        when(context.getBeansOfType(PluginListener.class)).thenReturn(java.util.Collections.emptyMap());
        when(context.getBeansOfType(WindowConfig.class)).thenReturn(java.util.Collections.emptyMap());
        when(context.getBeansOfType(SettingTab.class)).thenReturn(java.util.Collections.emptyMap());
        when(context.getBeansOfType(VariableProvider.class)).thenReturn(java.util.Collections.emptyMap());
        when(context.getBeansOfType(com.vaadin.flow.server.RequestHandler.class)).thenReturn(java.util.Collections.emptyMap());

        pluginResource.add(pluginDTO, context, pluginJar);

        Optional<PluginHttpEndpoint> result = PluginResource.loadHttpEndpointForPluginName("test-plugin");
        assertTrue(result.isPresent());
    }

    @Test
    void whenLoadRequestMappingForUnknownPluginThenReturnsEmptyOptional() {
        assertTrue(PluginResource.loadHttpEndpointForPluginName("unknown").isEmpty());
    }

    @Test
    void whenPluginWindowsAreClosingThenExcludeConfigUntilShutdownIsCancelled() {
        PluginDTO plugin = mock(PluginDTO.class);
        ApplicationContext context = mock(ApplicationContext.class);
        PluginJar jar = mock(PluginJar.class);
        WindowConfig config = mock(WindowConfig.class);
        when(jar.getLibPath()).thenReturn(Path.of("/"));
        when(context.getBeansOfType(WindowConfig.class)).thenReturn(Map.of("window", config));
        PluginDataLoader data = pluginResource.add(plugin, context, jar);

        assertEquals(context, PluginResource.loadContextForWindowConfig(config.getClass()));
        data.beginWindowShutdown();

        assertFalse(PluginResource.getAllWindowConfig().contains(config));
        assertNull(PluginResource.loadContextForWindowConfig(config.getClass()));
        assertTrue(PluginResource.isWindowClosing(config.getClass()));

        data.cancelWindowShutdown();

        assertEquals(context, PluginResource.loadContextForWindowConfig(config.getClass()));
        assertTrue(PluginResource.getAllWindowConfig().contains(config));
        assertFalse(PluginResource.isWindowClosing(config.getClass()));
        pluginResource.remove(plugin);
    }
}
