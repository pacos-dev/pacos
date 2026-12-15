package org.pacos.core.component.plugin.manager.runtime;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.pacos.base.listener.PluginDependencyShutdownPreparation;
import org.pacos.base.listener.PluginListener;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationContext;

public final class LegacyPluginNotifications {

    private static final Logger LOG = LoggerFactory.getLogger(LegacyPluginNotifications.class);

    private final ApplicationContext context;
    private final Set<PluginListener> listeners;

    public LegacyPluginNotifications(ApplicationContext context) {
        this.context = context;
        this.listeners = context == null ? Set.of() : Set.copyOf(context.getBeansOfType(PluginListener.class).values());
    }

    public Set<PluginListener> listeners() {
        return listeners;
    }

    public void initialized(LegacyPluginNotifications target) {
        notifyListeners(target, true);
    }

    public void removed(LegacyPluginNotifications target) {
        notifyListeners(target, false);
    }

    private void notifyListeners(LegacyPluginNotifications target, boolean initialized) {
        if (target.context == null) {
            if (!listeners.isEmpty()) {
                LOG.warn("Skipping legacy notification for context-independent activation");
            }
            return;
        }
        for (PluginListener listener : listeners) {
            try {
                if (initialized) {
                    listener.pluginInitialized(target.context);
                } else {
                    listener.pluginRemoved(target.context);
                }
            } catch (Exception failure) {
                LOG.error("Legacy plugin notification failed", failure);
            }
        }
    }

    public List<RuntimeException> prepareDependency(LegacyPluginNotifications target) {
        List<RuntimeException> failures = new ArrayList<>();
        if (context == null || context == target.context) {
            return failures;
        }
        try {
            var hooks = context.getBeansOfType(PluginDependencyShutdownPreparation.class);
            if (target.context == null && !hooks.isEmpty()) {
                failures.add(new IllegalStateException("Legacy dependency consumer cannot prepare an isolated activation"));
                return failures;
            }
            hooks.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry -> {
                try {
                    entry.getValue().prepareForDependencyShutdown(target.context);
                } catch (RuntimeException failure) {
                    failures.add(new IllegalStateException("Dependency preparation failed: " + entry.getKey(), failure));
                }
            });
        } catch (RuntimeException failure) {
            failures.add(failure);
        }
        return failures;
    }
}
