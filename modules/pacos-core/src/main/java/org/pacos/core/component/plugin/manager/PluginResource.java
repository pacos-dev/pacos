package org.pacos.core.component.plugin.manager;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

import org.pacos.base.component.setting.SettingTab;
import org.pacos.base.session.UserSession;
import org.pacos.base.window.FileOpenAllowed;
import org.pacos.base.window.config.FileExtensionHandler;
import org.pacos.base.window.config.WindowConfig;
import org.pacos.core.component.plugin.dto.PluginDTO;
import org.pacos.core.component.plugin.manager.data.PluginDataLoader;
import org.pacos.core.component.plugin.manager.data.PluginJar;
import org.pacos.core.component.plugin.manager.runtime.PermissionDefinition;
import org.pacos.core.component.plugin.manager.runtime.PluginActivation;
import org.pacos.core.component.plugin.manager.runtime.PluginHttpEndpoint;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationContext;
import org.vaadin.addons.variablefield.provider.VariableProvider;

/**
 * It allows static access to plugin resources such as window configuration, settings
 * It is initialized on spring context ready event
 */
public class PluginResource {

    private static final Logger LOG = LoggerFactory.getLogger(PluginResource.class);

    private final Map<PluginDTO, PluginDataLoader> pluginDataMap = new ConcurrentHashMap<>();
    private final PluginDataLoader coreData;
    private static PluginResource pluginResource;

    @SuppressWarnings("java:S3010") // PluginResource is manually instantiated; constructor initializes its static facade.
    public PluginResource(ApplicationContext coreContext) {
        coreData = new PluginDataLoader(coreContext);
        PluginResource.pluginResource = this;
    }

    public PluginDataLoader get(PluginDTO plugin) {
        return pluginDataMap.get(plugin);
    }

    /**
     * Prepares foreign consumers of the target's extensions before invoking
     * target-owned cleanup. Only opt-in local SPI beans participate. Ordinary
     * removal notifications retain their existing best-effort behavior.
     */
    public void prepareDependentsForShutdown(PluginDataLoader target) {
        var activation = pluginDataMap.entrySet().stream()
                .filter(entry -> entry.getValue() == target)
                .findFirst().map(entry -> activation(entry.getKey(), target))
                .orElseThrow(() -> new IllegalStateException("Target activation is not registered"));
        List<RuntimeException> failures = new ArrayList<>();
        failures.addAll(coreData.prepareDependency(target, activation));
        pluginDataMap.values().stream().filter(data -> data != target)
                .forEach(data -> failures.addAll(data.prepareDependency(target, activation)));
        if (!failures.isEmpty()) {
            var failure = new IllegalStateException("Plugin dependency shutdown preparation failed");
            failures.forEach(failure::addSuppressed);
            throw failure;
        }
    }

    public void remove(PluginDTO plugin) {
        PluginDataLoader removed = pluginDataMap.get(plugin);
        if (removed == null) {
            return;
        }
        var activation = activation(plugin, removed);
        pluginDataMap.values().forEach(data -> notifyRemoved(data, removed, activation));
        notifyRemoved(coreData, removed, activation);
        pluginDataMap.remove(plugin, removed);
    }

    public PluginDataLoader add(PluginDTO plugin, ApplicationContext pluginContext, PluginJar pluginJar) {
        return add(plugin, new PluginDataLoader(pluginContext, pluginJar));
    }

    public PluginDataLoader add(PluginDTO plugin, PluginDataLoader pluginData) {
        var activation = activation(plugin, pluginData);
        pluginData.notifyAutomationInitialized(coreData);
        Set<PermissionDefinition> permissions = permissionsForNotification(pluginData, coreData,
                pluginDataMap.values());
        pluginDataMap.values().stream().filter(data -> !data.isWindowShutdown())
                .forEach(data -> notifyInitialized(data, pluginData, activation, permissions));
        pluginDataMap.entrySet().stream().filter(entry -> !entry.getValue().isWindowShutdown())
                .forEach(entry -> notifyInitialized(pluginData, entry.getValue(),
                        activation(entry.getKey(), entry.getValue()),
                        permissionsForNotification(entry.getValue(), pluginData, List.of())));
        notifyInitialized(coreData, pluginData, activation, permissions);
        pluginDataMap.put(plugin, pluginData);
        return pluginData;
    }

    private static PluginActivation activation(PluginDTO plugin, PluginDataLoader data) {
        return new PluginActivation(data.activationId(), plugin.getGroupId(), plugin.getArtifactName(), plugin.getVersion());
    }

    private static Set<PermissionDefinition> permissionsForNotification(PluginDataLoader target, PluginDataLoader consumer,
                                                                       Iterable<PluginDataLoader> additionalConsumers) {
        if (consumer.activationListeners().isEmpty()) {
            boolean interested = false;
            for (var candidate : additionalConsumers) {
                if (!candidate.isWindowShutdown() && !candidate.activationListeners().isEmpty()) {
                    interested = true;
                    break;
                }
            }
            if (!interested) {
                return Set.of();
            }
        }
        try {
            return target.discoverPermissions();
        } catch (RuntimeException failure) {
            LOG.error("Permission discovery failed for activation {}", target.activationId(), failure);
            return Set.of();
        }
    }

    private static void notifyInitialized(PluginDataLoader consumer, PluginDataLoader target,
                                          PluginActivation activation, Set<PermissionDefinition> permissions) {
        consumer.notifyInitialized(target);
        consumer.activationListeners().forEach(listener -> {
            try {
                listener.initialized(activation, permissions);
            } catch (Exception failure) {
                LOG.error("Activation initialization notification failed", failure);
            }
        });
    }

    private static void notifyRemoved(PluginDataLoader consumer, PluginDataLoader target, PluginActivation activation) {
        consumer.notifyRemoved(target);
        consumer.activationListeners().forEach(listener -> {
            try {
                listener.removed(activation);
            } catch (Exception failure) {
                LOG.error("Activation removal notification failed", failure);
            }
        });
    }

    public static Set<SettingTab> loadAvailableSettingTabs(UserSession session) {
        return getAllData().stream().filter(data -> !data.isWindowShutdown()).map(PluginDataLoader::getSettingsTab)
                .flatMap(Set::stream)
                .filter(settingTab -> {
                    try {
                        return settingTab.shouldBeDisplayed(session);
                    } catch (Exception e) {
                        LOG.error("Failed to load setting tab {}", e.getMessage());
                        return false;
                    }
                })
                .collect(Collectors.toSet());
    }

    /** Returns active runtime owners for desktop status bar discovery. */
    public static Set<PluginDataLoader> getStatusBarOwners() {
        return getAllData().stream().filter(data -> !data.getStatusBarExtensions().isEmpty())
                .collect(Collectors.toSet());
    }

    public static Set<WindowConfig> getAllWindowConfig() {
        return getAllData().stream().filter(data -> !data.isWindowShutdown())
                .map(PluginDataLoader::getWindowConfigSet)
                .flatMap(Set::stream).collect(Collectors.toSet());
    }

    public static Set<VariableProvider> getAllVariableProvider() {
        return getAllData().stream().filter(data -> !data.isWindowShutdown()).map(PluginDataLoader::getVariableProviders)
                .flatMap(Set::stream).collect(Collectors.toSet());
    }

    public static Set<WindowConfig> getAppWindowConfigForUser(UserSession userSession) {
        Set<WindowConfig> configs = getAllWindowConfig();
        return configs
                .stream().filter(e -> e.isApplication() && e.isAllowedForCurrentSession(userSession))
                .collect(Collectors.toSet());
    }

    public static WindowConfig findWindowAllowedForExtension(String extension, UserSession userSession) {
        return getAllWindowConfigForUser(userSession).stream()
                .filter(e -> Arrays.asList(e.activatorClass().getInterfaces()).contains(FileOpenAllowed.class))
                .filter(FileExtensionHandler.class::isInstance)
                .filter(e -> ((FileExtensionHandler) e).allowedExtension().contains(extension.toLowerCase()))
                .findFirst().orElse(null);
    }

    /** Checks explicitly constructed window configs as well as normal context lookups. */
    public static boolean isWindowClosing(Class<?> configType) {
        PluginResource resource = pluginResource;
        return resource != null && resource.pluginDataMap.values().stream()
                .filter(PluginDataLoader::isWindowShutdown)
                .flatMap(data -> data.getWindowConfigSet().stream())
                .anyMatch(config -> config.getClass().equals(configType));
    }

    public static ApplicationContext getModuleContextForWindowConfig(Class<?> clazz) {
        return loadContextForWindowConfig(clazz);
    }

    public static ApplicationContext loadContextForWindowConfig(Class<?> clazz) {
        return findWindowOwner(clazz).map(PluginDataLoader::context).orElse(null);
    }

    public static Optional<PluginDataLoader> findWindowOwner(Class<?> configType) {
        return getAllData().stream()
                .filter(data -> !data.isWindowShutdown())
                .filter(data -> data.getWindowConfigSet().stream()
                        .anyMatch(config -> config.getClass().equals(configType)))
                .findFirst();
    }

    public static Optional<PluginHttpEndpoint> loadHttpEndpointForPluginName(String pluginName) {
        return pluginResource.pluginDataMap.entrySet()
                .stream()
                .filter(e -> e.getKey().getArtifactName().equals(pluginName))
                .filter(e -> !e.getValue().isWindowShutdown())
                .map(e -> (PluginHttpEndpoint) e.getValue())
                .findFirst();
    }

    /** Dispatch admission also sees stopping activations so they can return 503. */
    public static Optional<PluginHttpEndpoint> loadHttpEndpointForDispatch(String pluginName) {
        if (pluginResource == null) {
            return Optional.empty();
        }
        var matching = pluginResource.pluginDataMap.entrySet().stream()
                .filter(entry -> entry.getKey().getArtifactName().equals(pluginName))
                .map(entry -> (PluginHttpEndpoint) entry.getValue()).limit(2).toList();
        return matching.size() == 1 ? Optional.of(matching.getFirst()) : Optional.empty();
    }

    /**
     * Combine plugin data with core data
     */
    private static Set<PluginDataLoader> getAllData() {
        if (pluginResource == null) {
            //It may occur during server restart
            throw new IllegalStateException("The page was reloaded by browser before context initialized. "
                    + "Please refresh the page");
        }
        Set<PluginDataLoader> dataSet = new HashSet<>(pluginResource.pluginDataMap.values());
        dataSet.add(pluginResource.coreData);
        return dataSet;
    }

    /**
     * Return all window config including no application config.
     */
    private static Set<WindowConfig> getAllWindowConfigForUser(UserSession userSession) {
        Set<WindowConfig> configs = getAllWindowConfig();
        return configs
                .stream().filter(e -> e.isAllowedForCurrentSession(userSession))
                .collect(Collectors.toSet());
    }
}
