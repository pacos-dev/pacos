package org.pacos.core.component.session.service;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.internal.CurrentInstance;
import com.vaadin.flow.server.FutureAccess;
import com.vaadin.flow.server.RequestHandler;
import com.vaadin.flow.server.ServiceInitEvent;
import com.vaadin.flow.server.VaadinRequest;
import com.vaadin.flow.server.VaadinResponse;
import com.vaadin.flow.server.VaadinService;
import com.vaadin.flow.server.VaadinSession;
import com.vaadin.flow.server.WebBrowser;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Consumer;

import org.config.VaadinMock;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.pacos.base.component.setting.SettingTab;
import org.pacos.base.event.ModuleEvent;
import org.pacos.base.event.UISystem;
import org.pacos.base.session.UserSession;
import org.pacos.base.window.DesktopWindow;
import org.pacos.base.window.config.WindowConfig;
import org.pacos.base.window.manager.VariableManager;
import org.pacos.base.window.manager.WindowManager;
import org.pacos.config.repository.data.AppRepository;
import org.pacos.core.component.plugin.dto.PluginDTO;
import org.pacos.core.component.plugin.manager.PluginLifecycle;
import org.pacos.core.component.plugin.manager.PluginManager;
import org.pacos.core.component.plugin.manager.PluginManager.ArtifactOperations;
import org.pacos.core.component.plugin.manager.PluginResource;
import org.pacos.core.component.plugin.manager.PluginState;
import org.pacos.core.component.plugin.manager.SwaggerUIConfigReload;
import org.pacos.core.component.plugin.manager.data.PluginShutdownTimeout;
import org.pacos.core.component.plugin.manager.data.PluginStatus;
import org.pacos.core.component.plugin.manager.type.PluginStatusEnum;
import org.pacos.core.component.plugin.service.PluginDownloadService;
import org.pacos.core.component.plugin.service.PluginDownloadState;
import org.pacos.core.component.plugin.service.PluginInstallService;
import org.pacos.core.component.plugin.service.PluginService;
import org.pacos.core.component.plugin.service.PluginUpdateService;
import org.pacos.core.component.plugin.service.PluginVersionChecker;
import org.pacos.core.component.plugin.service.data.PluginsToUpdate;
import org.pacos.core.component.plugin.view.plugin.DownloadPluginStatus;
import org.pacos.core.component.registry.proxy.RegistryProxy;
import org.pacos.core.component.registry.service.RegistryName;
import org.pacos.core.component.settings.view.PanelSettings;
import org.pacos.core.component.variable.view.config.VariableManagerImpl;
import org.pacos.core.system.service.AutoUpdateService;
import org.pacos.core.system.service.SystemUpdateService;
import org.springframework.context.ApplicationContext;
import org.springframework.test.util.ReflectionTestUtils;
import org.vaadin.addons.variablefield.data.Scope;
import org.vaadin.addons.variablefield.provider.VariableProvider;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// These concurrency tests poll real queue and executor state with deadlines while explicitly controlling worker release.
@SuppressWarnings("java:S2925")
class ServiceListenerTest {

    private final List<Runnable> wakeups = new ArrayList<>();

    @BeforeEach
    void init() {
        UISystem uiSystem = VaadinMock.mockSystem();
        assertNotNull(uiSystem);
        VaadinSession session = VaadinSession.getCurrent();
        doReturn(mock(WebBrowser.class)).when(session).getBrowser();
        doNothing().when(session).setAttribute(any(String.class), any(Object.class));
        doNothing().when(session).setAttribute(UserSession.class, null);
        VaadinService service = mock(VaadinService.class);
        when(session.getService()).thenReturn(service);
        when(session.getPendingAccessQueue()).thenReturn(new ConcurrentLinkedQueue<>());
        when(service.getExecutor()).thenReturn((Executor) wakeups::add);
    }

    @AfterEach
    void tearDown() {
        ServiceListener.allSessions.forEach(session -> {
            SessionPluginNotifications.forget(session);
            SessionAccessWakeup.forget(session);
        });
        ServiceListener.allSessions.clear();
        CurrentInstance.clearAll();
    }

    @Test
    void whenInitServiceThenAddListeners() {
        ServiceInitEvent initEvent = mock(ServiceInitEvent.class);
        VaadinService vaadinService = mock(VaadinService.class);
        when(initEvent.getSource()).thenReturn(vaadinService);
        //when
        new ServiceListener().serviceInit(initEvent);
        //then
        verify(vaadinService).addSessionInitListener(any());
        verify(vaadinService).addSessionDestroyListener(any());
    }

    @Test
    void whenInitializeSessionThenAddToStaticMap() {
        VaadinSession session = VaadinSession.getCurrent();
        //when
        ServiceListener.sessionInitListener();
        //then
        assertTrue(ServiceListener.allSessions.contains(session));
    }


    @Test
    void whenDestroySessionThenRemoveFromMap() {
        ServiceListener.sessionInitListener();
        //when
        ServiceListener.sessionDestroyListener();
        //then
        assertFalse(ServiceListener.allSessions.contains(VaadinSession.getCurrent()));
    }

    @Test
    void whenNotifyAllThenAllSessionsReceivedNotification() {
        VaadinSession session = VaadinSession.getCurrent();
        ServiceListener.sessionInitListener();
        //when
        ServiceListener.notifyAll(ModuleEvent.PLUGIN_INSTALLED, null);
        verify(UISystem.getCurrent(), never()).notify(ModuleEvent.PLUGIN_INSTALLED, null);
        assertEquals(1, wakeups.size());
        drainSessionQueue(session);

        verify(UISystem.getCurrent()).notify(ModuleEvent.PLUGIN_INSTALLED, null);
        assertTrue(ServiceListener.allSessions.contains(session));
    }

    @Test
    void whenRequestHandlerIsRegisteredThenDispatchForExistingAndNewSessionsUntilRemoval() throws Exception {
        ServiceInitEvent initEvent = mock(ServiceInitEvent.class);
        when(initEvent.getSource()).thenReturn(mock(VaadinService.class));
        new ServiceListener().serviceInit(initEvent);
        var dispatcher = ArgumentCaptor.forClass(RequestHandler.class);
        verify(initEvent).addRequestHandler(dispatcher.capture());

        VaadinSession existingSession = VaadinSession.getCurrent();
        VaadinSession newSession = mock(VaadinSession.class);
        VaadinRequest request = mock(VaadinRequest.class);
        VaadinResponse response = mock(VaadinResponse.class);
        RequestHandler handler = mock(RequestHandler.class);
        when(handler.handleRequest(any(), any(), any())).thenReturn(true);
        var registration = ServiceListener.addRequestHandler(handler);
        try {
            assertFalse(dispatcher.getValue().handleRequest(null, request, response));
            assertTrue(dispatcher.getValue().handleRequest(existingSession, request, response));
            assertTrue(dispatcher.getValue().handleRequest(newSession, request, response));
        } finally {
            registration.remove();
        }

        assertFalse(dispatcher.getValue().handleRequest(existingSession, request, response));
    }

    @Test
    void whenAddVariableProviderThenAddToVariableManager() {
        VaadinSession session = VaadinSession.getCurrent();
        ServiceListener.sessionInitListener();

        VariableProvider variableProvider = mock(VariableProvider.class);
        Set<VariableProvider> providerSet = Set.of(variableProvider);
        //when
        ServiceListener.addVariableProviders(providerSet);
        drainSessionQueue(session);
        //then
        verify(UISystem.getCurrent().getVariableManager()).addProvider(variableProvider);
    }


    @Test
    void whenRemoveVariableProviderThenRemoveFromVariableManager() {
        VaadinSession session = VaadinSession.getCurrent();
        when(session.hasLock()).thenReturn(true);
        ServiceListener.sessionInitListener();

        VariableProvider variableProvider = mock(VariableProvider.class);
        Set<VariableProvider> providerSet = Set.of(variableProvider);
        ServiceListener.removeVariableProviders(providerSet);

        verify(UISystem.getCurrent().getVariableManager()).removeProvider(variableProvider);
        verify(UI.getCurrent(), never()).access(any());
    }

    @Test
    void whenAddVariableProviderFailsThenContinueWithNextProvider() {
        VaadinSession session = VaadinSession.getCurrent();
        ServiceListener.sessionInitListener();
        VariableProvider variableProvider = mock(VariableProvider.class);
        VariableManager variableManager = UISystem.getCurrent().getVariableManager();
        doThrow(new IllegalStateException("provider registration failed"))
                .when(variableManager).addProvider(variableProvider);

        VariableProvider other = mock(VariableProvider.class);
        ServiceListener.addVariableProviders(Set.of(variableProvider, other));
        drainSessionQueue(session);

        verify(variableManager).addProvider(other);
    }

    @Test
    void whenRemovingProvidersThenIncludeDetachedAndInvisibleUiWithoutPushing() {
        VaadinSession session = VaadinSession.getCurrent();
        when(session.hasLock()).thenReturn(true);
        UserSession user = mock(UserSession.class);
        when(session.getAttribute(UserSession.class)).thenReturn(user);
        UI visible = mock(UI.class);
        UI invisible = mock(UI.class);
        UI detached = mock(UI.class);
        when(visible.getSession()).thenReturn(session);
        when(visible.isAttached()).thenReturn(true);
        when(visible.isVisible()).thenReturn(true);
        when(invisible.getSession()).thenReturn(session);
        when(invisible.isAttached()).thenReturn(true);
        UISystem visibleSystem = mock(UISystem.class);
        UISystem invisibleSystem = mock(UISystem.class);
        UISystem detachedSystem = mock(UISystem.class);
        VariableManager visibleManager = mock(VariableManager.class);
        VariableManager invisibleManager = mock(VariableManager.class);
        VariableManager detachedManager = mock(VariableManager.class);
        when(visibleSystem.getVariableManager()).thenReturn(visibleManager);
        when(invisibleSystem.getVariableManager()).thenReturn(invisibleManager);
        when(detachedSystem.getVariableManager()).thenReturn(detachedManager);
        when(user.getUISystemEntries()).thenReturn(Map.of(
                visible, visibleSystem, invisible, invisibleSystem, detached, detachedSystem));
        VariableProvider provider = mock(VariableProvider.class);
        UI previous = UI.getCurrent();
        doAnswer(invocation -> {
            assertSame(visible, UI.getCurrent());
            return null;
        }).when(visibleManager).removeProvider(provider);
        doAnswer(invocation -> {
            assertSame(invisible, UI.getCurrent());
            return null;
        }).when(invisibleManager).removeProvider(provider);
        doAnswer(invocation -> {
            assertNull(UI.getCurrent());
            return null;
        }).when(detachedManager).removeProvider(provider);
        ServiceListener.addVaadinSession(session);

        ServiceListener.removeVariableProviders(Set.of(provider));

        verify(visibleManager).removeProvider(provider);
        verify(invisibleManager).removeProvider(provider);
        verify(detachedManager).removeProvider(provider);
        verify(visible).push();
        verify(invisible, never()).push();
        verify(detached, never()).push();
        verify(visible, never()).access(any());
        verify(invisible, never()).access(any());
        verify(detached, never()).access(any());
        assertSame(previous, UI.getCurrent());
    }

    @Test
    void whenUiBelongsToAnotherSessionThenDoNotMutateItsVariableManager() {
        VaadinSession session = VaadinSession.getCurrent();
        when(session.hasLock()).thenReturn(true);
        UserSession user = mock(UserSession.class);
        when(session.getAttribute(UserSession.class)).thenReturn(user);
        UI foreignUi = mock(UI.class);
        when(foreignUi.getSession()).thenReturn(mock(VaadinSession.class));
        UISystem system = mock(UISystem.class);
        VariableManager manager = mock(VariableManager.class);
        when(system.getVariableManager()).thenReturn(manager);
        when(user.getUISystemEntries()).thenReturn(Map.of(foreignUi, system));
        VariableProvider provider = mock(VariableProvider.class);
        ServiceListener.addVaadinSession(session);

        ServiceListener.removeVariableProviders(Set.of(provider));

        verify(manager, never()).removeProvider(provider);
        verify(foreignUi, never()).push();
    }

    @Test
    void whenProviderRemovalFailsThenContinueWithOtherProvidersAndUis() {
        VaadinSession session = VaadinSession.getCurrent();
        when(session.hasLock()).thenReturn(true);
        UserSession user = mock(UserSession.class);
        when(session.getAttribute(UserSession.class)).thenReturn(user);
        UI first = mock(UI.class);
        UI second = mock(UI.class);
        UISystem firstSystem = mock(UISystem.class);
        UISystem secondSystem = mock(UISystem.class);
        VariableManager firstManager = mock(VariableManager.class);
        VariableManager secondManager = mock(VariableManager.class);
        when(firstSystem.getVariableManager()).thenReturn(firstManager);
        when(secondSystem.getVariableManager()).thenReturn(secondManager);
        when(user.getUISystemEntries()).thenReturn(Map.of(first, firstSystem, second, secondSystem));
        VariableProvider failed = mock(VariableProvider.class);
        VariableProvider other = mock(VariableProvider.class);
        doThrow(new IllegalStateException("Provider cache cleanup failed")).when(firstManager).removeProvider(failed);
        ServiceListener.addVaadinSession(session);

        Set<VariableProvider> providers = Set.of(failed, other);
        assertThrows(IllegalStateException.class, () -> ServiceListener.removeVariableProviders(providers));

        verify(firstManager).removeProvider(other);
        verify(secondManager).removeProvider(failed);
        verify(secondManager).removeProvider(other);
    }

    @Test
    void whenLifecycleWorkerRemovesProvidersThenWaitForEarlierRegistrationAndCleanup() throws Exception {
        VaadinSession session = VaadinSession.getCurrent();
        ServiceListener.addVaadinSession(session);
        VariableProvider provider = mock(VariableProvider.class);
        VariableManager manager = UISystem.getCurrent().getVariableManager();
        Set<VariableProvider> providers = Set.of(provider);
        ServiceListener.addVariableProviders(providers);

        try (var worker = Executors.newSingleThreadExecutor()) {
            var result = worker.submit(() -> ServiceListener.removeVariableProviders(providers));
            try {
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
                while (session.getPendingAccessQueue().size() < 2 && System.nanoTime() < deadline) {
                    Thread.sleep(10);
                }
                assertEquals(2, session.getPendingAccessQueue().size());
                assertFalse(result.isDone());
                verify(manager, never()).removeProvider(provider);
            } finally {
                drainSessionQueue(session);
            }
            result.get(3, TimeUnit.SECONDS);

            var order = inOrder(manager);
            order.verify(manager).addProvider(provider);
            order.verify(manager).removeProvider(provider);
        }
    }

    @Test
    void whenDetachedVariableModalRemovesProviderThenProviderIsNoLongerCalled() {
        VariableProvider provider = mock(VariableProvider.class);
        Scope scope = new Scope("plugin", 1, 'P', "gray");
        when(provider.isScopeSupported(scope.getScopeName())).thenReturn(true);
        when(provider.loadVariables(scope)).thenReturn(List.of());
        var manager = new VariableManagerImpl(Set.of(provider));
        manager.updateVariablesForScope(scope, true);
        verify(provider).loadVariables(scope);

        manager.removeProvider(provider);
        manager.updateVariablesForScope(scope, true);

        verify(provider).loadVariables(scope);
    }

    @Test
    void whenAddVaadinSessionThenIsExtended() {
        //when
        ServiceListener.addVaadinSession(VaadinSession.getCurrent());
        //then
        assertTrue(ServiceListener.allSessions.contains(VaadinSession.getCurrent()));
    }

    @Test
    void whenAutomaticUpdateIsSlowThenBothSessionsRespondAndPluginStopsWhileFirstSessionIsBusy() throws Exception {
        var firstEvents = new LinkedBlockingQueue<PluginStatusEnum>();
        var secondEvents = new LinkedBlockingQueue<PluginStatusEnum>();
        var downloadStarted = new CountDownLatch(1);
        var releaseDownload = new CountDownLatch(1);
        try (var accessExecutor = Executors.newFixedThreadPool(2);
             var updateExecutor = Executors.newSingleThreadExecutor();
             var lifecycleExecutor = Executors.newSingleThreadExecutor()) {
            VaadinSession first = sessionWithRealLock(accessExecutor, firstEvents);
            VaadinSession second = sessionWithRealLock(accessExecutor, secondEvents);
            ServiceListener.addVaadinSession(first);
            ServiceListener.addVaadinSession(second);

            PluginDTO installed = databasePlugin("3.0");
            PluginDTO candidate = databasePlugin("3.1");
            AppRepository repository = AppRepository.pluginRepo();
            PluginState state = new PluginState();
            state.setState(installed, PluginStatusEnum.ON);
            AutoUpdateService updates = automaticUpdates(installed, candidate, repository, state, lifecycleExecutor);
            var update = updateExecutor.submit(() -> {
                try (var download = mockStatic(PluginDownloadService.class)) {
                    download.when(() -> PluginDownloadService.downloadPlugin(repository, candidate.toArtifact(), candidate))
                            .thenAnswer(invocation -> {
                                downloadStarted.countDown();
                                assertTrue(releaseDownload.await(5, TimeUnit.SECONDS));
                                return candidate;
                            });
                    return updates.updatePluginsInBackground(false).join().orElseThrow();
                }
            });
            try {
                assertTrue(downloadStarted.await(3, TimeUnit.SECONDS));
                var activity = new AtomicInteger();
                first.access(activity::incrementAndGet).get(3, TimeUnit.SECONDS);
                second.access(activity::incrementAndGet).get(3, TimeUnit.SECONDS);
                assertEquals(2, activity.get());
                assertFalse(update.isDone());

                first.lock();
                try {
                    releaseDownload.countDown();
                    assertEquals(List.of(candidate), update.get(3, TimeUnit.SECONDS).updated());
                    assertEquals(Set.of(candidate), state.getPlugins());
                    assertEquals(PluginStatusEnum.SHUTDOWN, secondEvents.poll(3, TimeUnit.SECONDS));
                    assertEquals(PluginStatusEnum.OFF, secondEvents.poll(3, TimeUnit.SECONDS));
                    assertTrue(firstEvents.isEmpty());
                } finally {
                    first.unlock();
                }
            } finally {
                releaseDownload.countDown();
            }
            assertEquals(PluginStatusEnum.SHUTDOWN, firstEvents.poll(3, TimeUnit.SECONDS));
            assertEquals(PluginStatusEnum.OFF, firstEvents.poll(3, TimeUnit.SECONDS));
        }
    }

    private static AutoUpdateService automaticUpdates(PluginDTO installed, PluginDTO candidate,
                                                      AppRepository repository, PluginState state, Executor lifecycleExecutor) {
        var lifecycle = new PluginLifecycle(mock(SwaggerUIConfigReload.class), mock(ApplicationContext.class), state);
        ReflectionTestUtils.setField(lifecycle, "pluginResource", mock(PluginResource.class));
        PluginManager manager = mock(PluginManager.class);
        ArtifactOperations operations = mock(ArtifactOperations.class);
        when(operations.stop(installed)).thenAnswer(invocation -> lifecycle.stopPlugin(installed).join());
        doAnswer(invocation -> state.removePlugin(installed)).when(operations).remove(installed);
        when(operations.start(candidate)).thenAnswer(invocation -> {
            state.setState(candidate, PluginStatusEnum.ON);
            return true;
        });
        when(manager.executeArtifactOperation(any(PluginDTO.class), any())).thenAnswer(invocation -> {
            Consumer<ArtifactOperations> action = invocation.getArgument(1);
            return CompletableFuture.runAsync(() -> action.accept(operations), lifecycleExecutor);
        });

        PluginService plugins = mock(PluginService.class);
        when(plugins.findByArtifactNameAndGroupId("database", "org.pacos.plugin")).thenReturn(List.of(installed));
        PluginVersionChecker checker = mock(PluginVersionChecker.class);
        candidate.setRepoUrl(repository.url());
        when(checker.checkPluginsToUpdate()).thenReturn(new PluginsToUpdate(List.of(candidate), java.util.Map.of(repository.url(), repository)));
        RegistryProxy registry = mock(RegistryProxy.class);
        when(registry.readBoolean(RegistryName.AUTO_UPDATE_PLUGIN_ENABLED, false)).thenReturn(true);
        var updateService = new PluginUpdateService(mock(PluginInstallService.class), manager, plugins, state);
        return new AutoUpdateService(mock(SystemUpdateService.class), checker, registry, updateService, Runnable::run);
    }

    private static PluginDTO databasePlugin(String version) {
        var plugin = new PluginDTO();
        plugin.setGroupId("org.pacos.plugin");
        plugin.setArtifactName("database");
        plugin.setVersion(version);
        return plugin;
    }

    private static VaadinSession sessionWithRealLock(Executor executor, LinkedBlockingQueue<PluginStatusEnum> events) {
        VaadinService service = mock(VaadinService.class);
        when(service.getExecutor()).thenReturn(executor);
        doCallRealMethod().when(service).ensureAccessQueuePurged(any(VaadinSession.class));
        doCallRealMethod().when(service).runPendingAccessTasks(any(VaadinSession.class));
        doCallRealMethod().when(service).accessSession(any(), any());
        VaadinSession session = new VaadinSession(service);
        ReflectionTestUtils.setField(session, "lock", new ReentrantLock());
        UserSession userSession = mock(UserSession.class);
        UISystem uiSystem = mock(UISystem.class);
        when(userSession.getUISystems()).thenReturn(List.of(uiSystem));
        doAnswer(invocation -> {
            assertTrue(session.hasLock());
            events.add(invocation.<PluginStatus>getArgument(1).pluginState());
            return null;
        }).when(uiSystem).notify(any(ModuleEvent.class), any());
        session.lock();
        try {
            session.setAttribute(UserSession.class, userSession);
        } finally {
            session.unlock();
        }
        return session;
    }

    private static void drainSessionQueue(VaadinSession session) {
        Runnable pending;
        while ((pending = session.getPendingAccessQueue().poll()) != null) {
            pending.run();
        }
    }

    @Test
    void whenClosePluginWindowsUnderSessionLockThenCloseInEachOwningUi() {
        VaadinSession session = VaadinSession.getCurrent();
        UserSession user = mock(UserSession.class);
        when(session.getAttribute(UserSession.class)).thenReturn(user);
        when(session.hasLock()).thenReturn(true);
        UI first = mock(UI.class);
        UI second = mock(UI.class);
        UISystem firstSystem = mock(UISystem.class);
        UISystem secondSystem = mock(UISystem.class);
        WindowManager firstManager = mock(WindowManager.class);
        WindowManager secondManager = mock(WindowManager.class);
        when(user.getUISystemEntries()).thenReturn(Map.of(first, firstSystem, second, secondSystem));
        when(firstSystem.getWindowManager()).thenReturn(firstManager);
        when(secondSystem.getWindowManager()).thenReturn(secondManager);
        WindowConfig config = mock(WindowConfig.class);
        when(firstManager.getAllInitializedWindows()).thenReturn(List.of());
        when(secondManager.getAllInitializedWindows()).thenReturn(List.of());
        doAnswer(call -> {
            assertSame(first, UI.getCurrent());
            return null;
        }).when(firstManager).closeAllInstances(config);
        doAnswer(call -> {
            assertSame(second, UI.getCurrent());
            return null;
        }).when(secondManager).closeAllInstances(config);
        ServiceListener.addVaadinSession(session);
        UI previous = UI.getCurrent();

        ServiceListener.closePluginWindows(Set.of(config));

        verify(firstManager).closeAllInstances(config);
        verify(secondManager).closeAllInstances(config);
        assertSame(previous, UI.getCurrent());
    }

    @Test
    void whenPluginWindowRemainsOpenThenRejectContextShutdown() {
        VaadinSession session = VaadinSession.getCurrent();
        UserSession user = mock(UserSession.class);
        when(session.getAttribute(UserSession.class)).thenReturn(user);
        when(session.hasLock()).thenReturn(true);
        UI ui = mock(UI.class);
        UISystem system = mock(UISystem.class);
        WindowManager manager = mock(WindowManager.class);
        WindowConfig config = mock(WindowConfig.class);
        DesktopWindow window = mock(DesktopWindow.class);
        when(user.getUISystemEntries()).thenReturn(Map.of(ui, system));
        when(system.getWindowManager()).thenReturn(manager);
        when(manager.getAllInitializedWindows()).thenReturn(List.of(window));
        when(window.getConfig()).thenReturn(config);
        ServiceListener.addVaadinSession(session);
        Set<WindowConfig> configurations = Set.of(config);

        assertThrows(IllegalStateException.class, () -> ServiceListener.closePluginWindows(configurations));

        verify(manager).closeAllInstances(config);
    }

    @Test
    void whenLifecycleWorkerClosesWindowsThenWaitForQueuedSessionCleanup() throws Exception {
        VaadinSession session = VaadinSession.getCurrent();
        UserSession user = mock(UserSession.class);
        UI ui = mock(UI.class);
        UISystem system = mock(UISystem.class);
        WindowManager manager = mock(WindowManager.class);
        WindowConfig config = mock(WindowConfig.class);
        when(session.getAttribute(UserSession.class)).thenReturn(user);
        when(user.getUISystemEntries()).thenReturn(Map.of(ui, system));
        when(system.getWindowManager()).thenReturn(manager);
        when(manager.getAllInitializedWindows()).thenReturn(List.of());
        CountDownLatch scheduled = new CountDownLatch(1);
        when(session.getService().getExecutor()).thenReturn((Executor) command -> scheduled.countDown());
        ServiceListener.addVaadinSession(session);

        try (var worker = Executors.newSingleThreadExecutor()) {
            var result = worker.submit(() -> ServiceListener.closePluginWindows(Set.of(config)));

            try {
                assertTrue(scheduled.await(5, TimeUnit.SECONDS));
                assertFalse(result.isDone());
                verify(manager, never()).closeAllInstances(config);
            } finally {
                drainSessionQueue(session);
            }
            result.get(5, TimeUnit.SECONDS);

            verify(manager).closeAllInstances(config);
        }
    }

    @Test
    void whenLifecycleWorkerRemovesSettingsThenAwaitCleanupInOwningUi() throws Exception {
        VaadinSession session = VaadinSession.getCurrent();
        UI ui = UI.getCurrent();
        WindowManager manager = UISystem.getCurrent().getWindowManager();
        PanelSettings settings = mock(PanelSettings.class);
        DesktopWindow other = mock(DesktopWindow.class);
        Set<SettingTab> tabs = Set.of(mock(SettingTab.class));
        when(manager.getAllInitializedWindows()).thenReturn(List.of(settings, other));
        doAnswer(invocation -> {
            assertSame(ui, UI.getCurrent());
            return null;
        }).when(settings).removePluginTabs(tabs);
        var scheduled = new CountDownLatch(1);
        when(session.getService().getExecutor()).thenReturn((Executor) command -> scheduled.countDown());
        ServiceListener.addVaadinSession(session);

        try (var worker = Executors.newSingleThreadExecutor()) {
            var result = worker.submit(() -> ServiceListener.removePluginSettings(tabs));
            try {
                assertTrue(scheduled.await(3, TimeUnit.SECONDS));
                assertFalse(result.isDone());
                verify(settings, never()).removePluginTabs(tabs);
            } finally {
                drainSessionQueue(session);
            }
            result.get(3, TimeUnit.SECONDS);
            verify(settings).removePluginTabs(tabs);
            verify(other, never()).close();
        }
    }

    @Test
    void whenSessionDisappearsBeforeCleanupEnqueueThenAcknowledgeWithoutLeavingPendingTask() throws Exception {
        VaadinSession session = VaadinSession.getCurrent();
        ServiceListener.addVaadinSession(session);
        var queue = new ConcurrentLinkedQueue<FutureAccess>();
        when(session.getPendingAccessQueue()).thenAnswer(invocation -> {
            ServiceListener.allSessions.remove(session);
            return queue;
        });
        Set<WindowConfig> configurations = Set.of(mock(WindowConfig.class));

        try (var worker = Executors.newSingleThreadExecutor()) {
            var result = worker.submit(() -> ServiceListener.closePluginWindows(configurations));
            try {
                result.get(3, TimeUnit.SECONDS);
                assertTrue(queue.isEmpty());
                assertTrue(wakeups.isEmpty());
            } finally {
                drainSessionQueue(session);
            }
        }
    }

    @Test
    void whenWindowShutdownWaiterIsInterruptedThenAwaitActualSessionCleanup() throws Exception {
        VaadinSession session = VaadinSession.getCurrent();
        UserSession user = mock(UserSession.class);
        UI ui = mock(UI.class);
        UISystem system = mock(UISystem.class);
        WindowManager manager = mock(WindowManager.class);
        WindowConfig config = mock(WindowConfig.class);
        when(session.getAttribute(UserSession.class)).thenReturn(user);
        when(user.getUISystemEntries()).thenReturn(Map.of(ui, system));
        when(system.getWindowManager()).thenReturn(manager);
        when(manager.getAllInitializedWindows()).thenReturn(List.of());
        var scheduled = new CountDownLatch(1);
        var started = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var waiter = new AtomicReference<Thread>();
        when(session.getService().getExecutor()).thenReturn((Executor) command -> scheduled.countDown());
        doAnswer(invocation -> {
            started.countDown();
            if (!release.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Test did not release window shutdown");
            }
            return null;
        }).when(manager).closeAllInstances(config);
        ServiceListener.addVaadinSession(session);

        try (var worker = Executors.newSingleThreadExecutor();
             var sessionWorker = Executors.newSingleThreadExecutor()) {
            var result = worker.submit(() -> {
                waiter.set(Thread.currentThread());
                ServiceListener.closePluginWindows(Set.of(config));
            });
            try {
                assertTrue(scheduled.await(5, TimeUnit.SECONDS));
                var cleanup = sessionWorker.submit(() -> drainSessionQueue(session));
                assertTrue(started.await(5, TimeUnit.SECONDS));
                waiter.get().interrupt();
                assertFalse(result.isDone());
                release.countDown();
                cleanup.get(5, TimeUnit.SECONDS);
                result.get(5, TimeUnit.SECONDS);
                verify(manager).closeAllInstances(config);
            } finally {
                release.countDown();
                drainSessionQueue(session);
            }
        }
    }

    @Test
    void whenWindowCleanupTerminatesAbnormallyThenFailAcknowledgement() throws InterruptedException {
        VaadinSession session = VaadinSession.getCurrent();
        UserSession user = mock(UserSession.class);
        UI ui = mock(UI.class);
        UISystem system = mock(UISystem.class);
        WindowManager manager = mock(WindowManager.class);
        WindowConfig config = mock(WindowConfig.class);
        when(session.getAttribute(UserSession.class)).thenReturn(user);
        when(user.getUISystemEntries()).thenReturn(Map.of(ui, system));
        when(system.getWindowManager()).thenReturn(manager);
        doThrow(new AssertionError("Window cleanup failed")).when(manager).closeAllInstances(config);
        var scheduled = new CountDownLatch(1);
        when(session.getService().getExecutor()).thenReturn((Executor) command -> scheduled.countDown());
        ServiceListener.addVaadinSession(session);

        try (var worker = Executors.newSingleThreadExecutor()) {
            var result = worker.submit(() -> ServiceListener.closePluginWindows(Set.of(config)));
            try {
                assertTrue(scheduled.await(5, TimeUnit.SECONDS));
            } finally {
                drainSessionQueue(session);
            }

            var failure = assertThrows(ExecutionException.class, () -> result.get(5, TimeUnit.SECONDS));

            assertEquals("Session cleanup terminated without acknowledgement",
                    failure.getCause().getCause().getMessage());
            verify(manager).closeAllInstances(config);
        }
    }

    @Test
    void whenSessionWakeupIsRejectedThenRetryPendingWindowCleanup() throws Exception {
        VaadinSession session = VaadinSession.getCurrent();
        CountDownLatch rejected = new CountDownLatch(1);
        when(session.getService().getExecutor()).thenReturn((Executor) command -> {
            rejected.countDown();
            throw new RejectedExecutionException("Session executor unavailable");
        });
        ServiceListener.addVaadinSession(session);
        WindowConfig config = mock(WindowConfig.class);

        try (var worker = Executors.newSingleThreadExecutor()) {
            var result = worker.submit(() -> ServiceListener.closePluginWindows(Set.of(config)));
            try {
                assertTrue(rejected.await(3, TimeUnit.SECONDS));
                assertFalse(result.isDone());
                assertEquals(1, session.getPendingAccessQueue().size());
                when(session.getService().getExecutor()).thenReturn((Executor) wakeups::add);
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
                while (wakeups.isEmpty() && System.nanoTime() < deadline) {
                    new SessionAccessWakeup().retryPendingAccess();
                    Thread.sleep(10);
                }
                assertEquals(1, wakeups.size());
                drainSessionQueue(session);
                result.get(3, TimeUnit.SECONDS);
            } finally {
                drainSessionQueue(session);
            }
        }
    }

    @Test
    void whenBoundedExecutorSaturatesThenAllSessionsReceiveFinalStateInOrder() throws Exception {
        CountDownLatch occupied = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        List<LinkedBlockingQueue<PluginStatusEnum>> received = new ArrayList<>();
        PluginDTO plugin = databasePlugin("3.0");

        try (var executor = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(1))) {
            executor.submit(() -> {
                occupied.countDown();
                release.await();
                return null;
            });
            try {
                assertTrue(occupied.await(3, TimeUnit.SECONDS));
                for (int i = 0; i < 40; i++) {
                    var events = new LinkedBlockingQueue<PluginStatusEnum>();
                    received.add(events);
                    ServiceListener.addVaadinSession(sessionWithRealLock(executor, events));
                }

                ServiceListener.notifyAll(ModuleEvent.PLUGIN_INSTALL_STATE_CHANGED,
                        new PluginStatus(plugin, PluginStatusEnum.SHUTDOWN));
                ServiceListener.notifyAll(ModuleEvent.PLUGIN_INSTALL_STATE_CHANGED,
                        new PluginStatus(plugin, PluginStatusEnum.ON));

                assertEquals(1, executor.getQueue().size());
                assertTrue(received.stream().allMatch(LinkedBlockingQueue::isEmpty));
            } finally {
                release.countDown();
            }

            var retry = new SessionAccessWakeup();
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (received.stream().anyMatch(events -> events.size() < 2)
                    && System.nanoTime() < deadline) {
                retry.retryPendingAccess();
                Thread.sleep(10);
            }
            received.forEach(events -> assertEquals(
                    List.of(PluginStatusEnum.SHUTDOWN, PluginStatusEnum.ON), List.copyOf(events)));
        }
    }

    @Test
    void whenRetryWorkerStartsThenRejectedNotificationRecoversWithoutAnotherPublish() throws Exception {
        var received = new LinkedBlockingQueue<PluginStatusEnum>();
        var retry = new SessionAccessWakeup();
        try (var executor = Executors.newSingleThreadExecutor()) {
            AtomicInteger attempts = new AtomicInteger();
            VaadinSession session = sessionWithRealLock(command -> {
                if (attempts.getAndIncrement() == 0) {
                    throw new RejectedExecutionException("First wakeup rejected");
                }
                executor.execute(command);
            }, received);
            ServiceListener.addVaadinSession(session);
            ServiceListener.notifyAll(ModuleEvent.PLUGIN_INSTALL_STATE_CHANGED,
                    new PluginStatus(databasePlugin("3.0"), PluginStatusEnum.ON));
            assertTrue(received.isEmpty());

            retry.startRetryWorker();
            try {
                assertEquals(PluginStatusEnum.ON, received.poll(3, TimeUnit.SECONDS));
                assertTrue(attempts.get() >= 2);
            } finally {
                retry.stopRetryWorker();
            }
        }
    }

    @Test
    void whenDestroyedSessionHasPendingWorkThenRetrySkipsIt() {
        VaadinSession session = VaadinSession.getCurrent();
        ServiceListener.addVaadinSession(session);
        ServiceListener.notifyAll(ModuleEvent.PLUGIN_INSTALLED, null);

        ServiceListener.sessionDestroyListener();
        wakeups.clear();
        new SessionAccessWakeup().retryPendingAccess();

        assertTrue(wakeups.isEmpty());
    }

    @Test
    void whenNotificationsArriveBeforeWakeupThenScheduleOnlyOneWakeup() {
        VaadinSession session = VaadinSession.getCurrent();
        ServiceListener.addVaadinSession(session);

        ServiceListener.notifyAll(ModuleEvent.PLUGIN_INSTALLED, null);
        ServiceListener.notifyAll(ModuleEvent.PLUGIN_UNINSTALLED, null);

        assertEquals(1, wakeups.size());
        drainSessionQueue(session);
        verify(UISystem.getCurrent()).notify(ModuleEvent.PLUGIN_INSTALLED, null);
        verify(UISystem.getCurrent()).notify(ModuleEvent.PLUGIN_UNINSTALLED, null);
    }

    @Test
    void whenNotificationWakeupIsRejectedThenRetryWithoutNewNotification() {
        VaadinSession session = VaadinSession.getCurrent();
        when(session.getService().getExecutor()).thenReturn((Executor) command -> {
            throw new RejectedExecutionException("Session executor unavailable");
        });
        ServiceListener.addVaadinSession(session);

        ServiceListener.notifyAll(ModuleEvent.PLUGIN_INSTALLED, null);

        assertEquals(1, session.getPendingAccessQueue().size());
        when(session.getService().getExecutor()).thenReturn((Executor) wakeups::add);
        new SessionAccessWakeup().retryPendingAccess();
        assertEquals(1, wakeups.size());
        drainSessionQueue(session);
        verify(UISystem.getCurrent()).notify(ModuleEvent.PLUGIN_INSTALLED, null);
    }

    @Test
    void whenProgressEventsBurstThenKeepOneQueuedBatchAndDeliverLatestDistinctStates() {
        VaadinSession session = VaadinSession.getCurrent();
        ServiceListener.addVaadinSession(session);
        PluginDTO plugin = databasePlugin("3.0");
        PluginDTO otherVersion = databasePlugin("3.1");
        PluginStatus shutdown = new PluginStatus(plugin, PluginStatusEnum.SHUTDOWN);
        PluginStatus on = new PluginStatus(plugin, PluginStatusEnum.ON);
        PluginStatus other = new PluginStatus(otherVersion, PluginStatusEnum.ON);
        PluginDownloadState downloading = new PluginDownloadState(plugin, DownloadPluginStatus.DOWNLOADING);
        PluginDownloadState finished = new PluginDownloadState(plugin, DownloadPluginStatus.FINISHED);

        for (int i = 0; i < 1_000; i++) {
            ServiceListener.notifyAll(ModuleEvent.PLUGIN_INSTALL_STATE_CHANGED, shutdown);
            ServiceListener.notifyAll(ModuleEvent.PLUGIN_INSTALL_STATE_CHANGED, on);
            ServiceListener.notifyAll(ModuleEvent.PLUGIN_INSTALL_STATE_CHANGED, other);
            ServiceListener.notifyAll(ModuleEvent.PLUGIN_DOWNLOAD_STATE_CHANGED, downloading);
            ServiceListener.notifyAll(ModuleEvent.PLUGIN_DOWNLOAD_STATE_CHANGED, finished);
        }

        assertEquals(1, session.getPendingAccessQueue().size());
        assertEquals(1, wakeups.size());
        drainSessionQueue(session);

        var order = inOrder(UISystem.getCurrent());
        order.verify(UISystem.getCurrent()).notify(ModuleEvent.PLUGIN_INSTALL_STATE_CHANGED, shutdown);
        order.verify(UISystem.getCurrent()).notify(ModuleEvent.PLUGIN_INSTALL_STATE_CHANGED, on);
        order.verify(UISystem.getCurrent()).notify(ModuleEvent.PLUGIN_INSTALL_STATE_CHANGED, other);
        order.verify(UISystem.getCurrent()).notify(ModuleEvent.PLUGIN_DOWNLOAD_STATE_CHANGED, downloading);
        order.verify(UISystem.getCurrent()).notify(ModuleEvent.PLUGIN_DOWNLOAD_STATE_CHANGED, finished);
        order.verifyNoMoreInteractions();
    }

    @Test
    void whenProgressEventsRepeatAcrossLifecycleBarrierThenPreserveOrderedNotifications() {
        VaadinSession session = VaadinSession.getCurrent();
        ServiceListener.addVaadinSession(session);
        PluginDTO plugin = databasePlugin("3.0");
        PluginStatus shutdown = new PluginStatus(plugin, PluginStatusEnum.SHUTDOWN);
        PluginStatus on = new PluginStatus(plugin, PluginStatusEnum.ON);

        ServiceListener.notifyAll(ModuleEvent.PLUGIN_INSTALL_STATE_CHANGED, shutdown);
        ServiceListener.notifyAll(ModuleEvent.PLUGIN_INSTALL_STATE_CHANGED, on);
        ServiceListener.notifyAll(ModuleEvent.PLUGIN_INSTALL_STATE_CHANGED, shutdown);
        ServiceListener.notifyAll(ModuleEvent.PLUGIN_UNINSTALLED, plugin);
        ServiceListener.notifyAll(ModuleEvent.PLUGIN_INSTALL_STATE_CHANGED, on);
        ServiceListener.notifyAll(ModuleEvent.PLUGIN_INSTALL_STATE_CHANGED, on);
        ServiceListener.notifyAll(ModuleEvent.PLUGIN_INSTALLED, plugin);

        assertEquals(4, session.getPendingAccessQueue().size());
        drainSessionQueue(session);

        var order = inOrder(UISystem.getCurrent());
        order.verify(UISystem.getCurrent()).notify(ModuleEvent.PLUGIN_INSTALL_STATE_CHANGED, on);
        order.verify(UISystem.getCurrent()).notify(ModuleEvent.PLUGIN_INSTALL_STATE_CHANGED, shutdown);
        order.verify(UISystem.getCurrent()).notify(ModuleEvent.PLUGIN_UNINSTALLED, plugin);
        order.verify(UISystem.getCurrent()).notify(ModuleEvent.PLUGIN_INSTALL_STATE_CHANGED, on);
        order.verify(UISystem.getCurrent()).notify(ModuleEvent.PLUGIN_INSTALLED, plugin);
        order.verifyNoMoreInteractions();
    }

    @Test
    void whenWindowShutdownTimesOutThenRetryJoinsOriginalSessionCleanup() throws Exception {
        VaadinSession session = VaadinSession.getCurrent();
        UserSession user = mock(UserSession.class);
        UI ui = mock(UI.class);
        UISystem system = mock(UISystem.class);
        WindowManager manager = mock(WindowManager.class);
        WindowConfig config = mock(WindowConfig.class);
        when(session.getAttribute(UserSession.class)).thenReturn(user);
        when(user.getUISystemEntries()).thenReturn(Map.of(ui, system));
        when(system.getWindowManager()).thenReturn(manager);
        when(manager.getAllInitializedWindows()).thenReturn(List.of());
        when(session.getService().getExecutor()).thenReturn((Executor) command -> {
            throw new RejectedExecutionException("Executor saturated");
        });
        ServiceListener.addVaadinSession(session);

        String property = "pacos.plugin.shutdown-timeout-ms";
        String previous = System.getProperty(property);
        var shutdown = new PluginShutdownTimeout();
        Runnable close = () -> ServiceListener.closePluginWindows(Set.of(config));
        try {
            System.setProperty(property, "100");
            var failure = assertThrows(IllegalStateException.class, () -> shutdown.run("window shutdown", close));
            assertTrue(failure.getMessage().contains("Timed out"));
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
            while (session.getPendingAccessQueue().isEmpty() && System.nanoTime() < deadline) {
                Thread.sleep(10);
            }
            assertEquals(1, session.getPendingAccessQueue().size());
            assertThrows(IllegalStateException.class, () -> shutdown.run("window shutdown", close));
            assertEquals(1, session.getPendingAccessQueue().size());
            verify(manager, never()).closeAllInstances(config);

            when(session.getService().getExecutor()).thenReturn((Executor) wakeups::add);
            new SessionAccessWakeup().retryPendingAccess();
            drainSessionQueue(session);

            System.setProperty(property, "3000");
            shutdown.run("window shutdown", close);
            verify(manager).closeAllInstances(config);
            assertTrue(session.getPendingAccessQueue().isEmpty());
        } finally {
            drainSessionQueue(session);
            if (previous == null) {
                System.clearProperty(property);
            } else {
                System.setProperty(property, previous);
            }
        }
    }


    @Test
    void whenExecutorRemainsSaturatedThenRetryRotatesAcrossWaitingSessions() {
        List<VaadinSession> sessions = new ArrayList<>();
        List<VaadinSession> attempts = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            VaadinSession session = mock(VaadinSession.class);
            VaadinService service = mock(VaadinService.class);
            when(session.getService()).thenReturn(service);
            when(session.getPendingAccessQueue()).thenReturn(new ConcurrentLinkedQueue<>());
            when(service.getExecutor()).thenReturn((Executor) command -> {
                attempts.add(session);
                throw new RejectedExecutionException("Executor saturated");
            });
            sessions.add(session);
            ServiceListener.addVaadinSession(session);
        }
        ServiceListener.notifyAll(ModuleEvent.PLUGIN_INSTALL_STATE_CHANGED,
                new PluginStatus(databasePlugin("3.0"), PluginStatusEnum.ON));
        assertEquals(sessions, attempts);
        attempts.clear();

        var retry = new SessionAccessWakeup();
        for (int i = 0; i < sessions.size(); i++) {
            retry.retryPendingAccess();
        }

        assertEquals(sessions, attempts);
        sessions.forEach(ServiceListenerTest::drainSessionQueue);
    }

}
