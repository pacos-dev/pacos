package org.pacos.core.component.session.service;

import com.vaadin.flow.component.ComponentUtil;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.server.FutureAccess;
import com.vaadin.flow.server.RequestHandler;
import com.vaadin.flow.server.ServiceInitEvent;
import com.vaadin.flow.server.VaadinRequest;
import com.vaadin.flow.server.VaadinResponse;
import com.vaadin.flow.server.VaadinServiceInitListener;
import com.vaadin.flow.server.VaadinSession;
import com.vaadin.flow.shared.Registration;
import java.io.IOException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.function.Consumer;

import org.pacos.base.component.setting.SettingTab;
import org.pacos.base.event.ModuleEvent;
import org.pacos.base.event.UISystem;
import org.pacos.base.session.UserSession;
import org.pacos.base.window.config.WindowConfig;
import org.pacos.base.window.manager.VariableManager;
import org.pacos.base.window.manager.WindowManager;
import org.pacos.core.component.menu.StatusBar;
import org.pacos.core.component.plugin.manager.data.PluginDataLoader;
import org.pacos.core.component.settings.view.PanelSettings;
import org.pacos.core.config.session.UserSessionService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.vaadin.addons.variablefield.provider.VariableProvider;

/**
 * Configured in file 'com.vaadin.flow.server.VaadinServiceInitListener' and initialized by vaadin engine
 * This class collect all vaadin session and allows operation on top of it
 */
public class ServiceListener implements VaadinServiceInitListener {

    static final Set<VaadinSession> allSessions = new CopyOnWriteArraySet<>();
    private static final CopyOnWriteArrayList<RequestHandler> pluginRequestHandlers = new CopyOnWriteArrayList<>();

    private static final Logger LOG = LoggerFactory.getLogger(ServiceListener.class);

    @Override
    public void serviceInit(ServiceInitEvent event) {
        event.addRequestHandler(ServiceListener::handlePluginRequest);
        event.getSource().addSessionInitListener(initEvent -> sessionInitListener());
        event.getSource().addSessionDestroyListener(destroyEvent -> sessionDestroyListener());
    }

    public static void notifyAll(ModuleEvent event, Object value) {
        for (VaadinSession session : allSessions) {
            try {
                if (!SessionPluginNotifications.enqueue(session, event, value,
                        notification -> notifySession(session, notification.event(), notification.value()))) {
                    SessionPluginNotifications.enqueueOrdered(session,
                            new FutureAccess(session, () -> notifySession(session, event, value)));
                }
                SessionAccessWakeup.wake(session);
            } catch (RuntimeException exception) {
                LOG.error("Failed to schedule notification about {} for Vaadin session {}", event, session, exception);
            }
        }
    }

    private static void notifySession(VaadinSession session, ModuleEvent event, Object value) {
        if (!allSessions.contains(session)) {
            return;
        }
        UserSession userSession = session.getAttribute(UserSession.class);
        if (userSession == null) {
            return;
        }
        userSession.getUISystems().forEach(uiSystem -> {
            try {
                uiSystem.notify(event, value);
            } catch (RuntimeException exception) {
                LOG.error("Failed to notify UI system about {} for Vaadin session {}", event, session, exception);
            }
        });
    }

    /**
     * Closes every matching window under its session lock before plugin context shutdown.
     * During plugin unload, runs on a daemon shutdown worker managed by
     * PluginShutdownTimeout, not on the lifecycle coordinator. Window changes
     * execute under their owning Vaadin session locks. The lifecycle cursor
     * bounds its wait; this method does not abandon queued or running cleanup.
     * Never wait on other sessions from a UI request.
     */
    public static void closePluginWindows(Set<WindowConfig> configurations) {
        if (configurations.isEmpty()) {
            return;
        }
        awaitSessionCleanup("Plugin windows did not close before context shutdown",
                session -> closePluginWindowsInSession(session, configurations));
    }

    /**
     * The teardown worker waits for all owning sessions. Queued and running
     * cleanups remain owned by the teardown cursor even if its caller times out.
     */
    private static void awaitSessionCleanup(String failureMessage, Consumer<VaadinSession> cleanup) {
        List<VaadinSession> sessions = List.copyOf(allSessions);
        VaadinSession current = VaadinSession.getCurrent();
        boolean ownsSessionLock = current != null && current.hasLock();
        if (ownsSessionLock && sessions.stream().anyMatch(session -> session != current)) {
            throw new IllegalStateException("Plugin session cleanup must run on the lifecycle worker");
        }
        List<CompletableFuture<Void>> completions = new ArrayList<>();
        for (VaadinSession session : sessions) {
            if (ownsSessionLock && session == current) {
                cleanup.accept(session);
                continue;
            }
            completions.add(scheduleSessionCleanup(session, cleanup));
        }
        try {
            CompletableFuture.allOf(completions.toArray(CompletableFuture[]::new)).join();
        } catch (CompletionException exception) {
            throw new IllegalStateException(failureMessage, exception.getCause());
        }
    }

    private static CompletableFuture<Void> scheduleSessionCleanup(
            VaadinSession session, Consumer<VaadinSession> cleanup) {
        CompletableFuture<Void> completion = new CompletableFuture<>();
        FutureAccess access = new FutureAccess(session,
                () -> completeSessionCleanup(session, cleanup, completion));
        try {
            SessionPluginNotifications.enqueueOrdered(session, access);
        } catch (RuntimeException exception) {
            completion.completeExceptionally(exception);
            return completion;
        }
        // The session may have been destroyed after taking the session snapshot.
        // If it has already dequeued the task, let that task acknowledge cleanup.
        if (!allSessions.contains(session)) {
            if (session.getPendingAccessQueue().remove(access)) {
                completion.complete(null);
            }
            return completion;
        }
        try {
            SessionAccessWakeup.wake(session);
        } catch (RuntimeException exception) {
            if (session.getPendingAccessQueue().remove(access)) {
                completion.completeExceptionally(exception);
            } else {
                LOG.warn("Could not wake session for plugin shutdown; awaiting dequeued task", exception);
            }
        }
        return completion;
    }

    private static void completeSessionCleanup(VaadinSession session,
            Consumer<VaadinSession> cleanup, CompletableFuture<Void> completion) {
        try {
            if (allSessions.contains(session)) {
                cleanup.accept(session);
            }
            completion.complete(null);
        } catch (RuntimeException exception) {
            completion.completeExceptionally(exception);
        } finally {
            if (!completion.isDone()) {
                completion.completeExceptionally(new IllegalStateException(
                        "Session cleanup terminated without acknowledgement"));
            }
        }
    }

    private static void closePluginWindowsInSession(VaadinSession session, Set<WindowConfig> configurations) {
        UserSession user = session.getAttribute(UserSession.class);
        if (user == null) {
            return;
        }
        UI previous = UI.getCurrent();
        try {
            user.getUISystemEntries().forEach((ui, system) -> {
                UI.setCurrent(ui);
                WindowManager manager = system.getWindowManager();
                if (manager == null) {
                    return;
                }
                for (WindowConfig configuration : configurations) {
                    manager.closeAllInstances(configuration);
                    if (manager.getAllInitializedWindows().stream()
                            .anyMatch(window -> configuration.equals(window.getConfig()))) {
                        throw new IllegalStateException("Plugin window could not be closed");
                    }
                    system.notify(ModuleEvent.MODULE_REMOVED, configuration);
                }
            });
        } finally {
            UI.setCurrent(previous);
        }
    }

    /** Refreshes desktop status bars without capturing plugin-owned objects in queued tasks. */
    public static void refreshStatusBars() {
        enqueueForSessions("refresh status bars", session -> {
            UI previous = UI.getCurrent();
            try {
                session.getUIs().forEach(ui -> {
                    UI.setCurrent(ui);
                    StatusBar bar = ComponentUtil.getData(ui, StatusBar.class);
                    if (bar != null) {
                        bar.refresh();
                    }
                });
            } finally {
                UI.setCurrent(previous);
            }
        });
    }

    /** Schedules an invalidation only for the UI owning the extension subscription. */
    public static void refreshStatusBar(UI target) {
        enqueueForSessions("refresh status bar", session -> {
            if (!session.getUIs().contains(target)) {
                return;
            }
            UI previous = UI.getCurrent();
            try {
                UI.setCurrent(target);
                StatusBar bar = ComponentUtil.getData(target, StatusBar.class);
                if (bar != null) {
                    bar.refresh();
                }
            } finally {
                UI.setCurrent(previous);
            }
        });
    }

    /** Removes the activation's UI content before its runtime can be closed. */
    public static void removeStatusBarExtensions(PluginDataLoader owner) {
        UUID activation = owner.activationId();
        awaitSessionCleanup("Plugin status bar did not detach before context shutdown", session -> {
            UI previous = UI.getCurrent();
            try {
                session.getUIs().forEach(ui -> {
                    UI.setCurrent(ui);
                    StatusBar bar = ComponentUtil.getData(ui, StatusBar.class);
                    if (bar != null) {
                        bar.removeOwner(activation);
                    }
                });
            } finally {
                UI.setCurrent(previous);
            }
        });
    }

    public static void removePluginSettings(Set<SettingTab> tabs) {
        if (tabs.isEmpty()) {
            return;
        }
        awaitSessionCleanup("Plugin settings did not detach before context shutdown",
                session -> removePluginSettingsInSession(session, tabs));
    }

    private static void removePluginSettingsInSession(VaadinSession session, Set<SettingTab> tabs) {
        UserSession user = session.getAttribute(UserSession.class);
        if (user == null) {
            return;
        }
        UI previous = UI.getCurrent();
        try {
            user.getUISystemEntries().forEach((ui, system) -> {
                UI.setCurrent(ui);
                WindowManager manager = system.getWindowManager();
                if (manager != null) {
                    manager.getAllInitializedWindows().stream()
                            .filter(PanelSettings.class::isInstance)
                            .map(PanelSettings.class::cast)
                            .forEach(panel -> panel.removePluginTabs(tabs));
                }
            });
        } finally {
            UI.setCurrent(previous);
        }
    }

    /** Registers a plugin handler for current and future authenticated or anonymous Vaadin sessions. */
    public static Registration addRequestHandler(RequestHandler requestHandler) {
        pluginRequestHandlers.addFirst(requestHandler);
        return Registration.once(() -> removeRequestHandler(requestHandler));
    }

    public static void removeRequestHandler(RequestHandler requestHandler) {
        pluginRequestHandlers.remove(requestHandler);
    }

    private static boolean handlePluginRequest(VaadinSession session, VaadinRequest request, VaadinResponse response)
            throws IOException {
        if (session == null) {
            return false;
        }
        for (RequestHandler handler : pluginRequestHandlers) {
            if (pluginRequestHandlers.contains(handler) && handler.handleRequest(session, request, response)) {
                return true;
            }
        }
        return false;
    }

    public static void addVaadinSession(VaadinSession current) {
        allSessions.add(current);
    }

    public static void addVariableProviders(Set<VariableProvider> variableProviders) {
        if (variableProviders.isEmpty()) {
            return;
        }
        enqueueForSessions("add variable providers", session -> {
            UserSession userSession = session.getAttribute(UserSession.class);
            if (userSession == null) {
                return;
            }

            userSession.getUISystems().forEach(uiSystem -> {
                VariableManager variableManager = uiSystem.getVariableManager();
                if (variableManager == null) {
                    return;
                }
                variableProviders.forEach(variableProvider -> {
                    try {
                        variableManager.addProvider(variableProvider);
                    } catch (RuntimeException exception) {
                        LOG.error("Failed to add variable provider to a UI system", exception);
                    }
                });
            });
        });
    }

    /**
     * Releases providers from every retained desktop before closing their plugin
     * context. Runs on the teardown worker and preserves the session queue order,
     * including previously queued provider registrations.
     */
    public static void removeVariableProviders(Set<VariableProvider> variableProviders) {
        if (variableProviders.isEmpty()) {
            return;
        }
        awaitSessionCleanup("Plugin variable providers did not detach before context shutdown",
                session -> removeVariableProvidersInSession(session, variableProviders));
    }

    private static void removeVariableProvidersInSession(VaadinSession session,
            Set<VariableProvider> variableProviders) {
        UserSession userSession = session.getAttribute(UserSession.class);
        if (userSession == null) {
            return;
        }
        List<RuntimeException> failures = new ArrayList<>();
        userSession.getUISystemEntries().forEach((ui, system) ->
                removeVariableProvidersFromUi(session, ui, system, variableProviders, failures));
        if (!failures.isEmpty()) {
            IllegalStateException failure = new IllegalStateException("Variable provider cleanup failed");
            failures.forEach(failure::addSuppressed);
            throw failure;
        }
    }

    private static void removeVariableProvidersFromUi(VaadinSession session, UI ui, UISystem system,
            Set<VariableProvider> variableProviders, List<RuntimeException> failures) {
        UI previous = UI.getCurrent();
        try {
            VaadinSession owner = ui.getSession();
            if (owner != null && owner != session) {
                LOG.warn("Skipping variable provider cleanup for UI belonging to another session");
                return;
            }

            boolean attached = owner == session && ui.isAttached();
            UI.setCurrent(attached ? ui : null);
            VariableManager variableManager = system.getVariableManager();
            if (variableManager != null) {
                removeProviders(variableManager, variableProviders, failures);
            }

            // Detached desktops still need server-side cleanup, but no client push.
            if (attached && ui.isVisible()) {
                pushAfterProviderRemoval(ui);
            }
        } catch (RuntimeException exception) {
            failures.add(exception);
            LOG.error("Failed to remove variable providers from UI {}", ui, exception);
        } finally {
            UI.setCurrent(previous);
        }
    }

    private static void removeProviders(VariableManager variableManager, Set<VariableProvider> providers,
            List<RuntimeException> failures) {
        for (VariableProvider provider : providers) {
            try {
                variableManager.removeProvider(provider);
            } catch (RuntimeException exception) {
                failures.add(exception);
                LOG.error("Failed to remove variable provider from a UI", exception);
            }
        }
    }

    private static void pushAfterProviderRemoval(UI ui) {
        try {
            ui.push();
        } catch (RuntimeException exception) {
            LOG.debug("Could not push UI after variable provider removal", exception);
        }
    }

    private static void enqueueForSessions(String operation, Consumer<VaadinSession> action) {
        for (VaadinSession session : allSessions) {
            try {
                // VaadinSession.access can drain the queue on the publishing thread. Enqueue first
                // to preserve FIFO order, then let Vaadin's executor wake an idle session.
                SessionPluginNotifications.enqueueOrdered(session, new FutureAccess(session, () -> {
                    if (allSessions.contains(session)) {
                        try {
                            action.accept(session);
                        } catch (RuntimeException exception) {
                            LOG.error("Failed to {} for Vaadin session {}", operation, session, exception);
                        }
                    }
                }));
                SessionAccessWakeup.wake(session);
            } catch (RuntimeException exception) {
                LOG.error("Failed to schedule {} for Vaadin session {}", operation, session, exception);
            }
        }
    }

    static void sessionDestroyListener() {
        LOG.info("A session has been destroyed! {}", VaadinSession.getCurrent());
        try {
            UserSessionService.destroyUserSession();
        } finally {
            VaadinSession session = VaadinSession.getCurrent();
            allSessions.remove(session);
            SessionPluginNotifications.forget(session);
            SessionAccessWakeup.forget(session);
        }
    }

    static void sessionInitListener() {
        allSessions.add(VaadinSession.getCurrent());
        VaadinSession.getCurrent().setAttribute("initialized", LocalDateTime.now());
        LOG.info("A new Vaadin Session has been initialized {}",
                VaadinSession.getCurrent().getBrowser().getAddress());
    }
}
