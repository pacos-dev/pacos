package org.pacos.core.component.plugin.manager.runtime;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.pacos.base.automation.AutomationExtensions;
import org.pacos.base.automation.AutomationPluginListener;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Automation-specific discovery and lifecycle delivery, separate from desktop extensions. */
public final class AutomationRuntimeNotifications {

    private static final Logger LOG = LoggerFactory.getLogger(AutomationRuntimeNotifications.class);

    private final PluginRuntime runtime;
    private final UUID activationId;

    public AutomationRuntimeNotifications(PluginRuntime runtime, UUID activationId) {
        this.runtime = runtime;
        this.activationId = activationId;
    }

    public void initialized(AutomationRuntimeNotifications target) {
        try {
            var listeners = runtime.automationListeners();
            if (listeners.isEmpty()) {
                return;
            }
            var extensions = target.runtime.discoverAutomationExtensions();
            for (var listener : listeners) {
                notifyInitialized(listener, target.activationId, extensions);
            }
        } catch (RuntimeException failure) {
            LOG.error("Automation extension discovery failed for activation {}", target.activationId, failure);
        }
    }

    public void removed(AutomationRuntimeNotifications target) {
        try {
            for (var listener : runtime.automationListeners()) {
                notifyRemoved(listener, target.activationId);
            }
        } catch (RuntimeException failure) {
            LOG.error("Automation removal discovery failed", failure);
        }
    }

    public List<RuntimeException> prepareDependency(AutomationRuntimeNotifications target) {
        List<RuntimeException> failures = new ArrayList<>();
        try {
            for (var listener : runtime.automationListeners()) {
                prepareListener(listener, target.activationId, failures);
            }
        } catch (RuntimeException failure) {
            failures.add(failure);
        }
        return failures;
    }
    private static void notifyInitialized(AutomationPluginListener listener, UUID activationId, AutomationExtensions extensions) {
        try {
            listener.pluginInitialized(activationId, extensions);
        } catch (RuntimeException failure) {
            LOG.error("Automation registration failed for activation {}", activationId, failure);
        }
    }

    private static void notifyRemoved(AutomationPluginListener listener, UUID activationId) {
        try {
            listener.pluginRemoved(activationId);
        } catch (RuntimeException failure) {
            LOG.error("Automation removal notification failed for activation {}", activationId, failure);
        }
    }

    private static void prepareListener(AutomationPluginListener listener, UUID activationId, List<RuntimeException> failures) {
        try {
            listener.prepareForDependencyShutdown(activationId);
        } catch (RuntimeException failure) {
            failures.add(new IllegalStateException("Automation dependency shutdown failed for activation " + activationId, failure));
        }
    }
}
