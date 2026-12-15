package org.pacos.core.component.token.service;

import com.vaadin.flow.server.VaadinSession;
import org.pacos.base.exception.PacosException;
import org.pacos.base.security.Permission;
import org.pacos.base.session.UserSession;

/** Enforces existing administrative permissions at interactive token action boundaries. */
final class TokenManagementAccess {

    private TokenManagementAccess() {
    }

    static void require(Permission permission) {
        UserSession actor = VaadinSession.getCurrent() == null ? null : UserSession.getCurrent();
        if (actor == null || !actor.hasPermission(permission)) {
            throw new PacosException("Token management permission required");
        }
    }
}
