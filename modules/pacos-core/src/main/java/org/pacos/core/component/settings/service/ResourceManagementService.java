package org.pacos.core.component.settings.service;

import com.vaadin.flow.server.VaadinSession;
import org.pacos.base.component.tab.EditorTabLimit;
import org.pacos.base.session.UserSession;
import org.pacos.core.component.registry.proxy.RegistryProxy;
import org.pacos.core.component.registry.service.RegistryName;
import org.pacos.core.component.security.domain.Role;
import org.springframework.stereotype.Service;

/** System configuration for live editor resource limits. */
@Service
public class ResourceManagementService {

    private final RegistryProxy registry;

    public ResourceManagementService(RegistryProxy registry) {
        this.registry = registry;
    }

    public int maximumOpenTabs() {
        return registry.getMaximumOpenEditorTabs();
    }

    public static boolean canManage(UserSession session) {
        return session != null && session.getUser() != null && !session.getUser().isGuestSession()
                && (session.getUser().isAdminSession() || session.hasRole(Role.ROOT_ROLE));
    }

    /** Authorizes and persists a new system-wide limit without closing any tabs. */
    public void saveMaximumOpenTabs(int limit) {
        VaadinSession session = VaadinSession.getCurrent();
        if (!canManage(session == null ? null : session.getAttribute(UserSession.class))) {
            throw new SecurityException("Resource management requires administrator access");
        }
        if (!EditorTabLimit.isValid(limit)) {
            throw new IllegalArgumentException("Invalid editor tab limit");
        }
        registry.saveRegistry(RegistryName.MAXIMUM_OPEN_EDITOR_TABS, Integer.toString(limit));
    }
}
