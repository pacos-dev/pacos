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
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.function.Consumer;

import org.pacos.base.event.ModuleEvent;
import org.pacos.base.event.UISystem;
import org.pacos.base.session.UserSession;
import org.pacos.base.window.manager.VariableManager;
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

    public static void removeVariableProviders(Set<VariableProvider> variableProviders) {
        if (variableProviders.isEmpty()) {
            return;
        }
        enqueueForSessions("schedule variable provider removal", session -> {
            UserSession userSession = session.getAttribute(UserSession.class);
            if (userSession == null) {
                return;
            }

            userSession.getUIs().forEach(ui -> {
                try {
                    ui.access(() -> removeVariableProvidersFromUi(ui, userSession, variableProviders));
                } catch (RuntimeException exception) {
                    LOG.error("Failed to schedule variable provider removal for UI {}", ui, exception);
                }
            });
        });
    }

    private static void removeVariableProvidersFromUi(UI ui, UserSession userSession,
            Set<VariableProvider> variableProviders) {
        try {
            UISystem uiSystem = userSession.getUISystem(ui);
            if (uiSystem == null) {
                return;
            }

            VariableManager variableManager = uiSystem.getVariableManager();
            if (variableManager != null) {
                variableProviders.forEach(variableProvider -> {
                    try {
                        variableManager.removeProvider(variableProvider);
                    } catch (RuntimeException exception) {
                        LOG.error("Failed to remove variable provider from a UI", exception);
                    }
                });
            }
        } catch (RuntimeException exception) {
            LOG.error("Failed to remove variable providers from UI {}", ui, exception);
        } finally {
            try {
                ui.push();
            } catch (RuntimeException exception) {
                LOG.error("Failed to push UI {} after variable provider removal", ui, exception);
            }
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
        allSessions.remove(VaadinSession.getCurrent());
        UserSessionService.destroyUserSession();
    }

    static void sessionInitListener() {
        allSessions.add(VaadinSession.getCurrent());
        VaadinSession.getCurrent().setAttribute("initialized", LocalDateTime.now());
        LOG.info("A new Vaadin Session has been initialized {}",
                VaadinSession.getCurrent().getBrowser().getAddress());
    }
}
