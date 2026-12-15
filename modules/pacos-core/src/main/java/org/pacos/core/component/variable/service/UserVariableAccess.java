package org.pacos.core.component.variable.service;

import com.vaadin.flow.server.VaadinSession;
import org.pacos.base.session.UserDTO;
import org.pacos.base.session.UserSession;

/**
 * Personal variables belong to registered accounts. The anonymous Guest identity
 * is shared across preview sessions and must never initialize or modify them.
 * Non-UI platform operations do not have a Vaadin session.
 */
final class UserVariableAccess {

    private UserVariableAccess() {
    }

    static boolean isGuestSession() {
        VaadinSession vaadin = VaadinSession.getCurrent();
        UserSession session = vaadin == null ? null : vaadin.getAttribute(UserSession.class);
        return session != null && session.getUser() != null && session.getUser().isGuestSession();
    }

    static boolean isGuestAccount(Integer userId) {
        return userId != null && userId == UserDTO.GUEST_ID;
    }

    static void requireWritableSession() {
        if (isGuestSession()) {
            throw new IllegalStateException("Guest sessions cannot persist personal variables");
        }
    }

    static void requireWritableAccount(Integer userId) {
        requireWritableSession();
        if (isGuestAccount(userId)) {
            throw new IllegalStateException("Guest accounts cannot persist personal variables");
        }
    }
}
