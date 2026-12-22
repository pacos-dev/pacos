package org.pacos.core.component.installer.service;

import java.util.Set;
import java.util.stream.Collectors;

import org.pacos.base.session.UserDTO;
import org.pacos.core.component.dock.service.DockService;
import org.pacos.core.component.settings.view.PanelSettings;
import org.pacos.core.component.variable.view.PanelVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class DockConfiguration {

    private final DockService dockService;

    @Autowired
    public DockConfiguration(DockService dockService) {
        this.dockService = dockService;
    }

    @Transactional("coreTransactionManager")
    public void configure(UserDTO user) {
        Set<String> existing = dockService.findByUserIdOrderByOrderNum(user.getId()).stream()
                .map(org.pacos.core.component.dock.domain.DockConfiguration::getActivatorClass)
                .collect(Collectors.toSet());
        addMissingActivator(existing, PanelSettings.class.getSimpleName(), user.getId());
        addMissingActivator(existing, PanelVariable.class.getSimpleName(), user.getId());
    }

    private void addMissingActivator(Set<String> existing, String activator, int userId) {
        if (existing.add(activator)) {
            dockService.addActivator(activator, userId);
        }
    }

}
