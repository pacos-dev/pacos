package org.pacos.core.component.plugin.manager;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.pacos.base.automation.AutomationExecutionListener;
import org.pacos.base.automation.AutomationExtensions;
import org.pacos.base.automation.AutomationPluginListener;
import org.pacos.base.automation.ExecutableBlock;
import org.pacos.base.component.setting.SettingTab;
import org.pacos.base.listener.PluginDependencyShutdownPreparation;
import org.pacos.base.listener.PluginListener;
import org.pacos.base.session.UserSession;
import org.pacos.base.window.config.WindowConfig;
import org.pacos.core.component.plugin.dto.PluginDTO;
import org.pacos.core.component.plugin.manager.data.PluginDataLoader;
import org.pacos.core.component.plugin.manager.data.PluginJar;
import org.pacos.core.component.plugin.manager.runtime.PermissionDefinition;
import org.pacos.core.component.plugin.manager.runtime.PluginActivation;
import org.pacos.core.component.plugin.manager.runtime.PluginActivationListener;
import org.pacos.core.component.plugin.manager.runtime.PluginActivationShutdownPreparation;
import org.pacos.core.component.plugin.manager.runtime.PluginExtensions;
import org.pacos.core.component.plugin.manager.runtime.PluginHttpEndpoint;
import org.pacos.core.component.plugin.manager.runtime.PluginRuntime;
import org.springframework.context.ApplicationContext;
import org.vaadin.addons.variablefield.provider.VariableProvider;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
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
    void whenRestartContextFreeRuntimeThenNotifyDistinctActivationsAndImmutablePermissions() {
        var activations = new ArrayList<PluginActivation>();
        var removed = new ArrayList<PluginActivation>();
        var permission = new PermissionDefinition("probe.view", "View", "Probe", "");
        var listener = new PluginActivationListener() {
            @Override
            public void initialized(PluginActivation activation, Set<PermissionDefinition> permissions) {
                assertEquals(Set.of(permission), permissions);
                assertThrows(UnsupportedOperationException.class, permissions::clear);
                activations.add(activation);
            }

            @Override
            public void removed(PluginActivation activation) {
                removed.add(activation);
            }
        };
        when(coreContext.getBeansOfType(PluginActivationListener.class)).thenReturn(Map.of("listener", listener));
        var legacy = mock(PluginListener.class);
        when(coreContext.getBeansOfType(PluginListener.class)).thenReturn(Map.of("legacy", legacy));
        pluginResource = new PluginResource(coreContext);
        var plugin = new PluginDTO();
        plugin.setGroupId("org.pacos.plugin");
        plugin.setArtifactName("probe");
        plugin.setVersion("1");
        for (int i = 0; i < 2; i++) {
            var runtime = contextFreeRuntime();
            when(runtime.discoverPermissions()).thenReturn(Set.of(permission));
            var data = new PluginDataLoader(runtime);
            pluginResource.add(plugin, data);
            assertEquals(data.activationId(), activations.get(i).id());
            pluginResource.prepareDependentsForShutdown(data);
            pluginResource.remove(plugin);
            assertNull(pluginResource.get(plugin));
        }

        assertEquals(activations, removed);
        assertNotEquals(activations.get(0).id(), activations.get(1).id());
        assertEquals("probe", activations.getFirst().artifactName());
        verify(legacy, never()).pluginInitialized(any());
        verify(legacy, never()).pluginRemoved(any());
    }

    @Test
    void whenContextFreeDependencyVetoesThenAttemptOtherConsumersAndRetrySameActivation() {
        var target = new PluginDataLoader(contextFreeRuntime());
        var targetPlugin = mock(PluginDTO.class);
        var consumerPlugin = mock(PluginDTO.class);
        var consumer = contextFreeRuntime();
        var first = mock(PluginActivationShutdownPreparation.class);
        var second = mock(PluginActivationShutdownPreparation.class);
        var activation = new PluginActivation(target.activationId(), null, null, null);
        var veto = new IllegalStateException("still active");
        doThrow(veto).doNothing().when(first).prepareForDependencyShutdown(activation);
        when(consumer.dependencyPreparations()).thenReturn(Map.of("a", first, "b", second));
        pluginResource.add(targetPlugin, target);
        pluginResource.add(consumerPlugin, new PluginDataLoader(consumer));

        var failure = assertThrows(IllegalStateException.class,
                () -> pluginResource.prepareDependentsForShutdown(target));
        assertSame(veto, failure.getSuppressed()[0].getCause());
        assertSame(target, pluginResource.get(targetPlugin));
        verify(second).prepareForDependencyShutdown(activation);

        pluginResource.prepareDependentsForShutdown(target);

        verify(first, times(2)).prepareForDependencyShutdown(activation);
        verify(second, times(2)).prepareForDependencyShutdown(activation);
    }

    @Test
    void whenLegacyDependencyCannotConsumeContextFreeTargetThenVetoInsteadOfIgnoringHook() {
        var hook = mock(PluginDependencyShutdownPreparation.class);
        when(coreContext.getBeansOfType(PluginDependencyShutdownPreparation.class))
                .thenReturn(Map.of("legacy", hook));
        var plugin = mock(PluginDTO.class);
        var target = new PluginDataLoader(contextFreeRuntime());
        pluginResource.add(plugin, target);

        assertThrows(IllegalStateException.class, () -> pluginResource.prepareDependentsForShutdown(target));
        assertSame(target, pluginResource.get(plugin));
        verify(hook, never()).prepareForDependencyShutdown(any());
    }

    @Test
    void whenAddContextFreeConsumerThenNotifyBothDirectionsAndPreserveRemovalAfterListenerFailure() {
        var firstRuntime = contextFreeRuntime();
        var secondRuntime = contextFreeRuntime();
        var firstListener = mock(PluginActivationListener.class);
        var secondListener = mock(PluginActivationListener.class);
        var firstPermission = new PermissionDefinition("first.view", "View", "First", "");
        var secondPermission = new PermissionDefinition("second.view", "View", "Second", "");
        when(firstRuntime.activationListeners()).thenReturn(Set.of(firstListener));
        when(secondRuntime.activationListeners()).thenReturn(Set.of(secondListener));
        when(firstRuntime.discoverPermissions()).thenReturn(Set.of(firstPermission));
        when(secondRuntime.discoverPermissions()).thenReturn(Set.of(secondPermission));
        var first = new PluginDataLoader(firstRuntime);
        var second = new PluginDataLoader(secondRuntime);
        var firstPlugin = mock(PluginDTO.class);
        var secondPlugin = mock(PluginDTO.class);
        var firstActivation = new PluginActivation(first.activationId(), null, null, null);
        var secondActivation = new PluginActivation(second.activationId(), null, null, null);
        pluginResource.add(firstPlugin, first);
        pluginResource.add(secondPlugin, second);

        verify(firstListener).initialized(secondActivation, Set.of(secondPermission));
        verify(secondListener).initialized(firstActivation, Set.of(firstPermission));
        doThrow(new IllegalStateException("notification failed")).when(secondListener).removed(firstActivation);

        pluginResource.remove(firstPlugin);

        verify(secondListener).removed(firstActivation);
        verify(firstListener).removed(firstActivation);
        assertNull(pluginResource.get(firstPlugin));
        assertSame(second, pluginResource.get(secondPlugin));
    }

    @Test
    void whenAutomationConsumerStartsThenReceiveExistingAndNewExtensionsAndVetoRemoval() {
        var providerRuntime = contextFreeRuntime();
        var block = mock(ExecutableBlock.class);
        var cleanup = mock(AutomationExecutionListener.class);
        var extensions = new AutomationExtensions(List.of(block), List.of(cleanup));
        when(providerRuntime.discoverAutomationExtensions()).thenReturn(extensions);
        var provider = new PluginDataLoader(providerRuntime);
        var providerPlugin = mock(PluginDTO.class);
        var consumerRuntime = contextFreeRuntime();
        var consumer = mock(AutomationPluginListener.class);
        when(consumerRuntime.automationListeners()).thenReturn(Set.of(consumer));
        var consumerPlugin = mock(PluginDTO.class);
        pluginResource.add(providerPlugin, provider);
        pluginResource.add(consumerPlugin, new PluginDataLoader(consumerRuntime));

        verify(consumer).pluginInitialized(provider.activationId(), extensions);
        var veto = new IllegalStateException("Active scenario");
        doThrow(veto).doNothing().when(consumer).prepareForDependencyShutdown(provider.activationId());
        var failure = assertThrows(IllegalStateException.class,
                () -> pluginResource.prepareDependentsForShutdown(provider));
        assertSame(veto, failure.getSuppressed()[0].getCause());
        assertSame(provider, pluginResource.get(providerPlugin));

        pluginResource.prepareDependentsForShutdown(provider);
        pluginResource.remove(providerPlugin);
        verify(consumer).pluginRemoved(provider.activationId());
        var replacement = new PluginDataLoader(providerRuntime);
        pluginResource.add(providerPlugin, replacement);

        assertNotEquals(provider.activationId(), replacement.activationId());
        verify(consumer).pluginInitialized(replacement.activationId(), extensions);
    }

    @ParameterizedTest
    @ValueSource(booleans = { true, false })
    void whenAutomationConsumerStartsThenReplaySystemExtensionsBeforePlugins(boolean withBlock) {
        ExecutableBlock<?> systemBlock = mock(ExecutableBlock.class);
        var cleanup = mock(AutomationExecutionListener.class);
        when(coreContext.getBeansOfType(AutomationExecutionListener.class)).thenReturn(Map.of("cleanup", cleanup));
        if (withBlock) {
            when(coreContext.getBeansOfType(ExecutableBlock.class)).thenReturn(Map.of("systemBlock", systemBlock));
        }
        var systemExtensions = new AutomationExtensions(withBlock ? List.of(systemBlock) : List.of(), List.of(cleanup));
        var providerRuntime = contextFreeRuntime();
        var providerExtensions = new AutomationExtensions(List.of(mock(ExecutableBlock.class)), List.of());
        when(providerRuntime.discoverAutomationExtensions()).thenReturn(providerExtensions);
        var provider = new PluginDataLoader(providerRuntime);
        var providerPlugin = mock(PluginDTO.class);
        pluginResource.add(providerPlugin, provider);
        var consumerPlugin = mock(PluginDTO.class);
        var consumerRuntime = contextFreeRuntime();
        var firstListener = mock(AutomationPluginListener.class);
        when(consumerRuntime.automationListeners()).thenReturn(Set.of(firstListener));
        pluginResource.add(consumerPlugin, new PluginDataLoader(consumerRuntime));

        var systemOwner = ArgumentCaptor.forClass(UUID.class);
        var order = inOrder(firstListener);
        order.verify(firstListener).pluginInitialized(systemOwner.capture(), eq(systemExtensions));
        order.verify(firstListener).pluginInitialized(provider.activationId(), providerExtensions);
        assertNotEquals(provider.activationId(), systemOwner.getValue());

        pluginResource.remove(consumerPlugin);
        var replacementListener = mock(AutomationPluginListener.class);
        var replacementRuntime = contextFreeRuntime();
        when(replacementRuntime.automationListeners()).thenReturn(Set.of(replacementListener));
        pluginResource.add(consumerPlugin, new PluginDataLoader(replacementRuntime));
        var replacementOrder = inOrder(replacementListener);
        replacementOrder.verify(replacementListener).pluginInitialized(systemOwner.getValue(), systemExtensions);
        replacementOrder.verify(replacementListener).pluginInitialized(provider.activationId(), providerExtensions);

        pluginResource.prepareDependentsForShutdown(provider);
        pluginResource.remove(providerPlugin);

        verify(replacementListener).prepareForDependencyShutdown(provider.activationId());
        verify(replacementListener).pluginRemoved(provider.activationId());
        verify(replacementListener, never()).prepareForDependencyShutdown(systemOwner.getValue());
        verify(replacementListener, never()).pluginRemoved(systemOwner.getValue());
        verify(replacementListener, times(1)).pluginInitialized(systemOwner.getValue(), systemExtensions);
    }

    private static PluginRuntime contextFreeRuntime() {
        var runtime = mock(PluginRuntime.class);
        when(runtime.discoverExtensions()).thenReturn(new PluginExtensions(Set.of(), Set.of(), Set.of(), Set.of()));
        return runtime;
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
        assertEquals(data, PluginResource.loadHttpEndpointForDispatch("test-plugin").orElseThrow());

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
