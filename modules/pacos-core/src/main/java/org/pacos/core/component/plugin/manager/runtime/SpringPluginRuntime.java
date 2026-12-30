package org.pacos.core.component.plugin.manager.runtime;

import com.vaadin.flow.server.RequestHandler;
import java.net.MalformedURLException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import org.pacos.base.automation.AutomationExecutionListener;
import org.pacos.base.automation.AutomationExtensions;
import org.pacos.base.automation.AutomationPluginListener;
import org.pacos.base.automation.ExecutableBlock;
import org.pacos.base.component.setting.SettingTab;
import org.pacos.base.component.statusbar.StatusBarExtension;
import org.pacos.base.listener.PluginShutdownPreparation;
import org.pacos.base.window.DesktopWindow;
import org.pacos.base.window.config.WindowConfig;
import org.pacos.core.component.plugin.manager.PluginRequestHandler;
import org.pacos.core.component.plugin.manager.data.PluginJar;
import org.pacos.core.component.plugin.manager.data.RequestMapping;
import org.pacos.core.component.plugin.service.PluginResourceReader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.web.servlet.mvc.method.RequestMappingInfoHandlerMapping;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerAdapter;
import org.vaadin.addons.variablefield.provider.VariableProvider;

/**
 * Owns the existing shared-Spring runtime and its ordered resource release.
 */
public final class SpringPluginRuntime implements PluginRuntime {

    private static final Logger LOG = LoggerFactory.getLogger(SpringPluginRuntime.class);

    private final ApplicationContext context;
    private final PluginJar jar;
    private boolean contextClosed;

    public SpringPluginRuntime(ApplicationContext context, PluginJar jar) {
        this.context = Objects.requireNonNull(context);
        this.jar = jar;
    }

    @Override
    public PluginExtensions discoverExtensions() {
        return new PluginExtensions(
                new HashSet<>(context.getBeansOfType(WindowConfig.class).values()),
                new HashSet<>(context.getBeansOfType(SettingTab.class).values()),
                new HashSet<>(context.getBeansOfType(VariableProvider.class).values()),
                discoverRequestHandlers(),
                new HashSet<>(context.getBeansOfType(StatusBarExtension.class).values()));
    }

    private Set<RequestHandler> discoverRequestHandlers() {
        if (jar == null) {
            return Set.of();
        }
        Set<RequestHandler> handlers = new HashSet<>(context.getBeansOfType(RequestHandler.class).values());
        Set<String> resources = PluginResourceReader.readResourceList(jar);
        if (handlers.isEmpty() && !resources.isEmpty()) {
            try {
                handlers.add(new PluginRequestHandler(resources, jar.getPluginClassLoader()));
            } catch (MalformedURLException failure) {
                LOG.error("Error while creating default request handler for plugin {}", jar.getLibPath(), failure);
            }
        }
        return handlers;
    }

    @Override
    public <T extends WindowConfig> T resolveWindowConfig(Class<T> type) {
        return context.getAutowireCapableBeanFactory().getBean(type);
    }

    @Override
    public DesktopWindow createWindow(WindowConfig config) {
        return context.getAutowireCapableBeanFactory().createBean(config.activatorClass());
    }

    @Override
    public PluginHttpEndpoint httpEndpoint() {
        if (jar == null) {
            return new RequestMapping(null, null);
        }
        try {
            return new RequestMapping(context.getBean(RequestMappingInfoHandlerMapping.class),
                    context.getBean(RequestMappingHandlerAdapter.class));
        } catch (NullPointerException failure) {
            return new RequestMapping(null, null);
        }
    }

    @Override
    public Set<PermissionDefinition> discoverPermissions() {
        return PluginPermissionDiscovery.scan(context.getClassLoader());
    }

    @Override
    public Set<PluginActivationListener> activationListeners() {
        return Set.copyOf(context.getBeansOfType(PluginActivationListener.class).values());
    }

    @Override
    public Map<String, PluginActivationShutdownPreparation> dependencyPreparations() {
        return context.getBeansOfType(PluginActivationShutdownPreparation.class);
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
        List<RuntimeException> failures = new ArrayList<>();
        context.getBeansOfType(PluginShutdownPreparation.class).entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .forEach(entry -> {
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
        closeContext();
        closeArchive();
    }

    public void closeContext() {
        if (contextClosed) {
            return;
        }
        if (context instanceof ConfigurableApplicationContext configurableContext) {
            long startedAt = System.nanoTime();
            LOG.info("Closing plugin application context for {}", jar);
            configurableContext.close();
            LOG.info("Finished closing plugin application context for {} in {} ms",
                    jar, (System.nanoTime() - startedAt) / 1_000_000);
        }
        contextClosed = true;
    }

    public void closeArchive() {
        if (!contextClosed) {
            throw new IllegalStateException("Plugin context must close before archive release");
        }
        if (jar != null) {
            jar.closeClassLoader();
        }
    }
}
