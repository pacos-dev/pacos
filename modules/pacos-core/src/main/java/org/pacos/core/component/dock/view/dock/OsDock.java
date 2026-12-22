package org.pacos.core.component.dock.view.dock;

import com.vaadin.flow.component.HtmlContainer;
import com.vaadin.flow.component.Tag;
import com.vaadin.flow.component.dnd.DropTarget;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.RejectedExecutionException;

import org.pacos.base.event.ModuleEvent;
import org.pacos.base.event.UISystem;
import org.pacos.base.session.UserSession;
import org.pacos.base.window.DesktopWindow;
import org.pacos.base.window.config.WindowConfig;
import org.pacos.core.component.dock.dto.DockConfigurationDTO;
import org.pacos.core.component.dock.proxy.DockServiceProxy;
import org.pacos.core.component.plugin.manager.PluginResource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * This class creates dock element on the bottom of the pacos primary desktop view
 * The Dock is personalized and displays icons of applications pinned by the user
 * When a module is launched, its icon appears in the dock and is removed when the application is closed.
 * Only icons pinned by the user are always displayed
 */
@Tag("ul")
public class OsDock extends HtmlContainer implements DropTarget<HtmlContainer> {

    private static final Logger LOG = LoggerFactory.getLogger(OsDock.class);
    private final Map<WindowConfig, OsDockElement> dockElementMap = new HashMap<>();
    private final transient DockServiceProxy dockServiceProxy;
    private final UserSession userSession;

    public OsDock(DockServiceProxy dockServiceProxy) {
        this.dockServiceProxy = dockServiceProxy;
        this.userSession = UserSession.getCurrent();
        setClassName("osx-dock");
        setId("osx-dock");
        addActivatorsForActiveModule();
        //reconfigure doc element when hotswapping session
        UISystem.getCurrent().getWindowManager().getAllInitializedWindows().forEach(this::activateDockElement);

        UISystem.getCurrent()
                .subscribeOnAttached(this, ModuleEvent.MODULE_OPENED, e -> activateDockElement((DesktopWindow) e));
        UISystem.getCurrent()
                .subscribeOnAttached(this, ModuleEvent.MODULE_SHUTDOWN, e -> deactivateDockElement((DesktopWindow) e));
        UISystem.getCurrent()
                .subscribeOnAttached(this, ModuleEvent.PLUGIN_INSTALLED, e -> addWindowToDockIfPluginInstalled());
        UISystem.getCurrent()
                .subscribeOnAttached(this, ModuleEvent.PLUGIN_UNINSTALLED, e -> removeDockElementIfPluginUninstalled());
    }

    private void removeDockElementIfPluginUninstalled() {
        getUI().ifPresent(ui -> ui.accessLater(() -> {
            if (getUI().orElse(null) == ui) {
                Set<WindowConfig> availableModules = PluginResource.getAppWindowConfigForUser(userSession);
                List.copyOf(dockElementMap.keySet()).stream()
                        .filter(config -> !availableModules.contains(config))
                        .forEach(config -> removeDockElement(config, true));
            }
        }, () -> {}).run());
    }

    private void addWindowToDockIfPluginInstalled() {
        getUI().ifPresent(ui -> {
            int userId = userSession.getUserId();
            try {
                ui.getSession().getService().getExecutor().execute(() -> {
                    try {
                        List<DockConfigurationDTO> configurations = dockServiceProxy.loadConfigurations(userId);
                        ui.accessLater(() -> {
                            if (getUI().orElse(null) == ui) {
                                addAvailableDockIcons(configurations);
                            }
                        }, () -> {}).run();
                    } catch (RuntimeException failure) {
                        LOG.warn("Could not reload dock configuration after plugin installation", failure);
                    }
                });
            } catch (RejectedExecutionException failure) {
                LOG.warn("Could not schedule dock refresh after plugin installation", failure);
            }
        });
    }

    private void addAvailableDockIcons(List<DockConfigurationDTO> configurations) {
        Set<WindowConfig> availableModules = PluginResource.getAppWindowConfigForUser(userSession);
        for (DockConfigurationDTO dockConfig : configurations) {
            availableModules.stream()
                    .filter(config -> idDockConfigMath(config, dockConfig))
                    .filter(config -> !dockElementMap.containsKey(config))
                    .findFirst()
                    .ifPresent(config -> addWindowIconToDock(config, dockConfig));
        }
    }

    /**
     * Adds all user-configured items that are available to the user in a given session
     */
    private void addActivatorsForActiveModule() {
        addAvailableDockIcons(dockServiceProxy.loadConfigurations(userSession.getUserId()));
    }

    /**
     * Checks if given dock configuration can be assigned to allowed window
     */
    private boolean idDockConfigMath(WindowConfig windowConfig, DockConfigurationDTO dockConfig) {
        if (windowConfig.activatorClass() == null || dockConfig.getActivator() == null) {
            LOG.warn("Activator class is null. Skipping activation of {}", windowConfig);
            return false;
        }
        String activatorName = windowConfig.activatorClass().getSimpleName();
        return activatorName.equals(dockConfig.getActivator());

    }

    private synchronized OsDockElement addWindowIconToDock(WindowConfig config, DockConfigurationDTO dockConfig) {
        final OsDockElement osDockElement = new OsDockElement(this, config, dockConfig, dockServiceProxy);
        add(osDockElement);
        dockElementMap.put(config, osDockElement);
        return osDockElement;
    }

    /**
     * Triggered when user open a new window
     * Set css class "active" on dock element.
     * If activator for given window does not exist, then also add new element to the dock
     */
    void activateDockElement(DesktopWindow e) {
        if (e == null) {
            return;
        }
        if (dockElementMap.get(e.getConfig()) == null) {
            OsDockElement element = addWindowIconToDock(e.getConfig(), null);
            element.setActiveInstance(e);
        }
        dockElementMap.get(e.getConfig()).addClassName("active");
    }

    /**
     * Triggered when user close a window
     * Removes css class "active" from activator assigned to given window
     * If activator for given window is not part of a user configuration, then element is also removed from dock
     */
    void deactivateDockElement(DesktopWindow e) {
        if (e == null || dockElementMap.get(e.getConfig()) == null) {
            return;
        }
        WindowConfig config = e.getConfig();
        OsDockElement element = removeDockElement(config, false);
        if (element == null) {
            return;
        }
        element.removeClassName("active");
    }

    OsDockElement removeDockElement(WindowConfig config, boolean force) {
        OsDockElement element = dockElementMap.get(config);
        if (element == null) {
            return null;
        }
        element.setActiveInstance(null);
        if (element.getUserConfig() == null || force) {
            remove(element);
            element.removeFromParent();
            dockElementMap.remove(config);
            return null;
        }
        return element;
    }

    Map<WindowConfig, OsDockElement> getDockElementMap() {
        return dockElementMap;
    }
}
