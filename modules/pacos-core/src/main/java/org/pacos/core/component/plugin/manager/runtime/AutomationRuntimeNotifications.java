package org.pacos.core.component.plugin.manager.runtime;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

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
                try {
                    listener.pluginInitialized(target.activationId, extensions);
                } catch (RuntimeException failure) {
                    LOG.error("Automation registration failed for activation {}", target.activationId, failure);
                }
            }
        } catch (RuntimeException failure) {
            LOG.error("Automation extension discovery failed for activation {}", target.activationId, failure);
        }
    }

    public void removed(AutomationRuntimeNotifications target) {
        try {
            for (var listener : runtime.automationListeners()) {
                try {
                    listener.pluginRemoved(target.activationId);
                } catch (RuntimeException failure) {
                    LOG.error("Automation removal notification failed for activation {}", target.activationId, failure);
                }
            }
        } catch (RuntimeException failure) {
            LOG.error("Automation removal discovery failed", failure);
        }
    }

    public List<RuntimeException> prepareDependency(AutomationRuntimeNotifications target) {
        List<RuntimeException> failures = new ArrayList<>();
        try {
            for (var listener : runtime.automationListeners()) {
                try {
                    listener.prepareForDependencyShutdown(target.activationId);
                } catch (RuntimeException failure) {
                    failures.add(new IllegalStateException("Automation dependency shutdown failed for activation "
                            + target.activationId, failure));
                }
            }
        } catch (RuntimeException failure) {
            failures.add(failure);
        }
        return failures;
    }
}
