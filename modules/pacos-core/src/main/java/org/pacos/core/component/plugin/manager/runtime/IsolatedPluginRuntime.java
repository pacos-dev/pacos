package org.pacos.core.component.plugin.manager.runtime;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.pacos.base.automation.AutomationExtensions;
import org.pacos.base.automation.AutomationPluginListener;
import org.pacos.base.window.DesktopWindow;
import org.pacos.base.window.config.WindowConfig;
import org.pacos.core.component.plugin.manager.PluginRequestHandler;
import org.pacos.core.component.plugin.manager.data.PluginJar;
import org.pacos.core.component.plugin.service.PluginResourceReader;

/** Host-owned lifecycle adapter. Only neutral contracts cross the Spring boundary. */
final class IsolatedPluginRuntime implements InitializablePluginRuntime, PluginHttpEndpoint {

    private final PluginJar jar;
    private final ClassLoader loader;
    private final InitializablePluginRuntime delegate;
    private final String pluginName;
    private boolean runtimeClosed;

    IsolatedPluginRuntime(PluginJar jar, ClassLoader loader, InitializablePluginRuntime delegate, String pluginName) {
        this.jar = jar;
        this.loader = loader;
        this.delegate = delegate;
        this.pluginName = pluginName;
    }

    @Override
    public void initialize() throws Exception {
        scoped(loader, () -> {
            delegate.initialize();
            return null;
        });
    }

    @Override
    public PluginExtensions discoverExtensions() {
        var extensions = scoped(loader, delegate::discoverExtensions);
        if (!extensions.requestHandlers().isEmpty()) {
            return extensions;
        }
        var resources = PluginResourceReader.readResourceList(jar);
        return resources.isEmpty() ? extensions : new PluginExtensions(extensions.windows(), extensions.settings(),
                extensions.variables(), Set.of(new PluginRequestHandler(resources, loader)), extensions.statusBarExtensions());
    }

    @Override
    public <T extends WindowConfig> T resolveWindowConfig(Class<T> type) {
        return scoped(loader, () -> delegate.resolveWindowConfig(type));
    }

    @Override
    public DesktopWindow createWindow(WindowConfig config) {
        return scoped(loader, () -> delegate.createWindow(config));
    }

    @Override
    public PluginHttpEndpoint httpEndpoint() {
        return this;
    }

    @Override
    public boolean configured() {
        return scoped(loader, () -> delegate.httpEndpoint().configured());
    }

    @Override
    public boolean exposesDocumentation(String path) {
        return scoped(loader, () -> delegate.httpEndpoint().exposesDocumentation(path));
    }

    @Override
    public boolean dispatch(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return scoped(loader, () -> delegate.httpEndpoint().dispatch(request, response));
    }

    @Override
    public Set<PermissionDefinition> discoverPermissions() {
        return scoped(loader, () -> PluginPermissionDiscovery.scanOwned(jar.getLibPath(), loader, pluginName));
    }

    @Override
    public Set<PluginActivationListener> activationListeners() {
        Set<PluginActivationListener> result = new HashSet<>();
        for (var listener : scoped(loader, delegate::activationListeners)) {
            result.add(new PluginActivationListener() {
                @Override
                public void initialized(PluginActivation activation, Set<PermissionDefinition> permissions) {
                    scoped(loader, () -> {
                        listener.initialized(activation, permissions);
                        return null;
                    });
                }

                @Override
                public void removed(PluginActivation activation) {
                    scoped(loader, () -> {
                        listener.removed(activation);
                        return null;
                    });
                }
            });
        }
        return Set.copyOf(result);
    }

    @Override
    public Map<String, PluginActivationShutdownPreparation> dependencyPreparations() {
        Map<String, PluginActivationShutdownPreparation> result = new HashMap<>();
        scoped(loader, delegate::dependencyPreparations).forEach((name, preparation) ->
                result.put(name, activation -> scoped(loader, () -> {
                    preparation.prepareForDependencyShutdown(activation);
                    return null;
                })));
        return Map.copyOf(result);
    }

    @Override
    public AutomationExtensions discoverAutomationExtensions() {
        return scoped(loader, delegate::discoverAutomationExtensions);
    }

    @Override
    public Set<AutomationPluginListener> automationListeners() {
        Set<AutomationPluginListener> result = new HashSet<>();
        for (var listener : scoped(loader, delegate::automationListeners)) {
            result.add(new AutomationPluginListener() {
                @Override
                public void pluginInitialized(UUID activationId, AutomationExtensions extensions) {
                    scoped(loader, () -> {
                        listener.pluginInitialized(activationId, extensions);
                        return null;
                    });
                }

                @Override
                public void prepareForDependencyShutdown(UUID activationId) {
                    scoped(loader, () -> {
                        listener.prepareForDependencyShutdown(activationId);
                        return null;
                    });
                }

                @Override
                public void pluginRemoved(UUID activationId) {
                    scoped(loader, () -> {
                        listener.pluginRemoved(activationId);
                        return null;
                    });
                }
            });
        }
        return Set.copyOf(result);
    }

    @Override
    public void prepareForShutdown() {
        scoped(loader, () -> {
            delegate.prepareForShutdown();
            return null;
        });
    }

    @Override
    public void close() {
        if (!runtimeClosed) {
            scoped(loader, () -> {
                delegate.close();
                return null;
            });
            runtimeClosed = true;
        }
        jar.closeClassLoader();
    }

    static <T, E extends Exception> T scoped(ClassLoader loader, ScopedCall<T, E> action) throws E {
        Thread thread = Thread.currentThread();
        ClassLoader original = thread.getContextClassLoader();
        thread.setContextClassLoader(loader);
        try {
            return action.call();
        } finally {
            thread.setContextClassLoader(original);
        }
    }

    @FunctionalInterface
    interface ScopedCall<T, E extends Exception> {
        T call() throws E;
    }
}
