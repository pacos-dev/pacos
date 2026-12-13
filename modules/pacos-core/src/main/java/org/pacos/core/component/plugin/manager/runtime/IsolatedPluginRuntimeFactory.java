package org.pacos.core.component.plugin.manager.runtime;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

import jakarta.servlet.ServletConfig;

import org.pacos.base.component.tab.TabSheetStateStore;
import org.pacos.base.component.workbench.WorkbenchStateStore;
import org.pacos.base.credential.CredentialService;
import org.pacos.base.security.SecretEncryptionService;
import org.pacos.base.variable.VariableProcessor;
import org.pacos.core.component.credential.service.CredentialVaultService;
import org.pacos.core.component.credential.service.PluginCredentialService;
import org.pacos.core.component.plugin.dto.PluginDTO;
import org.pacos.core.component.plugin.manager.data.PluginJar;
import org.pacos.core.component.tabsheet.service.PluginTabSheetStateStore;
import org.pacos.core.component.workbench.service.PluginWorkbenchStateStore;
import org.pacos.runtime.spring.IsolatedSpringRuntime;
import org.springframework.context.ApplicationContext;

/** Explicitly selected private-Spring factory. The host context is never passed to the plugin. */
public final class IsolatedPluginRuntimeFactory {

    private final ApplicationContext coreContext;

    public IsolatedPluginRuntimeFactory(ApplicationContext coreContext) {
        this.coreContext = Objects.requireNonNull(coreContext);
    }

    public PluginRuntime create(PluginDTO plugin, ServletConfig config) throws Exception {
        String pluginName = plugin.getArtifactName();
        var bridgeSource = IsolatedSpringRuntime.class.getProtectionDomain().getCodeSource().getLocation();
        var jar = PluginJar.isolated(plugin, bridgeSource);
        try {
            var loader = jar.getPluginClassLoader();
            var bridge = loader.loadClass(IsolatedSpringRuntime.class.getName());
            if (bridge.getClassLoader() != loader
                    || !bridgeSource.equals(bridge.getProtectionDomain().getCodeSource().getLocation())) {
                throw new IllegalStateException("Private runtime bridge must be loaded from the platform artifact");
            }
            var services = exports(pluginName);
            String[] profiles = coreContext.getEnvironment().getActiveProfiles();
            var delegate = IsolatedPluginRuntime.scoped(loader, () -> bridge.asSubclass(PluginRuntime.class)
                    .getConstructor(ServletConfig.class, String.class, String[].class, Map.class)
                    .newInstance(config, pluginName, profiles, services));
            return new IsolatedPluginRuntime(jar, loader, delegate, pluginName);
        } catch (Exception | Error failure) {
            try {
                jar.closeClassLoader();
            } catch (RuntimeException cleanupFailure) {
                failure.addSuppressed(cleanupFailure);
            }
            throw failure;
        }
    }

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
