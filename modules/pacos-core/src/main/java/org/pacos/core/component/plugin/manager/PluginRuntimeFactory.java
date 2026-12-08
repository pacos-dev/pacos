package org.pacos.core.component.plugin.manager;

import java.net.MalformedURLException;
import java.time.Duration;
import java.time.Instant;

import org.pacos.base.component.tab.TabSheetStateStore;
import org.pacos.base.component.workbench.WorkbenchStateStore;
import org.pacos.base.credential.CredentialService;
import org.pacos.core.component.credential.service.CredentialVaultService;
import org.pacos.core.component.credential.service.PluginCredentialService;
import org.pacos.core.component.plugin.manager.data.PluginJar;
import org.pacos.core.component.tabsheet.service.PluginTabSheetStateStore;
import org.pacos.core.component.workbench.service.PluginWorkbenchStateStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/**
 * Creates the isolated Spring application context used by a plugin runtime.
 */
public class PluginRuntimeFactory {

    private static final Logger LOG = LoggerFactory.getLogger(PluginRuntimeFactory.class);

    private final ApplicationContext coreContext;

    public PluginRuntimeFactory(ApplicationContext coreContext) {
        this.coreContext = coreContext;
    }

    public ConfigurableApplicationContext createContext(PluginJar pluginJar, String pluginName)
            throws MalformedURLException {
        Instant start = Instant.now();
        ConfigurableApplicationContext context =
                loadModuleContext(coreContext, pluginJar.getPluginClassLoader(), pluginName);
        Duration timeTaken = Duration.between(start, Instant.now());
        LOG.info("Plugin initialization took {} ms", timeTaken.toMillis());
        return context;
    }

    private static ConfigurableApplicationContext loadModuleContext(ApplicationContext parentContext,
                                                                    ClassLoader moduleClassLoader, String pluginName) {
        ModuleLogger moduleLogger = new ModuleLogger(pluginName);
        try {
            moduleLogger.getLogger().info("Starting module initialization: {}", pluginName);
            try (ModuleContextResource resource = new ModuleContextResource()) {
                AnnotationConfigApplicationContext moduleContext = resource.context();
                moduleContext.setClassLoader(moduleClassLoader);
                moduleContext.setParent(parentContext);
                moduleContext.scan("org.pacos.plugin." + pluginName + ".config");
                moduleContext.registerBean(RequestMappingHandlerMapping.class);
                if (parentContext.getBeanNamesForType(CredentialVaultService.class).length > 0) {
                    moduleContext.registerBean(CredentialService.class,
                            () -> new PluginCredentialService(
                                    parentContext.getBean(CredentialVaultService.class), pluginName),
                            definition -> definition.setPrimary(true));
                }
                if (parentContext.getBeanNamesForType(WorkbenchStateStore.class).length > 0) {
                    moduleContext.registerBean(WorkbenchStateStore.class,
                            () -> new PluginWorkbenchStateStore(
                                    parentContext.getBean(WorkbenchStateStore.class), pluginName),
                            definition -> definition.setPrimary(true));
                }
                if (parentContext.getBeanNamesForType(TabSheetStateStore.class).length > 0) {
                    moduleContext.registerBean(TabSheetStateStore.class,
                            () -> new PluginTabSheetStateStore(
                                    parentContext.getBean(TabSheetStateStore.class), pluginName),
                            definition -> definition.setPrimary(true));
                }
                moduleContext.refresh();
                moduleLogger.getLogger().info("Package scanning set to org.pacos.plugin.{}.config", pluginName);
                moduleLogger.getLogger().info("Module initialized successfully: {}", pluginName);
                return resource.release();
            }
        } finally {
            moduleLogger.stopLogger();
        }
    }

    private static final class ModuleContextResource implements AutoCloseable {

        private final AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
        private boolean released;

        private AnnotationConfigApplicationContext context() {
            return context;
        }

        private ConfigurableApplicationContext release() {
            released = true;
            return context;
        }

        @Override
        public void close() {
            if (!released) {
                context.close();
            }
        }
    }
}
