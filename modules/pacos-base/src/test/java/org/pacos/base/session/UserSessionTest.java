package org.pacos.base.session;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.server.VaadinSession;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.pacos.base.event.ModuleEvent;
import org.pacos.base.event.UISystem;
import org.pacos.base.security.Permission;
import org.pacos.base.security.PermissionName;
import org.pacos.base.security.PermissionScope;
import org.pacos.base.utils.notification.NotificationUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class UserSessionTest {
    private UserDTO mockUser;
    private UserSession userSession;
    private Permission mockPermission;
    private VaadinSession mockVaadinSession;
    private UI mockUI;
    private UISystem mockUISystem;

    @BeforeEach
    void setUp() {
        mockUser = mock(UserDTO.class);
        mockVaadinSession = mock(VaadinSession.class);
        mockUI = mock(UI.class);
        mockUISystem = mock(UISystem.class);
        mockPermission = mock(Permission.class);
        when(mockPermission.getScope()).thenReturn(PermissionScope.UI);

        when(mockUser.getId()).thenReturn(123);
        when(mockUser.getUserName()).thenReturn("testUser");

        userSession = new UserSession(mockUser);
    }

    @Test
    void whenGetUserIdCalledThenReturnUserId() {
        assertEquals(123, userSession.getUserId());
    }

    @Test
    void whenGetUserNameCalledThenReturnUserName() {
        assertEquals("testUser", userSession.getUserName());
    }

    @Test
    void whenAddToSessionThenValueIsStored() {
        userSession.addToSession("testKey", "testValue");
        assertEquals("testValue", userSession.getFromSession("testKey"));
    }

    @Test
    void whenRemoveFromSessionThenValueIsRemoved() {
        userSession.addToSession("testKey", "testValue");
        userSession.removeFromSession("testKey");
        assertNull(userSession.getFromSession("testKey"));
    }

    @Test
    void whenSetUiSystemThenSystemIsStoredForCurrentUI() {
        try (MockedStatic<UI> mockedUI = Mockito.mockStatic(UI.class)) {
            mockedUI.when(UI::getCurrent).thenReturn(mockUI);
            userSession.setUiSystem(mockUISystem);
            assertEquals(mockUISystem, userSession.getUISystem());
        }
    }

    @Test
    void whenGetUISystemWithSpecificUIThenReturnCorrectSystem() {
        userSession.setUiSystem(mockUISystem);
        assertNull(userSession.getUISystem(mockUI));

        try (MockedStatic<UI> mockedUI = Mockito.mockStatic(UI.class)) {
            mockedUI.when(UI::getCurrent).thenReturn(mockUI);
            userSession.setUiSystem(mockUISystem);
            assertEquals(mockUISystem, userSession.getUISystem(mockUI));
        }
    }

    @Test
    void whenGetCurrentUserSessionThenReturnUserSessionFromVaadinSession() {
        try (MockedStatic<VaadinSession> mockedVaadinSession = Mockito.mockStatic(VaadinSession.class)) {
            mockedVaadinSession.when(VaadinSession::getCurrent).thenReturn(mockVaadinSession);
            when(mockVaadinSession.getAttribute(UserSession.class)).thenReturn(userSession);
            assertEquals(userSession, UserSession.getCurrent());
        }
    }

    @Test
    void whenGetUserThenReturnUser() {
        assertEquals(mockUser, userSession.getUser());
    }

    @Test
    void whenGetRolesThenReturnAssignedRoles() {
        userSession = new UserSession(mockUser, Set.of(), Set.of(2, 3));

        assertEquals(Set.of(2, 3), userSession.getRoles());
        assertTrue(userSession.hasRole(2));
        assertFalse(userSession.hasRole(4));
    }

    @Test
    void whenAdminSessionThenHasPermissionReturnsTrue() {
        userSession = new UserSession(new UserDTO(99, "root", null), Set.of(), Set.of(UserSession.ROOT_ROLE));
        when(mockPermission.getKey()).thenReturn("test.permission");

        assertTrue(userSession.hasPermission(mockPermission));
    }

    @Test
    void whenAdminChecksApiPermissionThenDenyUiAccess() {
        userSession = new UserSession(new UserDTO(99, "root", null), Set.of(), Set.of(UserSession.ROOT_ROLE));
        when(mockPermission.getScope()).thenReturn(PermissionScope.API);

        assertFalse(userSession.hasPermission(mockPermission));
    }

    @Test
    void whenUserHasHistoricalAdminIdWithoutRootRoleThenDenyPermission() {
        userSession = new UserSession(new UserDTO(2, "ordinary", null));

        assertFalse(userSession.isAdminSession());
        assertFalse(userSession.hasPermission(mockPermission));
    }

    @Test
    void whenGuestHasRootRoleThenDenyAdministrativeBypass() {
        userSession = new UserSession(new UserDTO("guest"), Set.of(), Set.of(UserSession.ROOT_ROLE));

        assertFalse(userSession.isAdminSession());
        assertFalse(userSession.hasPermission(mockPermission));
    }

    @Test
    void whenPermissionConfiguredThenHasPermissionReturnsTrue() {
        when(mockPermission.getKey()).thenReturn("test.permission");
        PermissionName permissionName = new PermissionName("test.permission");
        userSession = new UserSession(mockUser, Set.of(permissionName));

        assertTrue(userSession.hasPermission(mockPermission));
    }

    @Test
    void whenPermissionNotConfiguredThenHasPermissionReturnsFalse() {
        when(mockPermission.getKey()).thenReturn("test.permission");
        userSession = new UserSession(mockUser, Set.of());

        assertFalse(userSession.hasPermission(mockPermission));
    }

    @Test
    void whenHasActionPermissionDeniedThenNotificationShownAndReturnsFalse() {
        when(mockPermission.getKey()).thenReturn("test.permission");
        userSession = new UserSession(mockUser, Set.of());
        try (MockedStatic<VaadinSession> mockedVaadinSession = Mockito.mockStatic(VaadinSession.class);
             MockedStatic<NotificationUtils> mockedNotification = Mockito.mockStatic(NotificationUtils.class)) {
            mockedVaadinSession.when(VaadinSession::getCurrent).thenReturn(mockVaadinSession);

            boolean hasActionPermission = userSession.hasActionPermission(mockPermission);

            assertFalse(hasActionPermission);
            mockedNotification.verify(() -> NotificationUtils.info("You don't have permission for this action: test.permission"));
        }
    }

    @Test
    void whenHasActionPermissionAllowedThenNotificationNotShownAndReturnsTrue() {
        when(mockPermission.getKey()).thenReturn("test.permission");
        PermissionName permissionName = new PermissionName("test.permission");
        userSession = new UserSession(mockUser, Set.of(permissionName));
        try (MockedStatic<VaadinSession> mockedVaadinSession = Mockito.mockStatic(VaadinSession.class);
             MockedStatic<NotificationUtils> mockedNotification = Mockito.mockStatic(NotificationUtils.class)) {
            mockedVaadinSession.when(VaadinSession::getCurrent).thenReturn(mockVaadinSession);

            boolean hasActionPermission = userSession.hasActionPermission(mockPermission);

            assertTrue(hasActionPermission);
            mockedNotification.verifyNoInteractions();
        }
    }

    @Test
    void whenGetPermissionsThenReturnAssignedPermissions() {
        Set<PermissionName> permissions = Set.of(new PermissionName("user.read"));
        userSession = new UserSession(mockUser, permissions, Set.of(2));

        assertEquals(permissions, userSession.getPermissions());
    }


    @Test
    void whenRestoreUiSystemThenRemoveDetachedUiOwnership() {
        UI replacement = Mockito.mock(UI.class);
        try (MockedStatic<UI> mockedUI = Mockito.mockStatic(UI.class)) {
            mockedUI.when(UI::getCurrent).thenReturn(mockUI);
            userSession.setUiSystem(mockUISystem);
            mockedUI.when(UI::getCurrent).thenReturn(replacement);

            userSession.restoreUISystem(mockUI);

            assertNull(userSession.getUISystem(mockUI));
            assertEquals(mockUISystem, userSession.getUISystem(replacement));
            assertEquals(1, userSession.getUISystemEntries().size());
        }
    }

    @Test
    void whenRegisterSameSystemForNewUiThenRemovePreviousOwner() {
        UI replacement = mock(UI.class);
        try (MockedStatic<UI> mockedUI = Mockito.mockStatic(UI.class)) {
            mockedUI.when(UI::getCurrent).thenReturn(mockUI);
            userSession.setUiSystem(mockUISystem);
            mockedUI.when(UI::getCurrent).thenReturn(replacement);
            userSession.setUiSystem(mockUISystem);

            assertNull(userSession.getUISystem(mockUI));
            assertEquals(mockUISystem, userSession.getUISystem(replacement));
            assertEquals(1, userSession.getUISystems().size());
        }
    }

    @Test
    void whenRegisterDifferentSystemsThenPreserveBoth() {
        UI replacement = mock(UI.class);
        UISystem other = mock(UISystem.class);
        try (MockedStatic<UI> mockedUI = Mockito.mockStatic(UI.class)) {
            mockedUI.when(UI::getCurrent).thenReturn(mockUI);
            userSession.setUiSystem(mockUISystem);
            mockedUI.when(UI::getCurrent).thenReturn(replacement);
            userSession.setUiSystem(other);

            assertEquals(mockUISystem, userSession.getUISystem(mockUI));
            assertEquals(other, userSession.getUISystem(replacement));
            assertEquals(2, userSession.getUISystems().size());
        }
    }

    @Test
    void whenNotifyAfterRepeatedRefreshThenDeliverEventOnce() {
        try (MockedStatic<UI> mockedUI = Mockito.mockStatic(UI.class)) {
            for (int i = 0; i < 30; i++) {
                UI replacement = mock(UI.class);
                mockedUI.when(UI::getCurrent).thenReturn(replacement);
                userSession.setUiSystem(mockUISystem);
            }
            Object payload = new Object();
            userSession.getUISystems().forEach(system -> system.notify(ModuleEvent.BACKGROUND_CHANGED, payload));

            assertEquals(1, userSession.getUISystemEntries().size());
            verify(mockUISystem).notify(ModuleEvent.BACKGROUND_CHANGED, payload);
        }
    }
}
