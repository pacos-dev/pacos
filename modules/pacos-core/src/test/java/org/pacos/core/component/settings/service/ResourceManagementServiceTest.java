package org.pacos.core.component.settings.service;

import java.util.Set;

import com.vaadin.flow.server.VaadinSession;
import org.junit.jupiter.api.Test;
import org.pacos.base.session.UserDTO;
import org.pacos.base.session.UserSession;
import org.pacos.core.component.registry.proxy.RegistryProxy;
import org.pacos.core.component.registry.service.RegistryName;
import org.pacos.core.component.security.domain.Role;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ResourceManagementServiceTest {

    private final RegistryProxy registry = mock(RegistryProxy.class);
    private final ResourceManagementService service = new ResourceManagementService(registry);

    @Test
    void whenReadMaximumOpenTabsThenReturnRegistryValue() {
        when(registry.getMaximumOpenEditorTabs()).thenReturn(31);

        assertEquals(31, service.maximumOpenTabs());
    }

    @Test
    void whenCheckAccessThenAllowOnlyAdminAndRootUsers() {
        assertTrue(ResourceManagementService.canManage(new UserSession(new UserDTO(7, "admin", null), Set.of(), Set.of(UserSession.ROOT_ROLE))));
        assertTrue(ResourceManagementService.canManage(new UserSession(new UserDTO(3, "root", null),
                Set.of(), Set.of(Role.ROOT_ROLE))));
        assertFalse(ResourceManagementService.canManage(new UserSession(new UserDTO(2, "user", null))));
        assertFalse(ResourceManagementService.canManage(new UserSession(new UserDTO("guest"),
                Set.of(), Set.of(Role.ROOT_ROLE))));
        assertFalse(ResourceManagementService.canManage(null));
    }

    @Test
    void whenAdminSavesValidLimitThenPersistValue() {
        var session = mock(VaadinSession.class);
        when(session.getAttribute(UserSession.class)).thenReturn(new UserSession(new UserDTO(7, "admin", null), Set.of(), Set.of(UserSession.ROOT_ROLE)));
        try (var sessions = mockStatic(VaadinSession.class)) {
            sessions.when(VaadinSession::getCurrent).thenReturn(session);

            service.saveMaximumOpenTabs(40);

            verify(registry).saveRegistry(RegistryName.MAXIMUM_OPEN_EDITOR_TABS, "40");
        }
    }

    @Test
    void whenAdminSavesInvalidLimitThenRejectWithoutWriting() {
        var session = mock(VaadinSession.class);
        when(session.getAttribute(UserSession.class)).thenReturn(new UserSession(new UserDTO(7, "admin", null), Set.of(), Set.of(UserSession.ROOT_ROLE)));
        try (var sessions = mockStatic(VaadinSession.class)) {
            sessions.when(VaadinSession::getCurrent).thenReturn(session);

            assertThrows(IllegalArgumentException.class, () -> service.saveMaximumOpenTabs(0));
            assertThrows(IllegalArgumentException.class, () -> service.saveMaximumOpenTabs(101));

            verifyNoInteractions(registry);
        }
    }

    @Test
    void whenRegularUserSavesLimitThenDenyWithoutWriting() {
        var session = mock(VaadinSession.class);
        when(session.getAttribute(UserSession.class)).thenReturn(new UserSession(new UserDTO(4, "user", null)));
        try (var sessions = mockStatic(VaadinSession.class)) {
            sessions.when(VaadinSession::getCurrent).thenReturn(session);

            assertThrows(SecurityException.class, () -> service.saveMaximumOpenTabs(40));

            verifyNoInteractions(registry);
        }
    }

    @Test
    void whenNoSessionSavesLimitThenDenyWithoutWriting() {
        try (var sessions = mockStatic(VaadinSession.class)) {
            sessions.when(VaadinSession::getCurrent).thenReturn(null);

            assertThrows(SecurityException.class, () -> service.saveMaximumOpenTabs(40));

            verifyNoInteractions(registry);
        }
    }
}
