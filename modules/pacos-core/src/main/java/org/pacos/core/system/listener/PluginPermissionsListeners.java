package org.pacos.core.system.listener;

import java.util.HashSet;
import java.util.Set;

import org.pacos.base.security.PermissionScope;
import org.pacos.core.component.plugin.manager.runtime.PermissionDefinition;
import org.pacos.core.component.plugin.manager.runtime.PluginActivation;
import org.pacos.core.component.plugin.manager.runtime.PluginActivationListener;
import org.pacos.core.component.plugin.manager.runtime.PluginPermissionDiscovery;
import org.pacos.core.component.security.service.PermissionService;
import org.pacos.core.component.token.service.ApiPermissionCatalog;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Component;

@Component
public class PluginPermissionsListeners implements PluginActivationListener {

    private final PermissionService permissionService;
    private final ApiPermissionCatalog catalog;

    public PluginPermissionsListeners(ApplicationContext applicationContext, PermissionService permissionService, ApiPermissionCatalog catalog) {
        this.permissionService = permissionService;
        this.catalog = catalog;
        permissionService.resolvePermissionDefinition(new HashSet<>(
                PluginPermissionDiscovery.scan(applicationContext.getClassLoader()).stream()
                        .filter(p -> p.getScope() == PermissionScope.UI).toList()));
    }

    @Override
    public void initialized(PluginActivation activation, Set<PermissionDefinition> permissions) {
        catalog.validate(activation, permissions);
        permissionService.resolvePermissionDefinition(new HashSet<>(permissions));
        catalog.register(activation, permissions);
    }

    @Override
    public void removed(PluginActivation activation) {
        catalog.remove(activation);
    }
}
