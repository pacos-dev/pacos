package org.pacos.core.component.plugin.manager;

import com.vaadin.flow.server.RequestHandler;
import com.vaadin.flow.shared.Registration;
import java.io.IOException;
import java.io.InputStream;
import java.net.BindException;
import java.net.InetAddress;
import java.net.MalformedURLException;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.stubbing.Answer;
import org.pacos.base.automation.AutomationExecutionListener;
import org.pacos.base.automation.AutomationExtensions;
import org.pacos.base.automation.AutomationPluginListener;
import org.pacos.base.component.setting.SettingTab;
import org.pacos.base.component.tab.TabSheetStateStore;
import org.pacos.base.component.workbench.WorkbenchStateStore;
import org.pacos.base.event.ModuleEvent;
import org.pacos.base.listener.PluginListener;
import org.pacos.base.listener.PluginShutdownPreparation;
import org.pacos.base.window.config.WindowConfig;
import org.pacos.core.component.credential.service.CredentialVaultService;
import org.pacos.core.component.plugin.dto.PluginDTO;
import org.pacos.core.component.plugin.manager.data.PluginDataLoader;
import org.pacos.core.component.plugin.manager.data.PluginJar;
import org.pacos.core.component.plugin.manager.data.PluginStatus;
import org.pacos.core.component.plugin.manager.data.RequestHandlerRegistration;
import org.pacos.core.component.plugin.manager.runtime.PluginExtensions;
import org.pacos.core.component.plugin.manager.runtime.PluginRuntime;
import org.pacos.core.component.plugin.manager.type.PluginStatusEnum;
import org.pacos.core.component.plugin.service.PluginService;
import org.pacos.core.component.session.service.ServiceListener;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.servlet.mvc.method.RequestMappingInfoHandlerMapping;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerAdapter;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import org.vaadin.addons.variablefield.provider.VariableProvider;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Isolated("Shares JVM-wide system properties or other global test resources; keep isolated during parallel runs.")
class PluginLifecycleTest {

    private ApplicationContext applicationContext;
    private SwaggerUIConfigReload swaggerUIConfigReload;
    private PluginState pluginState;
    private PluginLifecycle lifecycle;
    private PluginResource pluginResource;

    @TempDir
    private Path tempDir;

    @BeforeEach
    void setUp() {
        pluginState = new PluginState();
        applicationContext = mock(ApplicationContext.class);
        when(applicationContext.getBeanNamesForType(CredentialVaultService.class)).thenReturn(new String[0]);
        when(applicationContext.getBeanNamesForType(WorkbenchStateStore.class)).thenReturn(new String[0]);
        when(applicationContext.getBeanNamesForType(TabSheetStateStore.class)).thenReturn(new String[0]);
        swaggerUIConfigReload = mock(SwaggerUIConfigReload.class);
        System.setProperty("workingDir", tempDir.toString());
        lifecycle = new PluginLifecycle(swaggerUIConfigReload, applicationContext, pluginState);
        lifecycle.initializeResources();
        pluginResource = (PluginResource) ReflectionTestUtils.getField(lifecycle, "pluginResource");
    }

    @Test
    void whenCallRemoveActivePluginWithoutResourcesThenRemoveState() {
        PluginDTO pluginDTO = createPlugin("1.3");
        pluginState.addPlugin(pluginDTO);
        pluginState.setState(pluginDTO, PluginStatusEnum.ON);

        lifecycle.removePlugin(pluginDTO, () -> pluginState.removePlugin(pluginDTO));

        assertNull(pluginState.getState(pluginDTO));
    }

    @Test
    void whenCallRemovePluginAndResourceRemovalFailsThenKeepContextAndCatalog() {
        PluginDTO pluginDTO = createPlugin("1.31");
        pluginState.addPlugin(pluginDTO);
        pluginState.setState(pluginDTO, PluginStatusEnum.ON);
        pluginResource = mock(PluginResource.class);
        PluginDataLoader pluginData = mock(PluginDataLoader.class);
        when(pluginResource.get(pluginDTO)).thenReturn(pluginData);
        IllegalStateException failure = new IllegalStateException("resource removal failed");
        doThrow(failure).when(pluginResource).remove(pluginDTO);
        ReflectionTestUtils.setField(lifecycle, "pluginResource", pluginResource);
        Runnable removeFromCatalog = () -> pluginState.removePlugin(pluginDTO);

        assertEquals(PluginStatusEnum.ON, pluginState.getState(pluginDTO));
        assertSame(failure, assertThrows(RuntimeException.class,
                () -> lifecycle.removePlugin(pluginDTO, removeFromCatalog)));

        verify(pluginData, never()).close();
        assertEquals(PluginStatusEnum.STOP_FAILED, pluginState.getState(pluginDTO));
    }

    @Test
    void whenCallStartPluginWithMissingJarThenKeepEntryAndReportMissingFile() throws Exception {
        PluginDTO pluginDTO = createPlugin("1.4");
        pluginState.addPlugin(pluginDTO);

        CompletableFuture<Boolean> result = lifecycle.startPlugin(pluginDTO);

        assertFalse(result.get());
        assertEquals(PluginStatusEnum.FILE_MISSING, pluginState.getState(pluginDTO));
        assertTrue(pluginState.getPlugins().contains(pluginDTO));
        assertNull(pluginResource.get(pluginDTO));
    }

    @Test
    void whenJarIsUnavailableWithoutConfirmedAbsenceThenReportGenericError() {
        PluginDTO plugin = createPlugin("1.4");
        pluginState.addPlugin(plugin);

        try (var jars = mockConstruction(PluginJar.class)) {
            assertFalse(lifecycle.startPlugin(plugin).join());
            verify(jars.constructed().getFirst()).isMissing();
            assertEquals(PluginStatusEnum.ERROR, pluginState.getState(plugin));
        }
    }

    @Test
    void whenStartupFindsAMissingJarThenStartOtherPluginsAndAllowRetryAfterRestoringJar() throws Exception {
        PluginDTO missing = createPlugin("1.4");
        missing.setArtifactName("missing");
        PluginDTO available = createPlugin("1.0");
        copyPluginJar(available.getVersion());
        PluginService service = mock(PluginService.class);
        when(service.findNotRemovedPlugin()).thenReturn(List.of(missing, available));
        when(service.findEnabledPlugin()).thenReturn(List.of(missing, available));
        PluginManager manager = new PluginManager(service, pluginState, lifecycle);

        manager.initializePluginsOnApplicationReadyEvent();

        assertEquals(PluginStatusEnum.FILE_MISSING, pluginState.getState(missing));
        assertEquals(PluginStatusEnum.ON, pluginState.getState(available));
        Path restoredJar = new PluginJar(missing).getLibPath();
        Files.createDirectories(restoredJar.getParent());
        Files.copy(new PluginJar(available).getLibPath(), restoredJar);

        assertTrue(manager.startPlugin(missing).join());
        assertEquals(PluginStatusEnum.ON, pluginState.getState(missing));
        assertEquals(PluginStatusEnum.ON, pluginState.getState(available));
        assertTrue(manager.stopPlugin(missing).join());
        assertTrue(manager.stopPlugin(available).join());
    }

    @Test
    void whenCallStartPluginThatCannotRunThenReturnTrueWithoutChangingState() throws Exception {
        PluginDTO pluginDTO = createPlugin("1.5");
        pluginState.addPlugin(pluginDTO);
        pluginState.setState(pluginDTO, PluginStatusEnum.ON);

        CompletableFuture<Boolean> result = lifecycle.startPlugin(pluginDTO);

        assertTrue(result.get());
        assertEquals(PluginStatusEnum.ON, pluginState.getState(pluginDTO));
    }

    @Test
    void whenCallStopPluginThatCannotStopThenReturnTrueWithoutChangingState() throws Exception {
        PluginDTO pluginDTO = createPlugin("1.6");
        pluginState.addPlugin(pluginDTO);

        CompletableFuture<Boolean> result = lifecycle.stopPlugin(pluginDTO);

        assertTrue(result.get());
        assertEquals(PluginStatusEnum.OFF, pluginState.getState(pluginDTO));
    }

    @Test
    void whenCallStopPluginWithMissingDataThenSetStatusOffAndReturnTrue() throws Exception {
        PluginDTO pluginDTO = createPlugin("1.7");
        pluginState.addPlugin(pluginDTO);
        pluginState.setState(pluginDTO, PluginStatusEnum.ON);

        CompletableFuture<Boolean> result = lifecycle.stopPlugin(pluginDTO);

        assertTrue(result.get());
        assertEquals(PluginStatusEnum.OFF, pluginState.getState(pluginDTO));
        verify(swaggerUIConfigReload).removeConfiguration(pluginDTO);
    }

    @Test
    void whenCallStopPluginAndContextCloseFailsThenRetainRuntimeUntilRetry() throws Exception {
        PluginDTO pluginDTO = createPlugin("1.8");
        pluginState.addPlugin(pluginDTO);
        ConfigurableApplicationContext pluginContext = mock(ConfigurableApplicationContext.class);
        stubEmptyPluginContext(pluginContext);
        doThrow(new IllegalStateException()).doNothing().when(pluginContext).close();
        PluginJar pluginJar = mock(PluginJar.class);
        when(pluginJar.getLibPath()).thenReturn(Path.of("/"));
        pluginResource.add(pluginDTO, pluginContext, pluginJar);
        pluginState.setState(pluginDTO, PluginStatusEnum.ON);

        CompletableFuture<Boolean> result = lifecycle.stopPlugin(pluginDTO);

        assertFalse(result.get());
        assertEquals(PluginStatusEnum.STOP_FAILED, pluginState.getState(pluginDTO));
        assertNull(pluginResource.get(pluginDTO));
        verify(pluginJar, never()).closeClassLoader();
        assertFalse(lifecycle.startPlugin(pluginDTO).join());

        assertTrue(lifecycle.stopPlugin(pluginDTO).join());

        verify(pluginContext, times(2)).close();
        verify(pluginJar).closeClassLoader();
        verify(swaggerUIConfigReload).removeConfiguration(pluginDTO);
        assertEquals(PluginStatusEnum.OFF, pluginState.getState(pluginDTO));
    }

    @Test
    void whenCallStopPluginAndHandlerRegistrationRemovalFailsThenKeepRuntime() throws Exception {
        PluginDTO pluginDTO = createPlugin("1.81");
        pluginState.addPlugin(pluginDTO);
        ConfigurableApplicationContext pluginContext = mock(ConfigurableApplicationContext.class);
        stubEmptyPluginContext(pluginContext);
        PluginJar pluginJar = mock(PluginJar.class);
        when(pluginJar.getLibPath()).thenReturn(Path.of("/"));
        PluginDataLoader pluginData = pluginResource.add(pluginDTO, pluginContext, pluginJar);
        Registration registration = mock(Registration.class);
        Registration anotherRegistration = mock(Registration.class);
        doThrow(new IllegalStateException()).when(registration).remove();
        doThrow(new IllegalArgumentException()).when(anotherRegistration).remove();
        pluginData.addRequestHandlerRegistration(
                new RequestHandlerRegistration(registration, mock(RequestHandler.class)));
        pluginData.addRequestHandlerRegistration(
                new RequestHandlerRegistration(anotherRegistration, mock(RequestHandler.class)));
        pluginState.setState(pluginDTO, PluginStatusEnum.ON);

        CompletableFuture<Boolean> result = lifecycle.stopPlugin(pluginDTO);

        assertFalse(result.get());
        assertEquals(PluginStatusEnum.STOP_FAILED, pluginState.getState(pluginDTO));
        assertSame(pluginData, pluginResource.get(pluginDTO));
        verify(pluginContext, never()).close();
        verify(pluginJar, never()).closeClassLoader();
    }

    @Test
    void whenCallStartPluginAndResourceRegistrationFailsThenCloseContextAndMarkError() throws Exception {
        PluginDTO pluginDTO = createPlugin("1.0");
        pluginState.addPlugin(pluginDTO);
        copyPluginJar("1.0");
        pluginResource = mock(PluginResource.class);
        ReflectionTestUtils.setField(lifecycle, "pluginResource", pluginResource);
        when(pluginResource.add(eq(pluginDTO), any(ApplicationContext.class), any(PluginJar.class)))
                .thenThrow(new IllegalStateException());

        CompletableFuture<Boolean> result = lifecycle.startPlugin(pluginDTO);

        assertFalse(result.get());
        assertEquals(PluginStatusEnum.ERROR, pluginState.getState(pluginDTO));
        verify(pluginResource).add(eq(pluginDTO), any(ApplicationContext.class), any(PluginJar.class));
    }

    @Test
    void whenCallRemoveOffPluginThenDoNotNotifyListeners() {
        PluginListener listener = mock(PluginListener.class);
        when(applicationContext.getBeansOfType(PluginListener.class)).thenReturn(Map.of("listener", listener));
        lifecycle.initializeResources();
        PluginDTO pluginDTO = createPlugin("1.9");
        pluginState.addPlugin(pluginDTO);
        pluginState.setState(pluginDTO, PluginStatusEnum.OFF);

        lifecycle.removePlugin(pluginDTO, () -> pluginState.removePlugin(pluginDTO));

        verifyNoInteractions(listener);
        assertNull(pluginState.getState(pluginDTO));
    }

    @Test
    void whenCallStartAndStopExistingPluginThenSetStatusOnAndOff() throws Exception {
        PluginDTO pluginDTO = createPlugin("1.0");
        pluginState.addPlugin(pluginDTO);
        copyPluginJar("1.0");

        try {
            assertTrue(lifecycle.startPlugin(pluginDTO).get());
            assertEquals(PluginStatusEnum.ON, pluginState.getState(pluginDTO));
        } finally {
            lifecycle.stopPlugin(pluginDTO);
            assertEquals(PluginStatusEnum.OFF, pluginState.getState(pluginDTO));
            lifecycle.removePlugin(pluginDTO, () -> pluginState.removePlugin(pluginDTO));
        }
    }

    @Test
    void whenCallRemoveRunningPluginThenCloseResourcesAndRemoveState() throws Exception {
        PluginDTO pluginDTO = createPlugin("1.0");
        pluginState.addPlugin(pluginDTO);
        copyPluginJar("1.0");

        assertTrue(lifecycle.startPlugin(pluginDTO).get());

        lifecycle.removePlugin(pluginDTO, () -> pluginState.removePlugin(pluginDTO));

        assertNull(pluginState.getState(pluginDTO));
        assertNull(pluginResource.get(pluginDTO));
    }

    @Test
    void whenCallStartPluginAndSwaggerConfigurationFailsThenCleanupAndReturnFalse() throws Exception {
        PluginDTO pluginDTO = createPlugin("1.0");
        pluginState.addPlugin(pluginDTO);
        copyPluginJar("1.0");
        doThrow(new IllegalStateException()).when(swaggerUIConfigReload).addConfiguration(pluginDTO);

        CompletableFuture<Boolean> result = lifecycle.startPlugin(pluginDTO);

        assertFalse(result.get());
        assertEquals(PluginStatusEnum.ERROR, pluginState.getState(pluginDTO));
        assertNull(pluginResource.get(pluginDTO));
        lifecycle.removePlugin(pluginDTO, () -> pluginState.removePlugin(pluginDTO));
    }

    @Test
    void whenCallStartTheSamePluginAgainThenReturnTrue() throws Exception {
        PluginDTO pluginDTO = createPlugin("1.0");
        pluginState.addPlugin(pluginDTO);
        copyPluginJar("1.0");

        try {
            assertTrue(lifecycle.startPlugin(pluginDTO).get());
            CompletableFuture<Boolean> result = lifecycle.startPlugin(pluginDTO);

            assertTrue(result.get());
        } finally {
            lifecycle.stopPlugin(pluginDTO);
            lifecycle.removePlugin(pluginDTO, () -> pluginState.removePlugin(pluginDTO));
        }
    }

    @ParameterizedTest
    @CsvSource({
            "true, false, false",
            "false, true, false",
            "false, false, true",
            "true, true, true"
    })
    void whenCallRemovePluginAndCleanupFailsThenRetainCatalogAndResumeFailedPhase(
            boolean unregisterFails, boolean removeFails, boolean closeFails) {
        PluginDTO plugin = createPlugin("1.0");
        pluginState.addPlugin(plugin);
        PluginDataLoader data = mockPluginResources(plugin);
        PluginExtensionRegistry registry = mockExtensionRegistry();
        RuntimeException unregisterFailure = new IllegalStateException("unregister failed");
        RuntimeException removeFailure = new IllegalStateException("remove failed");
        RuntimeException closeFailure = new IllegalStateException("close failed");
        if (unregisterFails) {
            doThrow(unregisterFailure).when(registry).unregister(data);
        }
        if (removeFails) {
            doThrow(removeFailure).when(pluginResource).remove(plugin);
        }
        if (closeFails) {
            doThrow(closeFailure).when(data).close();
        }
        Runnable removeFromCatalog = mock(Runnable.class);

        RuntimeException failure = assertThrows(RuntimeException.class,
                () -> lifecycle.removePlugin(plugin, removeFromCatalog));

        assertSame(unregisterFails ? unregisterFailure : removeFails ? removeFailure : closeFailure, failure);
        assertEquals(PluginStatusEnum.STOP_FAILED, pluginState.getState(plugin));
        verify(removeFromCatalog, never()).run();
        verify(registry).unregister(data);
        verify(pluginResource, times(unregisterFails ? 0 : 1)).remove(plugin);
        verify(data, times(unregisterFails || removeFails ? 0 : 1)).close();

        doNothing().when(registry).unregister(data);
        doNothing().when(pluginResource).remove(plugin);
        doNothing().when(data).close();
        lifecycle.removePlugin(plugin, removeFromCatalog);

        verify(data).prepareForShutdown();
        verify(removeFromCatalog).run();
        assertLifecycleLocksReleased();
    }

    @Test
    void whenCallRemovePluginBeforeResourcesInitializedThenRemoveCatalogAndReleaseLock() {
        lifecycle = new PluginLifecycle(swaggerUIConfigReload, applicationContext, pluginState);
        Runnable removeFromCatalog = mock(Runnable.class);

        lifecycle.removePlugin(createPlugin("1.0"), removeFromCatalog);

        verify(removeFromCatalog).run();
        assertLifecycleLocksReleased();
    }

    @Test
    void whenCallRemovePluginAndCatalogRemovalFailsThenPropagateFailureAndReleaseLock() {
        RuntimeException failure = new IllegalStateException("catalog removal failed");
        Runnable removeFromCatalog = mock(Runnable.class);
        doThrow(failure).when(removeFromCatalog).run();
        PluginDTO plugin = createPlugin("1.0");

        assertSame(failure, assertThrows(RuntimeException.class,
                () -> lifecycle.removePlugin(plugin, removeFromCatalog)));

        assertLifecycleLocksReleased();
    }

    @ParameterizedTest
    @CsvSource({
            "true, false, false, false",
            "false, true, false, false",
            "false, false, true, false",
            "false, false, false, true",
            "true, true, true, true"
    })
    void whenCallStopPluginAndCleanupFailsThenDoNotNotifyUninstallation(
            boolean notifyFails, boolean unregisterFails, boolean removeFails, boolean closeFails) {
        PluginDTO plugin = createPlugin("1.0");
        pluginState.addPlugin(plugin);
        pluginState.setState(plugin, PluginStatusEnum.ON);
        PluginDataLoader data = mockPluginResources(plugin);
        PluginExtensionRegistry registry = mockExtensionRegistry();
        if (notifyFails) {
            doThrow(new IllegalStateException("notification failed")).when(registry).notifyWindowsRemoved(data);
        }
        if (unregisterFails) {
            doThrow(new IllegalStateException("unregister failed")).when(registry).unregister(data);
        }
        if (removeFails) {
            doThrow(new IllegalStateException("remove failed")).when(pluginResource).remove(plugin);
        }
        if (closeFails) {
            doThrow(new IllegalStateException("close failed")).when(data).close();
        }

        try (var events = mockStatic(ServiceListener.class)) {
            assertFalse(lifecycle.stopPlugin(plugin).join());

            var order = inOrder(registry, pluginResource, data, swaggerUIConfigReload);
            order.verify(registry).notifyWindowsRemoved(data);
            if (notifyFails) {
                verify(registry, never()).unregister(data);
                verify(data, never()).close();
                assertEquals(PluginStatusEnum.STOP_FAILED, pluginState.getState(plugin));
                verify(data, never()).cancelWindowShutdown();
                assertLifecycleLocksReleased();
                return;
            }
            verify(registry).unregister(data);
            verify(pluginResource, times(unregisterFails ? 0 : 1)).remove(plugin);
            verify(data, times(unregisterFails || removeFails ? 0 : 1)).close();
            verify(swaggerUIConfigReload, never()).removeConfiguration(plugin);
            assertEquals(PluginStatusEnum.STOP_FAILED, pluginState.getState(plugin));
            events.verify(() -> ServiceListener.notifyAll(ModuleEvent.PLUGIN_INSTALL_STATE_CHANGED,
                    new PluginStatus(plugin, PluginStatusEnum.STOP_FAILED)));
            events.verify(() -> ServiceListener.notifyAll(ModuleEvent.PLUGIN_UNINSTALLED, plugin), never());
        }
        assertLifecycleLocksReleased();
    }

    @ParameterizedTest
    @ValueSource(booleans = { true, false })
    void whenCallStartPluginAndRegistrationFailsThenRetainFailedTeardown(boolean extensionFails) {
        PluginDTO plugin = createPlugin("1.0");
        pluginState.addPlugin(plugin);
        PluginDataLoader data = mockPluginResources(plugin);
        PluginExtensionRegistry registry = mockExtensionRegistry();
        RuntimeException failure = new IllegalStateException("registration failed");
        RuntimeException unregisterFailure = new IllegalStateException("unregister failed");
        RuntimeException removeFailure = new IllegalStateException("remove failed");
        RuntimeException closeFailure = new IllegalStateException("close failed");
        doThrow(unregisterFailure).when(registry).unregister(data);
        doThrow(removeFailure).when(pluginResource).remove(plugin);
        doThrow(closeFailure).when(data).close();
        if (extensionFails) {
            doThrow(failure).when(registry).register(data);
        } else {
            doThrow(failure).when(swaggerUIConfigReload).addConfiguration(plugin);
        }
        when(pluginResource.add(eq(plugin), any(ApplicationContext.class), any(PluginJar.class))).thenReturn(data);

        try (var jars = mockConstruction(PluginJar.class, (jar, context) -> when(jar.exists()).thenReturn(true));
             var contexts = mockConstruction(AnnotationConfigApplicationContext.class);
             var events = mockStatic(ServiceListener.class)) {
            assertFalse(lifecycle.startPlugin(plugin).join());

            assertArrayEquals(new Throwable[] { unregisterFailure }, failure.getSuppressed());
            assertEquals(PluginStatusEnum.STOP_FAILED, pluginState.getState(plugin));
            var order = inOrder(contexts.constructed().getFirst(), pluginResource, registry, data);
            order.verify(contexts.constructed().getFirst()).refresh();
            order.verify(pluginResource).add(plugin, contexts.constructed().getFirst(), jars.constructed().getFirst());
            order.verify(registry).register(data);
            order.verify(registry).unregister(data);
            verify(pluginResource, never()).remove(plugin);
            verify(data, never()).close();
            events.verify(() -> ServiceListener.notifyAll(ModuleEvent.PLUGIN_INSTALL_STATE_CHANGED,
                    new PluginStatus(plugin, PluginStatusEnum.STOP_FAILED)));
            events.verify(() -> ServiceListener.notifyAll(ModuleEvent.PLUGIN_INSTALLED, plugin), never());
            verify(swaggerUIConfigReload, never()).removeConfiguration(plugin);
        }
        assertLifecycleLocksReleased();
    }

    @ParameterizedTest
    @ValueSource(booleans = { true, false })
    void whenCallStartPluginAndResourceAdditionFailsThenRetainRuntimeIfCloseFails(boolean closeFails) {
        PluginDTO plugin = createPlugin("1.0");
        pluginState.addPlugin(plugin);
        mockPluginResources(plugin);
        RuntimeException failure = new IllegalStateException("resource addition failed");
        RuntimeException closeFailure = new IllegalStateException("context close failed");
        when(pluginResource.add(eq(plugin), any(ApplicationContext.class), any(PluginJar.class))).thenThrow(failure);

        try (var jars = mockConstruction(PluginJar.class, (jar, context) -> when(jar.exists()).thenReturn(true));
             var contexts = mockConstruction(AnnotationConfigApplicationContext.class, (context, construction) -> {
                 if (closeFails) {
                     doThrow(closeFailure).when(context).close();
                 }
             })) {
            assertFalse(lifecycle.startPlugin(plugin).join());

            var context = contexts.constructed().getFirst();
            var jar = jars.constructed().getFirst();
            var order = inOrder(context, jar);
            order.verify(context).close();
            verify(jar, times(closeFails ? 0 : 2)).closeClassLoader();
            assertArrayEquals(closeFails ? new Throwable[] { closeFailure } : new Throwable[0], failure.getSuppressed());
            assertEquals(closeFails ? PluginStatusEnum.STOP_FAILED : PluginStatusEnum.ERROR, pluginState.getState(plugin));
            verifyNoInteractions(swaggerUIConfigReload);
        }
        assertLifecycleLocksReleased();
    }

    @ParameterizedTest
    @ValueSource(booleans = { true, false })
    void whenCallStartPluginAndContextRefreshFailsThenCloseContextAndStopModuleLogger(boolean closeFails) {
        PluginDTO plugin = createPlugin("1.0");
        pluginState.addPlugin(plugin);
        RuntimeException failure = new IllegalStateException("context refresh failed");
        RuntimeException closeFailure = new IllegalStateException("context close failed");

        try (var jars = mockConstruction(PluginJar.class, (jar, context) -> when(jar.exists()).thenReturn(true));
             var loggers = mockConstruction(ModuleLogger.class, (logger, context) ->
                     when(logger.getLogger()).thenReturn(mock(ch.qos.logback.classic.Logger.class)));
             var contexts = mockConstruction(AnnotationConfigApplicationContext.class, (context, construction) -> {
                 doThrow(failure).when(context).refresh();
                 if (closeFails) {
                     doThrow(closeFailure).when(context).close();
                 }
             })) {
            assertFalse(lifecycle.startPlugin(plugin).join());

            var context = contexts.constructed().getFirst();
            var order = inOrder(context, loggers.constructed().getFirst(), jars.constructed().getFirst());
            order.verify(context).setClassLoader(null);
            order.verify(context).setParent(applicationContext);
            order.verify(context).scan("org.pacos.plugin.test.config");
            order.verify(context).registerBean(RequestMappingHandlerMapping.class);
            order.verify(context).refresh();
            order.verify(context).close();
            order.verify(jars.constructed().getFirst()).closeClassLoader();
            order.verify(loggers.constructed().getFirst()).stopLogger();
            assertArrayEquals(closeFails ? new Throwable[] { closeFailure } : new Throwable[0], failure.getSuppressed());
            assertEquals(PluginStatusEnum.ERROR, pluginState.getState(plugin));
            verifyNoInteractions(swaggerUIConfigReload);
        }
        assertLifecycleLocksReleased();
    }

    @Test
    void whenCallStartPluginAndClassLoaderCreationFailsThenCloseJarAndMarkError() throws Exception {
        PluginDTO plugin = createPlugin("1.0");
        pluginState.addPlugin(plugin);

        try (var jars = mockConstruction(PluginJar.class, (jar, context) -> {
            when(jar.exists()).thenReturn(true);
            when(jar.getPluginClassLoader()).thenThrow(new MalformedURLException("invalid jar URL"));
        })) {
            assertFalse(lifecycle.startPlugin(plugin).join());

            verify(jars.constructed().getFirst()).closeClassLoader();
            assertEquals(PluginStatusEnum.ERROR, pluginState.getState(plugin));
            verifyNoInteractions(swaggerUIConfigReload);
        }
        assertTrue(java.nio.file.Files.readString(tempDir.resolve("module/test/log/plugin_initialization.log"))
                .contains("invalid jar URL"));
        assertLifecycleLocksReleased();
    }

    @Test
    void whenCallStartPluginAndStateCheckFailsThenMarkErrorAndReleaseLock() {
        PluginDTO plugin = createPlugin("1.0");
        PluginState state = mock(PluginState.class);
        lifecycle = new PluginLifecycle(swaggerUIConfigReload, applicationContext, state);
        when(state.canRun(plugin)).thenThrow(new IllegalStateException("state check failed"));

        assertFalse(lifecycle.startPlugin(plugin).join());

        verify(state).setState(plugin, PluginStatusEnum.ERROR);
        verifyNoInteractions(swaggerUIConfigReload);
        assertLifecycleLocksReleased();
    }

    @Test
    void whenShutdownPreparationFailsThenKeepRuntimeAndRetryStopBeforeUnregister() {
        PluginDTO plugin = createPlugin("1.0");
        pluginState.addPlugin(plugin);
        pluginState.setState(plugin, PluginStatusEnum.ON);
        PluginDataLoader data = mockPluginResources(plugin);
        PluginExtensionRegistry registry = mockExtensionRegistry();
        doThrow(new IllegalStateException("Port still bound")).doNothing().when(data).prepareForShutdown();

        try (var events = mockStatic(ServiceListener.class)) {
            assertFalse(lifecycle.stopPlugin(plugin).join());
            assertEquals(PluginStatusEnum.STOP_FAILED, pluginState.getState(plugin));
            assertTrue(pluginState.getPlugins().contains(plugin));
            assertFalse(lifecycle.startPlugin(plugin).join());
            verify(data, never()).cancelWindowShutdown();
            verify(registry, never()).unregister(data);
            verify(pluginResource, never()).remove(plugin);
            verify(data, never()).close();
            verifyNoInteractions(swaggerUIConfigReload);
            events.verify(() -> ServiceListener.notifyAll(ModuleEvent.PLUGIN_UNINSTALLED, plugin), never());

            assertTrue(lifecycle.stopPlugin(plugin).join());
            var order = inOrder(registry, data, pluginResource);
            order.verify(registry).notifyWindowsRemoved(data);
            order.verify(data, times(2)).prepareForShutdown();
            verify(registry).notifyWindowsRemoved(data);
            order.verify(registry).unregister(data);
            order.verify(pluginResource).remove(plugin);
            order.verify(data).close();
            assertEquals(PluginStatusEnum.OFF, pluginState.getState(plugin));
            events.verify(() -> ServiceListener.notifyAll(ModuleEvent.PLUGIN_UNINSTALLED, plugin));
        }
        assertLifecycleLocksReleased();
    }

    @Test
    void whenDependentPluginVetoesShutdownThenDoNotStopTargetResourcesUntilRetry() {
        PluginDTO plugin = createPlugin("1.0");
        pluginState.addPlugin(plugin);
        pluginState.setState(plugin, PluginStatusEnum.ON);
        PluginDataLoader data = mockPluginResources(plugin);
        PluginExtensionRegistry registry = mockExtensionRegistry();
        doThrow(new IllegalStateException("Dependent still active")).doNothing()
                .when(pluginResource).prepareDependentsForShutdown(data);

        assertFalse(lifecycle.stopPlugin(plugin).join());

        assertEquals(PluginStatusEnum.STOP_FAILED, pluginState.getState(plugin));
        verify(data, never()).prepareForShutdown();
        verify(data, never()).close();
        verify(registry, never()).unregister(data);

        assertTrue(lifecycle.stopPlugin(plugin).join());

        var order = inOrder(pluginResource, data, registry);
        order.verify(pluginResource, times(2)).prepareDependentsForShutdown(data);
        order.verify(data).prepareForShutdown();
        order.verify(registry).unregister(data);
        order.verify(data).close();
        assertEquals(PluginStatusEnum.OFF, pluginState.getState(plugin));
    }

    @Test
    void whenUninstallPreparationFailsThenKeepCatalogAndResourcesUntilRetry() {
        PluginDTO plugin = createPlugin("1.0");
        pluginState.addPlugin(plugin);
        pluginState.setState(plugin, PluginStatusEnum.ON);
        PluginDataLoader data = mockPluginResources(plugin);
        PluginExtensionRegistry registry = mockExtensionRegistry();
        Runnable removeFromCatalog = mock(Runnable.class);
        var failure = new IllegalStateException("Resource shutdown failed");
        doThrow(failure).doNothing().when(data).prepareForShutdown();

        assertSame(failure, assertThrows(IllegalStateException.class,
                () -> lifecycle.removePlugin(plugin, removeFromCatalog)));

        assertEquals(PluginStatusEnum.STOP_FAILED, pluginState.getState(plugin));
        verify(removeFromCatalog, never()).run();
        verify(registry, never()).unregister(data);
        verify(pluginResource, never()).remove(plugin);
        verify(data, never()).close();

        lifecycle.removePlugin(plugin, removeFromCatalog);

        var order = inOrder(data, registry, pluginResource, removeFromCatalog);
        order.verify(data, times(2)).prepareForShutdown();
        order.verify(registry).unregister(data);
        order.verify(pluginResource).remove(plugin);
        order.verify(data).close();
        order.verify(removeFromCatalog).run();
        assertLifecycleLocksReleased();
    }

    @Test
    void whenStartupRegistrationFailsAndPreparationFailsThenRetainContextAndBlockStart() {
        PluginDTO plugin = createPlugin("1.0");
        pluginState.addPlugin(plugin);
        PluginDataLoader data = mockPluginResources(plugin);
        PluginExtensionRegistry registry = mockExtensionRegistry();
        when(pluginResource.add(eq(plugin), any(ApplicationContext.class), any(PluginJar.class))).thenReturn(data);
        doThrow(new IllegalStateException("Registration failed")).when(registry).register(data);
        doThrow(new IllegalStateException("Resource retained")).doNothing().when(data).prepareForShutdown();

        try (var jars = mockConstruction(PluginJar.class, (jar, context) -> when(jar.exists()).thenReturn(true));
             var contexts = mockConstruction(AnnotationConfigApplicationContext.class)) {
            assertFalse(lifecycle.startPlugin(plugin).join());
            assertEquals(PluginStatusEnum.STOP_FAILED, pluginState.getState(plugin));
            assertFalse(lifecycle.startPlugin(plugin).join());
            assertEquals(1, contexts.constructed().size());
            verify(registry, never()).unregister(data);
            verify(pluginResource, never()).remove(plugin);
            verify(data, never()).close();
            verify(jars.constructed().getFirst(), never()).closeClassLoader();

            assertTrue(lifecycle.stopPlugin(plugin).join());
            verify(data).close();
            assertEquals(PluginStatusEnum.OFF, pluginState.getState(plugin));
        }
        assertLifecycleLocksReleased();
    }

    @Test
    void whenRefreshedContextCannotRegisterAndPreparationFailsThenRetainRawContextUntilStop() {
        PluginDTO plugin = createPlugin("1.0");
        pluginState.addPlugin(plugin);
        pluginResource = mock(PluginResource.class);
        ReflectionTestUtils.setField(lifecycle, "pluginResource", pluginResource);
        when(pluginResource.add(eq(plugin), any(ApplicationContext.class), any(PluginJar.class)))
                .thenThrow(new IllegalStateException("Registration failed"));
        var hook = mock(PluginShutdownPreparation.class);
        doThrow(new IllegalStateException("Resource retained")).doNothing().when(hook).prepareForShutdown();

        try (var jars = mockConstruction(PluginJar.class, (jar, context) -> when(jar.exists()).thenReturn(true));
             var contexts = mockConstruction(AnnotationConfigApplicationContext.class, (context, construction) ->
                     when(context.getBeansOfType(PluginShutdownPreparation.class)).thenReturn(Map.of("hook", hook)))) {
            assertFalse(lifecycle.startPlugin(plugin).join());
            assertEquals(PluginStatusEnum.STOP_FAILED, pluginState.getState(plugin));
            var context = contexts.constructed().getFirst();
            var jar = jars.constructed().getFirst();
            verify(context, never()).close();
            verify(jar, never()).closeClassLoader();
            assertFalse(lifecycle.startPlugin(plugin).join());

            assertTrue(lifecycle.stopPlugin(plugin).join());

            var order = inOrder(hook, context, jar);
            order.verify(hook, times(2)).prepareForShutdown();
            order.verify(context).close();
            order.verify(jar).closeClassLoader();
            assertEquals(PluginStatusEnum.OFF, pluginState.getState(plugin));
        }
        assertLifecycleLocksReleased();
    }

    @Test
    void whenStopPreparationIsRunningThenConcurrentStartWaitsAndCannotReplaceRetainedContext() throws Exception {
        PluginDTO plugin = createPlugin("1.0");
        pluginState.addPlugin(plugin);
        pluginState.setState(plugin, PluginStatusEnum.ON);
        PluginDataLoader data = mockPluginResources(plugin);
        mockExtensionRegistry();
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        doAnswer(invocation -> {
            entered.countDown();
            if (!release.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Test timed out");
            }
            throw new IllegalStateException("Retained resource");
        }).when(data).prepareForShutdown();

        try (var executor = Executors.newFixedThreadPool(2)) {
            var stopping = executor.submit(() -> lifecycle.stopPlugin(plugin).join());
            try {
                assertTrue(entered.await(5, TimeUnit.SECONDS));
                var starting = executor.submit(() -> lifecycle.startPlugin(plugin).join());
                assertFalse(starting.isDone());
                release.countDown();
                assertFalse(stopping.get(5, TimeUnit.SECONDS));
                assertFalse(starting.get(5, TimeUnit.SECONDS));
            } finally {
                release.countDown();
            }
        }
        assertEquals(PluginStatusEnum.STOP_FAILED, pluginState.getState(plugin));
        verify(data, never()).close();
        assertLifecycleLocksReleased();
    }

    @Test
    void whenOtherVersionHasRetainedResourcesThenRejectStartup() {
        PluginDTO previous = createPlugin("1.0");
        PluginDTO replacement = createPlugin("2.0");
        pluginState.addPlugin(previous);
        pluginState.addPlugin(replacement);
        pluginState.setState(previous, PluginStatusEnum.STOP_FAILED);

        assertFalse(lifecycle.startPlugin(replacement).join());

        assertEquals(PluginStatusEnum.OFF, pluginState.getState(replacement));
        verifyNoInteractions(swaggerUIConfigReload);
        assertLifecycleLocksReleased();
    }

    @Test
    void whenRealResourcePreparationFailsThenKeepPortAndContextUntilSuccessfulRetry() throws Exception {
        PluginDTO plugin = createPlugin("1.0");
        pluginState.addPlugin(plugin);
        pluginState.setState(plugin, PluginStatusEnum.ON);
        InetAddress loopback = InetAddress.getLoopbackAddress();
        try (var socket = new ServerSocket(0, 1, loopback);
             var context = new GenericApplicationContext()) {
            int port = socket.getLocalPort();
            var fail = new AtomicBoolean(true);
            context.registerBean(PluginShutdownPreparation.class, () -> () -> {
                if (fail.get()) {
                    throw new IllegalStateException("Listener failed to stop");
                }
                try {
                    socket.close();
                } catch (IOException error) {
                    throw new IllegalStateException(error);
                }
            });
            context.refresh();
            var data = new PluginDataLoader(context);
            pluginResource = mock(PluginResource.class);
            ReflectionTestUtils.setField(lifecycle, "pluginResource", pluginResource);
            when(pluginResource.get(plugin)).thenReturn(data);
            mockExtensionRegistry();

            assertFalse(lifecycle.stopPlugin(plugin).join());
            assertTrue(context.isActive());
            assertTrue(data.isWindowShutdown());
            assertThrows(BindException.class, () -> bindAndClose(port, loopback));

            fail.set(false);
            assertTrue(lifecycle.stopPlugin(plugin).join());

            assertFalse(context.isActive());
            try (var rebound = new ServerSocket(port, 1, loopback)) {
                assertEquals(port, rebound.getLocalPort());
            }
        }
    }

    @Test
    void whenPlatformClosesThenPrepareEveryRunningPluginAndRejectNewStarts() {
        PluginDTO first = createPlugin("1.0");
        PluginDTO other = createPlugin("1.0");
        other.setArtifactName("other");
        pluginState.addPlugin(first);
        pluginState.addPlugin(other);
        pluginState.setState(first, PluginStatusEnum.ON);
        pluginState.setState(other, PluginStatusEnum.ON);
        PluginDataLoader failed = mockPluginResources(first);
        PluginDataLoader successful = mock(PluginDataLoader.class);
        when(pluginResource.get(other)).thenReturn(successful);
        mockExtensionRegistry();
        doThrow(new IllegalStateException("Port still bound")).when(failed).prepareForShutdown();
        var event = new ContextClosedEvent(applicationContext);

        lifecycle.onPlatformClosing(event);

        assertEquals(PluginStatusEnum.STOP_FAILED, pluginState.getState(first));
        assertEquals(PluginStatusEnum.OFF, pluginState.getState(other));
        verify(failed, never()).close();
        verify(successful).close();
        assertFalse(lifecycle.startPlugin(other).join());
    }

    @Test
    void whenMainContextClosesThenPluginShutdownCanStillCallSystemCleanup() {
        var destroyed = new AtomicBoolean();
        var cleaned = new AtomicBoolean();
        var plugin = createPlugin("1.0");
        var cleanup = (AutomationExecutionListener) executionId -> {
            assertFalse(destroyed.get());
            cleaned.set(true);
        };
        try (var root = new GenericApplicationContext()) {
            root.registerBean(AutomationExecutionListener.class, () -> cleanup);
            root.registerBean(DisposableBean.class, () -> () -> destroyed.set(true));
            root.refresh();
            var state = new PluginState();
            var ownerLifecycle = new PluginLifecycle(swaggerUIConfigReload, root, state);
            root.addApplicationListener(event -> {
                if (event instanceof ContextClosedEvent close) {
                    ownerLifecycle.onPlatformClosing(close);
                }
            });
            ownerLifecycle.initializeResources();
            var resources = (PluginResource) ReflectionTestUtils.getField(ownerLifecycle, "pluginResource");
            var consumer = mock(PluginRuntime.class);
            var listener = mock(AutomationPluginListener.class);
            when(consumer.automationListeners()).thenReturn(Set.of(listener));
            when(consumer.discoverExtensions()).thenReturn(new PluginExtensions(Set.of(), Set.of(), Set.of(), Set.of()));
            var registered = ArgumentCaptor.forClass(AutomationExtensions.class);
            var data = new PluginDataLoader(consumer);
            resources.add(plugin, data);
            verify(listener).pluginInitialized(any(), registered.capture());
            doAnswer(invocation -> {
                registered.getValue().cleanupListeners().forEach(callback -> callback.executionTerminated("run"));
                return null;
            }).when(consumer).prepareForShutdown();
            state.addPlugin(plugin);
            state.setState(plugin, PluginStatusEnum.ON);

            root.close();

            assertEquals(PluginStatusEnum.OFF, state.getState(plugin));
        }
        assertTrue(cleaned.get());
        assertTrue(destroyed.get());
    }

    @Test
    void whenChildContextClosesThenDoNotClosePlatformAdmission() {
        PluginDTO plugin = createPlugin("1.0");
        pluginState.addPlugin(plugin);
        pluginState.setState(plugin, PluginStatusEnum.ON);
        PluginDataLoader data = mockPluginResources(plugin);
        var child = mock(ApplicationContext.class);
        var event = new ContextClosedEvent(child);

        lifecycle.onPlatformClosing(event);

        verify(data, never()).prepareForShutdown();
        assertEquals(PluginStatusEnum.ON, pluginState.getState(plugin));
        assertTrue(lifecycle.startPlugin(plugin).join());
    }

    @ParameterizedTest
    @ValueSource(strings = {"windows", "preparation", "context"})
    void whenTeardownPhaseTimesOutThenRetainRuntimeAndResumeSameAction(String phase) throws Exception {
        boolean windows = "windows".equals(phase);
        boolean preparation = "preparation".equals(phase);
        PluginDTO plugin = createPlugin("1.0");
        pluginState.addPlugin(plugin);
        pluginState.setState(plugin, PluginStatusEnum.ON);
        PluginDataLoader data = mockPluginResources(plugin);
        PluginExtensionRegistry registry = mockExtensionRegistry();
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var interrupted = new AtomicBoolean();
        var executions = new AtomicInteger();
        var timeoutProperty = "pacos.plugin.shutdown-timeout-ms";
        String previousTimeout = System.getProperty(timeoutProperty);
        Answer<Void> blocked = invocation -> {
            executions.incrementAndGet();
            entered.countDown();
            try {
                if (!release.await(10, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("Test did not release shutdown");
                }
            } catch (InterruptedException failure) {
                interrupted.set(true);
                Thread.currentThread().interrupt();
                throw new IllegalStateException(failure);
            }
            return null;
        };
        if (windows) {
            doAnswer(blocked).when(registry).notifyWindowsRemoved(data);
        } else if (preparation) {
            doAnswer(blocked).when(data).prepareForShutdown();
        } else {
            doAnswer(blocked).when(data).close();
        }

        try {
            System.setProperty(timeoutProperty, "500");
            assertFalse(lifecycle.stopPlugin(plugin).join());
            assertTrue(entered.await(5, TimeUnit.SECONDS));
            assertEquals(PluginStatusEnum.STOP_FAILED, pluginState.getState(plugin));
            assertFalse(lifecycle.startPlugin(plugin).join());

            assertFalse(lifecycle.stopPlugin(plugin).join());
            assertEquals(1, executions.get());
            assertFalse(interrupted.get());
            assertEquals(PluginStatusEnum.STOP_FAILED, pluginState.getState(plugin));
            verify(data, times(windows ? 0 : 1)).prepareForShutdown();
            verify(registry, times(windows || preparation ? 0 : 1)).unregister(data);
            verify(pluginResource, times(windows || preparation ? 0 : 1)).remove(plugin);
            verify(data, never()).cancelWindowShutdown();
            verify(swaggerUIConfigReload, never()).removeConfiguration(plugin);

            release.countDown();
            System.setProperty(timeoutProperty, "5000");
            assertTrue(lifecycle.stopPlugin(plugin).join());

            assertEquals(PluginStatusEnum.OFF, pluginState.getState(plugin));
            assertEquals(1, executions.get());
            assertFalse(interrupted.get());
            verify(data).prepareForShutdown();
            verify(data).close();
            verify(registry).notifyWindowsRemoved(data);
            verify(registry).unregister(data);
            verify(pluginResource).remove(plugin);
            verify(swaggerUIConfigReload).removeConfiguration(plugin);
            assertLifecycleLocksReleased();
        } finally {
            release.countDown();
            if (previousTimeout == null) {
                System.clearProperty(timeoutProperty);
            } else {
                System.setProperty(timeoutProperty, previousTimeout);
            }
        }
    }

    @Test
    void whenWindowShutdownFailsThenRetryWithoutReopeningAdmission() {
        PluginDTO plugin = createPlugin("1.0");
        pluginState.addPlugin(plugin);
        pluginState.setState(plugin, PluginStatusEnum.ON);
        PluginDataLoader data = mockPluginResources(plugin);
        PluginExtensionRegistry registry = mockExtensionRegistry();
        doThrow(new IllegalStateException("Window remains open")).doNothing()
                .when(registry).notifyWindowsRemoved(data);

        assertFalse(lifecycle.stopPlugin(plugin).join());
        assertEquals(PluginStatusEnum.STOP_FAILED, pluginState.getState(plugin));
        assertFalse(lifecycle.startPlugin(plugin).join());
        verify(data, never()).cancelWindowShutdown();
        verify(data, never()).prepareForShutdown();
        verify(data, never()).close();

        assertTrue(lifecycle.stopPlugin(plugin).join());

        verify(registry, times(2)).notifyWindowsRemoved(data);
        verify(data).prepareForShutdown();
        verify(data).close();
        assertEquals(PluginStatusEnum.OFF, pluginState.getState(plugin));
    }

    private static void bindAndClose(int port, InetAddress address) throws IOException {
        try (var socket = new ServerSocket(port, 1, address)) {
            assertTrue(socket.isBound());
        }
    }

    private PluginDataLoader mockPluginResources(PluginDTO plugin) {
        pluginResource = mock(PluginResource.class);
        ReflectionTestUtils.setField(lifecycle, "pluginResource", pluginResource);
        PluginDataLoader data = mock(PluginDataLoader.class);
        when(pluginResource.get(plugin)).thenReturn(data);
        return data;
    }

    private PluginExtensionRegistry mockExtensionRegistry() {
        PluginExtensionRegistry registry = mock(PluginExtensionRegistry.class);
        ReflectionTestUtils.setField(lifecycle, "extensionRegistry", registry);
        return registry;
    }

    private void assertLifecycleLocksReleased() {
        PluginLifecycleLock lock = (PluginLifecycleLock) ReflectionTestUtils.getField(lifecycle, "lifecycleLock");
        assertEquals(0, lock.activeLockCount());
    }

    private void copyPluginJar(String version) throws IOException {
        Path libDir = tempDir.resolve("lib/org/pacos/test/" + version);
        Files.createDirectories(libDir);
        try (InputStream pluginJar = Objects.requireNonNull(
                getClass().getResourceAsStream("/plugin/test-jar-without-metainf.jar"),
                "Missing test resource: /plugin/test-jar-without-metainf.jar")) {
            Files.copy(pluginJar, libDir.resolve("test-" + version + ".jar"));
        }
    }

    private void stubEmptyPluginContext(ApplicationContext context) {
        when(context.getBeansOfType(WindowConfig.class)).thenReturn(Collections.emptyMap());
        when(context.getBeansOfType(SettingTab.class)).thenReturn(Collections.emptyMap());
        when(context.getBeansOfType(VariableProvider.class)).thenReturn(Collections.emptyMap());
        when(context.getBeansOfType(PluginListener.class)).thenReturn(Collections.emptyMap());
        when(context.getBeansOfType(RequestHandler.class)).thenReturn(Collections.emptyMap());
        when(context.getBean(RequestMappingInfoHandlerMapping.class)).thenReturn(mock(RequestMappingInfoHandlerMapping.class));
        when(context.getBean(RequestMappingHandlerAdapter.class)).thenReturn(mock(RequestMappingHandlerAdapter.class));
    }

    private PluginDTO createPlugin(String version) {
        PluginDTO pluginDTO = new PluginDTO();
        pluginDTO.setArtifactName("test");
        pluginDTO.setGroupId("org.pacos");
        pluginDTO.setVersion(version);
        return pluginDTO;
    }
}
