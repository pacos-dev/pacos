package org.pacos.core.component.settings.service;

import java.util.Set;

import com.vaadin.flow.internal.CurrentInstance;
import com.vaadin.flow.server.VaadinSession;
import org.config.IntegrationTestContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.pacos.base.session.UserDTO;
import org.pacos.base.session.UserSession;
import org.pacos.core.component.registry.proxy.RegistryProxy;
import org.pacos.core.component.registry.service.RegistryName;
import org.springframework.beans.factory.annotation.Autowired;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ResourceManagementServiceIntegrationTest extends IntegrationTestContext {

    @Autowired
    private ResourceManagementService service;
    @Autowired
    private RegistryProxy registry;

    @AfterEach
    void release() {
        CurrentInstance.clearAll();
    }

    @Test
    void whenAdminSavesLimitThenPersistInSystemRegistryAndReadUpdatedValue() {
        registry.delete(RegistryName.MAXIMUM_OPEN_EDITOR_TABS);
        assertEquals(25, service.maximumOpenTabs());
        var session = mock(VaadinSession.class);
        when(session.getAttribute(UserSession.class)).thenReturn(new UserSession(new UserDTO(7, "admin", null), Set.of(), Set.of(UserSession.ROOT_ROLE)));
        CurrentInstance.set(VaadinSession.class, session);

        service.saveMaximumOpenTabs(40);

        assertEquals(40, service.maximumOpenTabs());
        assertEquals("40", registry.readRegistry(RegistryName.MAXIMUM_OPEN_EDITOR_TABS).orElseThrow());

        service.saveMaximumOpenTabs(25);

        assertEquals(25, service.maximumOpenTabs());
    }
}
