package org.pacos.core.system.listener;

import java.util.HashSet;
import java.util.Set;

import org.pacos.core.component.plugin.manager.runtime.PermissionDefinition;
import org.pacos.core.component.plugin.manager.runtime.PluginActivation;
import org.pacos.core.component.plugin.manager.runtime.PluginActivationListener;
import org.pacos.core.component.plugin.manager.runtime.PluginPermissionDiscovery;
import org.pacos.core.component.security.service.PermissionService;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Component;

@Component
public class PluginPermissionsListeners implements PluginActivationListener {

    private final PermissionService permissionService;

    public PluginPermissionsListeners(ApplicationContext applicationContext, PermissionService permissionService) {
        this.permissionService = permissionService;
        permissionService.resolvePermissionDefinition(new HashSet<>(
                PluginPermissionDiscovery.scan(applicationContext.getClassLoader())));
    }

    @Override
    public void initialized(PluginActivation activation, Set<PermissionDefinition> permissions) {
        permissionService.resolvePermissionDefinition(new HashSet<>(permissions));
    }
}
