package org.pacos.core.component.menu;

import com.vaadin.flow.component.AttachEvent;
import com.vaadin.flow.component.ComponentUtil;
import com.vaadin.flow.component.DetachEvent;
import com.vaadin.flow.component.html.Div;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

import org.pacos.base.component.statusbar.StatusBarExtension;
import org.pacos.base.session.UserSession;
import org.pacos.core.component.plugin.manager.PluginResource;
import org.pacos.core.component.plugin.manager.data.PluginDataLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Desktop-owned status bar. Each entry belongs to exactly one runtime activation. */
public final class StatusBar extends Div {
    private static final Logger LOG = LoggerFactory.getLogger(StatusBar.class);
    private final UserSession session;
    private final Map<StatusBarKey, StatusBarEntry> entries = new HashMap<>();

    public StatusBar(UserSession session) {
        this.session = session;
        getStyle().set("display", "flex");
    }

    @Override
    protected void onAttach(AttachEvent event) {
        super.onAttach(event);
        ComponentUtil.setData(event.getUI(), StatusBar.class, this);
        refresh();
    }

    @Override
    protected void onDetach(DetachEvent event) {
        try {
            for (StatusBarKey key : List.copyOf(entries.keySet())) {
                removeEntry(key);
            }
        } finally {
            if (ComponentUtil.getData(event.getUI(), StatusBar.class) == this) {
                ComponentUtil.setData(event.getUI(), StatusBar.class, null);
            }
            super.onDetach(event);
        }
    }

    /** Reconciles the desktop against currently admitted runtime extensions. */
    public void refresh() {
        Map<StatusBarKey, StatusBarExtension> available = new HashMap<>();
        for (PluginDataLoader owner : PluginResource.getStatusBarOwners()) {
            for (StatusBarExtension extension : owner.getStatusBarExtensions()) {
                try {
                    if (scoped(extension, () -> extension.isAllowed(session))) {
                        available.put(new StatusBarKey(owner.activationId(), scoped(extension, extension::getId)), extension);
                    }
                } catch (RuntimeException failure) {
                    LOG.warn("Status bar discovery failed for activation {}", owner.activationId(), failure);
                }
            }
        }
        for (StatusBarKey key : List.copyOf(entries.keySet())) {
            if (!available.containsKey(key)) {
                removeEntry(key);
            }
        }
        available.forEach((key, extension) -> {
            try {
                StatusBarEntry entry = entries.computeIfAbsent(key, ignored -> new StatusBarEntry(this, session, key, extension));
                entry.refresh();
            } catch (RuntimeException failure) {
                removeEntry(key);
                LOG.warn("Status bar refresh failed for {}", key, failure);
            }
        });
    }

    /** Releases all content and listeners for the retiring activation. */
    public void removeOwner(UUID owner) {
        for (StatusBarKey key : List.copyOf(entries.keySet())) {
            if (key.owner().equals(owner)) {
                removeEntry(key);
            }
        }
    }

    private void removeEntry(StatusBarKey key) {
        StatusBarEntry entry = entries.remove(key);
        if (entry != null) {
            try {
                entry.close();
            } catch (RuntimeException failure) {
                LOG.warn("Status bar cleanup failed for {}", key, failure);
            }
        }
    }

    static <T> T scoped(StatusBarExtension extension, Supplier<T> action) {
        Thread thread = Thread.currentThread();
        ClassLoader previous = thread.getContextClassLoader();
        try {
            thread.setContextClassLoader(extension.getClass().getClassLoader());
            return action.get();
        } finally {
            thread.setContextClassLoader(previous);
        }
    }

}
