package org.pacos.base.component.statusbar;

import com.vaadin.flow.component.Component;

/** One session-local popover content instance, owned by the platform until closed. */
public interface StatusBarContent extends AutoCloseable {

    /** Returns the component belonging exclusively to this content instance. */
    Component getComponent();

    /** Refreshes the open content under its owning UI lock. */
    default void refresh() {
    }

    /** Releases content-owned subscriptions and resources; must be idempotent. */
    @Override
    void close();
}
