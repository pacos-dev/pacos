package org.pacos.core.component.session.service;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.server.FutureAccess;
import com.vaadin.flow.server.RequestHandler;
import com.vaadin.flow.server.ServiceInitEvent;
import com.vaadin.flow.server.VaadinRequest;
import com.vaadin.flow.server.VaadinResponse;
import com.vaadin.flow.server.VaadinService;
import com.vaadin.flow.server.VaadinServiceInitListener;
import com.vaadin.flow.server.VaadinSession;
import com.vaadin.flow.shared.Registration;
import java.io.IOException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.function.Consumer;

import org.pacos.base.event.ModuleEvent;
import org.pacos.base.event.UISystem;
import org.pacos.base.session.UserSession;
import org.pacos.base.window.config.WindowConfig;
import org.pacos.base.window.manager.VariableManager;
import org.pacos.base.window.manager.WindowManager;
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
        enqueueForSessions("notify UI systems about " + event, session -> {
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
        List<VaadinSession> sessions = List.copyOf(allSessions);
        VaadinSession current = VaadinSession.getCurrent();
        boolean ownsSessionLock = current != null && current.hasLock();
        if (ownsSessionLock && sessions.stream().anyMatch(session -> session != current)) {
            throw new IllegalStateException("Plugin windows must be closed by the lifecycle worker");
        }
        List<CompletableFuture<Void>> completions = new ArrayList<>();
        for (VaadinSession session : sessions) {
            if (ownsSessionLock && session == current) {
                closePluginWindowsInSession(session, configurations);
                continue;
            }
            completions.add(schedulePluginWindowClose(session, configurations));
        }
        try {
            CompletableFuture.allOf(completions.toArray(CompletableFuture[]::new)).join();
        } catch (CompletionException exception) {
            throw new IllegalStateException("Plugin windows did not close before context shutdown", exception.getCause());
        }
    }

    /**
     * Queues cleanup under the target session lock and exposes its completion to the
     * shutdown worker. If scheduling fails, acknowledge failure only when the
     * queued task was removed before execution; otherwise await its actual result.
     */
    private static CompletableFuture<Void> schedulePluginWindowClose(
            VaadinSession session, Set<WindowConfig> configurations) {
        CompletableFuture<Void> completion = new CompletableFuture<>();
        FutureAccess access = new FutureAccess(session,
                () -> completePluginWindowClose(session, configurations, completion));
        try {
            session.getPendingAccessQueue().add(access);
        } catch (RuntimeException exception) {
            completion.completeExceptionally(exception);
            return completion;
        }
        try {
            VaadinService service = session.getService();
            service.getExecutor().execute(() -> service.ensureAccessQueuePurged(session));
        } catch (RuntimeException exception) {
            if (session.getPendingAccessQueue().remove(access)) {
                completion.completeExceptionally(exception);
            } else {
                LOG.warn("Could not wake session for plugin window shutdown; awaiting dequeued task", exception);
            }
        }
        return completion;
    }

    /** Completes the acknowledgement only after the session's managed windows are closed. */
    private static void completePluginWindowClose(VaadinSession session,
            Set<WindowConfig> configurations, CompletableFuture<Void> completion) {
        try {
            if (allSessions.contains(session)) {
                closePluginWindowsInSession(session, configurations);
            }
            completion.complete(null);
        } catch (RuntimeException exception) {
            completion.completeExceptionally(exception);
        } finally {
            if (!completion.isDone()) {
                completion.completeExceptionally(new IllegalStateException(
                        "Session window cleanup terminated without acknowledgement"));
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
     * Releases providers from every retained desktop, including invisible and
     * temporarily detached UIs. The session queue already owns the session lock;
     * UI.access would reject detached UIs and unnecessarily defer the cleanup.
     */
    public static void removeVariableProviders(Set<VariableProvider> variableProviders) {
        if (variableProviders.isEmpty()) {
            return;
        }
        enqueueForSessions("remove variable providers", session -> {
            UserSession userSession = session.getAttribute(UserSession.class);
            if (userSession == null) {
                return;
            }

            userSession.getUISystemEntries().forEach((ui, system) ->
                    removeVariableProvidersFromUi(session, ui, system, variableProviders));
        });
    }

    private static void removeVariableProvidersFromUi(VaadinSession session, UI ui, UISystem system,
            Set<VariableProvider> variableProviders) {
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
                variableProviders.forEach(provider -> removeVariableProvider(variableManager, provider));
            }

            // A detached desktop may be restored later. Its server-side manager
            // still needs cleanup, but pushing to a missing client is unnecessary.
            if (attached && ui.isVisible()) {
                pushAfterProviderRemoval(ui);
            }
        } catch (RuntimeException exception) {
            LOG.error("Failed to remove variable providers from UI {}", ui, exception);
        } finally {
            UI.setCurrent(previous);
        }
    }

    private static void removeVariableProvider(VariableManager manager, VariableProvider provider) {
        try {
            manager.removeProvider(provider);
        } catch (RuntimeException exception) {
            LOG.error("Failed to remove variable provider from a UI", exception);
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
                session.getPendingAccessQueue().add(new FutureAccess(session, () -> {
                    if (allSessions.contains(session)) {
                        try {
                            action.accept(session);
                        } catch (RuntimeException exception) {
                            LOG.error("Failed to {} for Vaadin session {}", operation, session, exception);
                        }
                    }
                }));
                VaadinService service = session.getService();
                service.getExecutor().execute(() -> service.ensureAccessQueuePurged(session));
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
            allSessions.remove(VaadinSession.getCurrent());
        }
    }

    static void sessionInitListener() {
        allSessions.add(VaadinSession.getCurrent());
        VaadinSession.getCurrent().setAttribute("initialized", LocalDateTime.now());
        LOG.info("A new Vaadin Session has been initialized {}",
                VaadinSession.getCurrent().getBrowser().getAddress());
    }
}
