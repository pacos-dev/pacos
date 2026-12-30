package org.pacos.core.component.plugin.manager.runtime;

import jakarta.servlet.ServletConfig;
import jakarta.servlet.ServletContext;
import java.net.URL;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

import org.pacos.base.component.tab.TabSheetStateStore;
import org.pacos.base.component.workbench.WorkbenchStateStore;
import org.pacos.base.credential.CredentialService;
import org.pacos.base.diagnostics.ClassLoaderDiagnostics;
import org.pacos.base.security.SecretEncryptionService;
import org.pacos.base.session.UserContextProvider;
import org.pacos.base.variable.VariableProcessor;
import org.pacos.core.component.credential.service.CredentialVaultService;
import org.pacos.core.component.credential.service.PluginCredentialService;
import org.pacos.core.component.plugin.dto.PluginDTO;
import org.pacos.core.component.plugin.manager.data.PluginJar;
import org.pacos.core.component.tabsheet.service.PluginTabSheetStateStore;
import org.pacos.core.component.workbench.service.PluginWorkbenchStateStore;
import org.pacos.runtime.spring.IsolatedSpringRuntime;
import org.springframework.context.ApplicationContext;
import org.springframework.web.context.WebApplicationContext;

/** Explicitly selected private-Spring factory. The host context is never passed to the plugin. */
public final class IsolatedPluginRuntimeFactory {

    private final ApplicationContext coreContext;

    public IsolatedPluginRuntimeFactory(ApplicationContext coreContext) {
        this.coreContext = Objects.requireNonNull(coreContext);
    }

    public PluginJar archive(PluginDTO plugin) {
        return PluginJar.isolated(plugin, bridgeSource());
    }

    public InitializablePluginRuntime open(PluginDTO plugin, PluginJar jar) throws Exception {
        if (!(coreContext instanceof WebApplicationContext webContext)
                || webContext.getServletContext() == null) {
            throw new IllegalStateException("Isolated runtime requires a servlet environment");
        }
        return open(plugin, jar, new RuntimeServletConfig(plugin.getArtifactName(), webContext.getServletContext()));
    }

    // Reflective activation propagates checked failures to the lifecycle coordinator.
    @SuppressWarnings("java:S112")
    public InitializablePluginRuntime open(PluginDTO plugin, PluginJar jar, ServletConfig config) throws Exception {
        String pluginName = plugin.getArtifactName();
        var loader = jar.getPluginClassLoader();
        var bridge = loader.loadClass(IsolatedSpringRuntime.class.getName());
        if (bridge.getClassLoader() != loader
                || !bridgeSource().toURI().equals(bridge.getProtectionDomain().getCodeSource().getLocation().toURI())) {
            throw new IllegalStateException("Private runtime bridge must be loaded from the platform artifact");
        }
        var services = exports(pluginName);
        String[] profiles = coreContext.getEnvironment().getActiveProfiles();
        var delegate = IsolatedPluginRuntime.scoped(loader, () -> bridge.asSubclass(InitializablePluginRuntime.class)
                .getConstructor(ServletConfig.class, String.class, String[].class, Map.class)
                .newInstance(config, pluginName, profiles, services));
        return new IsolatedPluginRuntime(jar, loader, delegate, pluginName);
    }

    private static URL bridgeSource() {
        return IsolatedSpringRuntime.class.getProtectionDomain().getCodeSource().getLocation();
    }

    private record RuntimeServletConfig(String name, ServletContext context) implements ServletConfig {

        @Override
        public String getServletName() {
            return name;
        }

        @Override
        public ServletContext getServletContext() {
            return context;
        }

        @Override
        public String getInitParameter(String name) {
            return null;
        }

        @Override
        public Enumeration<String> getInitParameterNames() {
            return Collections.emptyEnumeration();
        }
    }

    /** Exposes only explicitly supported host service contracts through isolated runtime facades. */
    Map<Class<?>, Object> exports(String pluginName) {
        Map<Class<?>, Object> services = new HashMap<>();
        if (available(CredentialVaultService.class)) {
            services.put(CredentialService.class,
                    new PluginCredentialService(coreContext.getBean(CredentialVaultService.class), pluginName));
        }
        if (available(WorkbenchStateStore.class)) {
            services.put(WorkbenchStateStore.class,
                    new PluginWorkbenchStateStore(coreContext.getBean(WorkbenchStateStore.class), pluginName));
        }
        if (available(TabSheetStateStore.class)) {
            services.put(TabSheetStateStore.class,
                    new PluginTabSheetStateStore(coreContext.getBean(TabSheetStateStore.class), pluginName));
        }
        export(services, VariableProcessor.class);
        export(services, UserContextProvider.class);
        export(services, ClassLoaderDiagnostics.class);
        export(services, SecretEncryptionService.class);
        services.replaceAll((contract, service) ->
                HostServiceExport.expose(contract, service, coreContext.getClassLoader()));
        return Map.copyOf(services);
    }

    private <T> void export(Map<Class<?>, Object> services, Class<T> type) {
        if (available(type)) {
            services.put(type, coreContext.getBean(type));
        }
    }

    private boolean available(Class<?> type) {
        return coreContext.getBeanNamesForType(type).length > 0;
    }
}
