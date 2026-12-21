package org.pacos.runtime.spring;

import com.vaadin.flow.server.RequestHandler;
import jakarta.servlet.ServletConfig;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.pacos.base.api.PublicApiDocumentation;
import org.pacos.base.api.RequiresApiPermission;
import org.pacos.base.automation.AutomationExecutionListener;
import org.pacos.base.automation.AutomationExtensions;
import org.pacos.base.automation.AutomationPluginListener;
import org.pacos.base.automation.ExecutableBlock;
import org.pacos.base.component.setting.SettingTab;
import org.pacos.base.listener.PluginDependencyShutdownPreparation;
import org.pacos.base.listener.PluginListener;
import org.pacos.base.listener.PluginShutdownPreparation;
import org.pacos.base.window.DesktopWindow;
import org.pacos.base.window.config.WindowConfig;
import org.pacos.core.component.plugin.manager.runtime.ApiRequestAccess;
import org.pacos.core.component.plugin.manager.runtime.InitializablePluginRuntime;
import org.pacos.core.component.plugin.manager.runtime.PluginActivationListener;
import org.pacos.core.component.plugin.manager.runtime.PluginActivationShutdownPreparation;
import org.pacos.core.component.plugin.manager.runtime.PluginExtensions;
import org.pacos.core.component.plugin.manager.runtime.PluginHttpEndpoint;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.context.support.ServletContextScope;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.DispatcherServlet;
import org.springframework.web.servlet.HandlerExecutionChain;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import org.vaadin.addons.variablefield.provider.VariableProvider;

/** Loaded with the plugin's private Spring libraries, never with the host's context. */
public final class IsolatedSpringRuntime implements InitializablePluginRuntime, PluginHttpEndpoint {

    private final PrivateServletConfig servletConfig;
    private final AnnotationConfigWebApplicationContext context;
    private final DispatcherServlet dispatcher;
    private final String pluginName;
    private final String[] profiles;
    private final Map<Class<?>, Object> services;
    private boolean initializationAttempted;
    private boolean applicationScopeClosed;
    private boolean dispatcherClosed;
    private boolean contextClosed;

    public IsolatedSpringRuntime(ServletConfig config, String pluginName, String[] profiles,
                                 Map<Class<?>, Object> services) {
        servletConfig = new PrivateServletConfig(config, getClass().getClassLoader());
        context = new AnnotationConfigWebApplicationContext();
        this.pluginName = pluginName;
        this.profiles = profiles.clone();
        this.services = Map.copyOf(services);
        dispatcher = new DispatcherServlet(context) {
            @Override
            protected HandlerExecutionChain getHandler(HttpServletRequest request) throws Exception {
                HandlerExecutionChain chain = super.getHandler(request);
                if (chain != null) {
                    chain.addInterceptor(0, new HandlerInterceptor() {
                        @Override
                        public boolean preHandle(HttpServletRequest incoming, HttpServletResponse response,
                                                 Object handler) throws Exception {
                            var permission = handler instanceof HandlerMethod method
                                    ? method.getMethodAnnotation(RequiresApiPermission.class) : null;
                            boolean documentation = handler instanceof HandlerMethod method
                                    && method.hasMethodAnnotation(PublicApiDocumentation.class);
                            int status = ApiRequestAccess.status(incoming,
                                    permission == null ? null : permission.value(), documentation);
                            if (status != HttpServletResponse.SC_OK) {
                                response.sendError(status);
                                return false;
                            }
                            return true;
                        }
                    });
                }
                return chain;
            }
        };
        dispatcher.setPublishContext(false);
    }

    @Override
    public void initialize() throws Exception {
        if (initializationAttempted) {
            throw new IllegalStateException("Runtime initialization already attempted");
        }
        initializationAttempted = true;
        context.setClassLoader(getClass().getClassLoader());
        context.setServletContext(servletConfig.getServletContext());
        context.setServletConfig(servletConfig);
        context.getEnvironment().setActiveProfiles(profiles);
        context.addBeanFactoryPostProcessor(factory -> services.forEach(
                (type, service) -> factory.registerSingleton(type.getName(), type.cast(service))));
        context.register(MvcConfiguration.class);
        context.scan("org.pacos.plugin." + pluginName + ".config");
        context.refresh();
        rejectLegacyContextConsumers();
        dispatcher.init(servletConfig);
    }

    private void rejectLegacyContextConsumers() {
        if (!context.getBeansOfType(PluginListener.class).isEmpty()
                || !context.getBeansOfType(PluginDependencyShutdownPreparation.class).isEmpty()) {
            throw new IllegalStateException("Legacy Spring context consumers are not supported in isolated runtimes");
        }
    }

    @Override
    public PluginExtensions discoverExtensions() {
        return new PluginExtensions(new HashSet<>(context.getBeansOfType(WindowConfig.class).values()),
                new HashSet<>(context.getBeansOfType(SettingTab.class).values()),
                new HashSet<>(context.getBeansOfType(VariableProvider.class).values()),
                new HashSet<>(context.getBeansOfType(RequestHandler.class).values()));
    }

    @Override
    public <T extends WindowConfig> T resolveWindowConfig(Class<T> type) {
        return context.getBean(type);
    }

    @Override
    public DesktopWindow createWindow(WindowConfig config) {
        return context.getAutowireCapableBeanFactory().createBean(config.activatorClass());
    }

    @Override
    public PluginHttpEndpoint httpEndpoint() {
        return this;
    }

    @Override
    public boolean configured() {
        return !mapping().getHandlerMethods().isEmpty();
    }

    @Override
    public boolean exposesDocumentation(String path) {
        return mapping().getHandlerMethods().keySet().stream()
                .anyMatch(info -> info.getPatternValues().contains(path));
    }

    @Override
    public boolean dispatch(HttpServletRequest request, HttpServletResponse response) throws Exception {
        var scopedRequest = new PrivateServletRequest(request, servletConfig.getServletContext());
        if (mapping().getHandler(scopedRequest) == null) {
            return false;
        }
        dispatcher.service(scopedRequest, response);
        return true;
    }

    private RequestMappingHandlerMapping mapping() {
        return context.getBean(RequestMappingHandlerMapping.class);
    }

    @Override
    public Set<PluginActivationListener> activationListeners() {
        return Set.copyOf(context.getBeansOfType(PluginActivationListener.class).values());
    }

    @Override
    public Map<String, PluginActivationShutdownPreparation> dependencyPreparations() {
        return Map.copyOf(context.getBeansOfType(PluginActivationShutdownPreparation.class));
    }

    @Override
    public AutomationExtensions discoverAutomationExtensions() {
        var blocks = new ArrayList<ExecutableBlock<?>>();
        for (ExecutableBlock<?> block : context.getBeansOfType(ExecutableBlock.class).values()) {
            blocks.add(block);
        }
        return new AutomationExtensions(blocks,
                List.copyOf(context.getBeansOfType(AutomationExecutionListener.class).values()));
    }

    @Override
    public Set<AutomationPluginListener> automationListeners() {
        return Set.copyOf(context.getBeansOfType(AutomationPluginListener.class).values());
    }

    @Override
    public void prepareForShutdown() {
        if (!context.isActive()) {
            return;
        }
        var failures = new ArrayList<RuntimeException>();
        context.getBeansOfType(PluginShutdownPreparation.class).entrySet().stream()
                .sorted(Map.Entry.comparingByKey()).forEach(entry -> {
                    try {
                        entry.getValue().prepareForShutdown();
                    } catch (RuntimeException failure) {
                        failures.add(new IllegalStateException("Plugin shutdown preparation failed: " + entry.getKey(),
                                failure));
                    }
                });
        if (!failures.isEmpty()) {
            var failure = new IllegalStateException("Plugin resources could not be released");
            failures.forEach(failure::addSuppressed);
            throw failure;
        }
    }

    @Override
    public void close() {
        if (!applicationScopeClosed) {
            var scope = servletConfig.getServletContext().getAttribute(ServletContextScope.class.getName());
            if (scope instanceof ServletContextScope applicationScope) {
                applicationScope.destroy();
            }
            applicationScopeClosed = true;
        }
        if (!dispatcherClosed) {
            if (dispatcher.getServletConfig() != null) {
                dispatcher.destroy();
            }
            dispatcherClosed = true;
        }
        if (!contextClosed) {
            context.close();
            contextClosed = true;
        }
        deregisterOwnedDrivers();
        servletConfig.clear();
    }

    // The first traversal intentionally triggers JDBC driver visibility checks,
    // which may register additional plugin-owned drivers.
    // The second traversal deregisters those drivers and prevents classloader retention.
    @SuppressWarnings("java:S2201")
    private void deregisterOwnedDrivers() {
        ClassLoader owner = getClass().getClassLoader();
        DriverManager.drivers().toList();
        for (var driver : DriverManager.drivers().filter(candidate -> candidate.getClass().getClassLoader() == owner).toList()) {
            try {
                DriverManager.deregisterDriver(driver);
            } catch (SQLException failure) {
                throw new IllegalStateException("Could not release plugin JDBC driver", failure);
            }
        }
    }

    @Configuration(proxyBeanMethods = false)
    @EnableWebMvc
    public static class MvcConfiguration {
    }
}
