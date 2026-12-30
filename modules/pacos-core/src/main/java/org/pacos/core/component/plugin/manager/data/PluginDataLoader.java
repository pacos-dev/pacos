package org.pacos.core.component.plugin.manager.data;

import com.vaadin.flow.server.RequestHandler;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.pacos.base.component.setting.SettingTab;
import org.pacos.base.component.statusbar.StatusBarExtension;
import org.pacos.base.listener.PluginListener;
import org.pacos.base.window.DesktopWindow;
import org.pacos.base.window.config.WindowConfig;
import org.pacos.core.component.plugin.manager.runtime.AutomationRuntimeNotifications;
import org.pacos.core.component.plugin.manager.runtime.LegacyPluginNotifications;
import org.pacos.core.component.plugin.manager.runtime.PermissionDefinition;
import org.pacos.core.component.plugin.manager.runtime.PluginActivation;
import org.pacos.core.component.plugin.manager.runtime.PluginActivationListener;
import org.pacos.core.component.plugin.manager.runtime.PluginHttpEndpoint;
import org.pacos.core.component.plugin.manager.runtime.PluginRuntime;
import org.pacos.core.component.plugin.manager.runtime.SpringPluginRuntime;
import org.springframework.context.ApplicationContext;
import org.vaadin.addons.variablefield.provider.VariableProvider;

/**
 * This class contains objects connected with the plugin context
 */
public class PluginDataLoader implements PluginHttpEndpoint {

    private final ApplicationContext context;
    private volatile boolean windowsClosing;
    private final PluginRuntime runtime;

    private final Set<WindowConfig> windowConfigSet;
    private final Set<SettingTab> settingsTab;
    private final Set<StatusBarExtension> statusBarExtensions;
    private final Set<VariableProvider> variableProviders;

    private final Set<RequestHandler> requestHandlers;
    private Set<RequestHandlerRegistration> requestHandlerRegistration = new HashSet<>();
    private final PluginHttpEndpoint httpEndpoint;
    private final boolean httpConfigured;
    private int activeHttpCalls;
    private final UUID activationId = UUID.randomUUID();
    private final LegacyPluginNotifications legacyNotifications;
    private final AutomationRuntimeNotifications automationNotifications;
    private final Set<PluginActivationListener> activationListeners;

    public PluginDataLoader(ApplicationContext pluginContext,
            PluginJar pluginJar
    ) {
        this(pluginContext, new SpringPluginRuntime(pluginContext, pluginJar));
    }

    public PluginDataLoader(ApplicationContext pacosContext) {
        this(pacosContext, new SpringPluginRuntime(pacosContext, null));
    }

    public PluginDataLoader(PluginRuntime runtime) {
        this(null, runtime);
    }

    private PluginDataLoader(ApplicationContext pacosContext, PluginRuntime runtime) {
        this.context = pacosContext;
        this.runtime = Objects.requireNonNull(runtime);
        this.httpEndpoint = runtime.httpEndpoint();
        this.httpConfigured = httpEndpoint != null && httpEndpoint.configured();
        var extensions = runtime.discoverExtensions();
        this.windowConfigSet = extensions.windows();
        this.settingsTab = extensions.settings();
        this.statusBarExtensions = extensions.statusBarExtensions();
        this.variableProviders = extensions.variables();
        this.requestHandlers = extensions.requestHandlers();
        this.legacyNotifications = new LegacyPluginNotifications(pacosContext);
        this.automationNotifications = new AutomationRuntimeNotifications(runtime, activationId);
        this.activationListeners = Set.copyOf(runtime.activationListeners());
    }

    public ApplicationContext context() {
        if (context == null) {
            throw new IllegalStateException("Runtime does not expose a legacy Spring application context");
        }
        return context;
    }

    public void setRequestHandlerRegistration(Set<RequestHandlerRegistration> requestHandlerRegistration) {
        this.requestHandlerRegistration = new HashSet<>(requestHandlerRegistration);
    }

    public void addRequestHandlerRegistration(RequestHandlerRegistration registration) {
        this.requestHandlerRegistration.add(registration);
    }

    public Set<RequestHandlerRegistration> getRequestHandlerRegistration() {
        return requestHandlerRegistration;
    }

    /** Returns status bar extensions owned by this activation while it accepts UI work. */
    public Set<StatusBarExtension> getStatusBarExtensions() {
        return windowsClosing ? Set.of() : statusBarExtensions;
    }

    /** Indicates whether this activation owns status bar extensions, including during shutdown. */
    public boolean hasStatusBarExtensions() {
        return !statusBarExtensions.isEmpty();
    }

    public Set<SettingTab> getSettingsTab() {
        return settingsTab;
    }

    /** Prevents new application windows while the lifecycle worker drains existing ones. */
    public synchronized void beginWindowShutdown() {
        windowsClosing = true;
    }

    /** Re-enables window creation only if shutdown was rejected before context closure. */
    public synchronized void cancelWindowShutdown() {
        windowsClosing = false;
    }

    public boolean isWindowShutdown() {
        return windowsClosing;
    }

    public <T extends WindowConfig> T resolveWindowConfig(Class<T> type) {
        requireWindowAvailable(type);
        return runtime.resolveWindowConfig(type);
    }

    public DesktopWindow createWindow(WindowConfig config) {
        requireWindowAvailable(config.getClass());
        return runtime.createWindow(config);
    }

    private void requireWindowAvailable(Class<?> configType) {
        if (windowsClosing) {
            throw new IllegalStateException("Plugin is stopping");
        }
        if (windowConfigSet.stream().noneMatch(config -> config.getClass().equals(configType))) {
            throw new IllegalArgumentException("Window configuration does not belong to this runtime: " + configType.getName());
        }
    }

    public Set<WindowConfig> getWindowConfigSet() {
        return windowConfigSet;
    }

    public Set<VariableProvider> getVariableProviders() {
        return variableProviders;
    }

    public Set<RequestHandler> getRequestHandlers() {
        return requestHandlers;
    }

    @Override
    public boolean configured() {
        return httpConfigured;
    }

    @Override
    public boolean exposesDocumentation(String path) {
        if (httpEndpoint == null || !admitHttpCall()) {
            return false;
        }
        try {
            return httpEndpoint.exposesDocumentation(path);
        } finally {
            releaseHttpCall();
        }
    }

    @Override
    public boolean dispatch(HttpServletRequest request, HttpServletResponse response) throws Exception {
        if (!admitHttpCall()) {
            response.sendError(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            return true;
        }
        try {
            return configured() && httpEndpoint.dispatch(request, response);
        } finally {
            releaseHttpCall();
        }
    }

    private synchronized boolean admitHttpCall() {
        if (windowsClosing) {
            return false;
        }
        activeHttpCalls++;
        return true;
    }

    private synchronized void releaseHttpCall() {
        activeHttpCalls--;
    }

    private synchronized void requireNoActiveHttpCalls() {
        if (activeHttpCalls != 0) {
            throw new IllegalStateException("Plugin still has active HTTP requests");
        }
    }

    public Set<PluginListener> getPluginListeners() {
        return legacyNotifications.listeners();
    }

    @Override
    public UUID activationId() {
        return activationId;
    }

    public Set<PermissionDefinition> discoverPermissions() {
        return Set.copyOf(runtime.discoverPermissions());
    }

    public Set<PluginActivationListener> activationListeners() {
        return activationListeners;
    }

    public void notifyInitialized(PluginDataLoader target) {
        legacyNotifications.initialized(target.legacyNotifications);
        notifyAutomationInitialized(target);
    }

    /** Delivers automation extensions from the given owner, including the main application context. */
    public void notifyAutomationInitialized(PluginDataLoader target) {
        automationNotifications.initialized(target.automationNotifications);
    }

    public void notifyRemoved(PluginDataLoader target) {
        legacyNotifications.removed(target.legacyNotifications);
        automationNotifications.removed(target.automationNotifications);
    }

    public List<RuntimeException> prepareDependency(PluginDataLoader target, PluginActivation activation) {
        var failures = legacyNotifications.prepareDependency(target.legacyNotifications);
        failures.addAll(automationNotifications.prepareDependency(target.automationNotifications));
        try {
            runtime.dependencyPreparations().entrySet().stream()
                    .sorted(Map.Entry.comparingByKey()).forEach(entry -> {
                        try {
                            entry.getValue().prepareForDependencyShutdown(activation);
                        } catch (RuntimeException failure) {
                            failures.add(new IllegalStateException("Activation dependency preparation failed: "
                                    + entry.getKey(), failure));
                        }
                    });
        } catch (RuntimeException failure) {
            failures.add(failure);
        }
        return failures;
    }

    /**
     * Explicit pre-unload boundary; runs before extension unregister or context
     * closure. Discover only local beans, attempt all hooks and report every
     * failure. Repeated calls intentionally reverify all resource owners.
     */
    public void prepareForShutdown() {
        requireNoActiveHttpCalls();
        runtime.prepareForShutdown();
    }

    /**
     * Runtime ownership is released only after all preceding unload phases.
     */
    public void close() {
        beginWindowShutdown();
        requireNoActiveHttpCalls();
        runtime.close();
    }
}
