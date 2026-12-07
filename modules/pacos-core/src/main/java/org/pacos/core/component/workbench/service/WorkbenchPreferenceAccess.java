package org.pacos.core.component.workbench.service;

import java.util.ConcurrentModificationException;
import java.util.Objects;

import com.vaadin.flow.server.VaadinSession;
import org.springframework.stereotype.Component;

import org.pacos.base.component.workbench.WorkbenchKey;
import org.pacos.base.component.workbench.WorkbenchViewStateKey;
import org.pacos.base.session.UserSession;
import org.pacos.core.component.user.repository.UserRepository;

/** Shared ownership and revision policy for both independent preference stores. */
@Component
class WorkbenchPreferenceAccess {

    private final UserRepository users;

    WorkbenchPreferenceAccess(UserRepository users) {
        this.users = users;
    }

    /** Resolves the session owner and rejects calls without an active user. */
    UserSession requireSession() {
        UserSession session = VaadinSession.getCurrent() == null ? null : UserSession.getCurrent();
        if (session == null || session.getUser() == null) {
            throw new IllegalStateException("A user session is required for workbench preferences");
        }
        return session;
    }

    /** Serializes short preference writes using the existing user row, not a global lock. */
    void lockOwner(int userId) {
        if (users.findForWorkbenchUpdate(userId).isEmpty()) {
            throw new IllegalStateException("Workbench preference owner does not exist");
        }
    }

    static void verifyRevision(String actualRevision, String expectedRevision) {
        if (!Objects.equals(actualRevision, expectedRevision)) {
            throw new ConcurrentModificationException("Workbench preferences changed in another window");
        }
    }

    static void validateKey(WorkbenchKey key) {
        Objects.requireNonNull(key, "key");
        validateIdentifier(key.pluginId());
        validateIdentifier(key.workbenchId());
        validateIdentifier(key.workspaceId());
    }

    static void validateViewKey(WorkbenchViewStateKey key) {
        Objects.requireNonNull(key, "key");
        validateKey(key.workbench());
        validateIdentifier(key.viewId());
        validateIdentifier(key.scope());
    }

    private static void validateIdentifier(String value) {
        if (value != null && value.length() > 255) {
            throw new IllegalArgumentException("Workbench identifiers must not exceed 255 characters");
        }
    }
}
