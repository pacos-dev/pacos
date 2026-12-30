package org.pacos.base.component.statusbar;

import com.vaadin.flow.shared.Registration;

import org.pacos.base.session.UserSession;

/** Plugin-provided desktop toolbar extension discovered by the platform. */
public interface StatusBarExtension {

    /** Returns a stable identifier unique within the owning plugin. */
    String getId();

    /** Returns whether the current session is authorized to access this extension. */
    boolean isAllowed(UserSession session);

    /** Returns the current presentation state for the authorized session. */
    StatusBarState getState(UserSession session);

    /** Registers a state invalidation listener, removable during runtime shutdown. */
    Registration addStateChangeListener(Runnable listener);

    /** Creates fresh content for each opening under the authorized UI session. */
    StatusBarContent createContent(UserSession session);
}
