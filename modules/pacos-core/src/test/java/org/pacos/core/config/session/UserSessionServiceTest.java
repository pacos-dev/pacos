package org.pacos.core.config.session;

import java.util.Optional;
import java.util.List;
import java.util.ArrayList;
import java.util.Set;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.internal.CurrentInstance;
import com.vaadin.flow.server.VaadinSession;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.pacos.base.event.UISystem;
import org.pacos.base.window.manager.WindowManager;
import org.pacos.base.session.UserDTO;
import org.pacos.base.session.UserSession;
import org.pacos.core.component.user.proxy.UserProxyService;
import org.pacos.core.system.view.login.LoginForm;
import org.mockito.ArgumentCaptor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class UserSessionServiceTest {

    private VaadinSession vaadinSession;
    private UserProxyService userProxyService;
    private UserSessionService service;

    @BeforeEach
    void setUp() {
        CurrentInstance.clearAll();
        vaadinSession = mock(VaadinSession.class);
        VaadinSession.setCurrent(vaadinSession);
        userProxyService = mock(UserProxyService.class);
        service = new UserSessionService(userProxyService);
    }

    @AfterEach
    void tearDown() {
        CurrentInstance.clearAll();
    }

    @Test
    void whenInitializeGuestSessionWithoutExistingSessionThenCreateGuestSession() {
        when(vaadinSession.getAttribute(UserSession.class)).thenReturn(null);
        when(userProxyService.loadUserRoles(UserDTO.GUEST_ID)).thenReturn(Set.of());
        when(userProxyService.loadUserPermissions(UserDTO.GUEST_ID, Set.of())).thenReturn(Set.of());

        service.initializeGuestSession();

        ArgumentCaptor<UserSession> captor = ArgumentCaptor.forClass(UserSession.class);
        verify(vaadinSession).setAttribute(eq(UserSession.class), captor.capture());
        assertTrue(captor.getValue().getUser().isGuestSession());
        assertTrue(captor.getValue().getUserName().startsWith("Guest "));
        assertTrue(captor.getValue().getRoles().isEmpty());
        assertTrue(captor.getValue().getPermissions().isEmpty());
    }

    @Test
    void whenInitializeGuestSessionWithExistingSessionThenKeepExistingSession() {
        UserSession existing = new UserSession(new UserDTO(7, "existing", null));
        when(vaadinSession.getAttribute(UserSession.class)).thenReturn(existing);

        service.initializeGuestSession();

        verify(vaadinSession, never()).setAttribute(eq(UserSession.class), any(UserSession.class));
        verify(userProxyService, never()).loadUserRoles(anyInt());
        verify(userProxyService, never()).loadUserPermissions(anyInt(), anySet());
    }

    @Test
    void whenInitializeSessionWithInvalidCredentialsThenReturnFalse() {
        LoginForm loginForm = new LoginForm("admin", "invalid");
        when(userProxyService.isValidCredentials(loginForm)).thenReturn(false);

        assertFalse(service.initializeSession(loginForm));

        verify(userProxyService, never()).loadUserByLogin("admin");
    }

    @Test
    void whenInitializeSessionWithValidCredentialsAndKnownUserThenCreateSession() {
        LoginForm loginForm = new LoginForm("admin", "password");
        UserDTO user = new UserDTO(2, "admin", 0);
        when(userProxyService.isValidCredentials(loginForm)).thenReturn(true);
        when(vaadinSession.getAttribute(UserSession.class)).thenReturn(null, new UserSession(user));
        when(userProxyService.loadUserByLogin("admin")).thenReturn(Optional.of(user));
        when(userProxyService.loadUserRoles(2)).thenReturn(Set.of(3));
        when(userProxyService.loadUserPermissions(2, Set.of(3))).thenReturn(Set.of());

        assertTrue(service.initializeSession(loginForm));

        verify(vaadinSession).setAttribute(eq(UserSession.class), any(UserSession.class));
        verify(userProxyService).loadUserRoles(2);
        verify(userProxyService).loadUserPermissions(2, Set.of(3));
    }

    @Test
    void whenInitializeSessionWithRootUserThenStoreRolesAndPermissionsInSession() {
        LoginForm loginForm = new LoginForm("root", "password");
        UserDTO user = new UserDTO(15, "root", 0);
        when(userProxyService.isValidCredentials(loginForm)).thenReturn(true);
        when(vaadinSession.getAttribute(UserSession.class)).thenReturn(null, new UserSession(user));
        when(userProxyService.loadUserByLogin("root")).thenReturn(Optional.of(user));
        when(userProxyService.loadUserRoles(15)).thenReturn(Set.of(2, 3));
        when(userProxyService.loadUserPermissions(15, Set.of(2, 3))).thenReturn(Set.of());

        assertTrue(service.initializeSession(loginForm));

        ArgumentCaptor<UserSession> captor = ArgumentCaptor.forClass(UserSession.class);
        verify(vaadinSession).setAttribute(eq(UserSession.class), captor.capture());
        assertTrue(captor.getValue().hasRole(2));
        assertTrue(captor.getValue().hasRole(3));
        assertTrue(captor.getValue().getRoles().containsAll(Set.of(2, 3)));
    }

    @Test
    void whenInitializeSessionWithValidCredentialsAndUnknownUserThenReturnFalse() {
        LoginForm loginForm = new LoginForm("missing", "password");
        when(userProxyService.isValidCredentials(loginForm)).thenReturn(true);
        when(vaadinSession.getAttribute(UserSession.class)).thenReturn(null, null);
        when(userProxyService.loadUserByLogin("missing")).thenReturn(Optional.empty());

        assertFalse(service.initializeSession(loginForm));

        verify(vaadinSession, never()).setAttribute(eq(UserSession.class), any(UserSession.class));
    }

    @Test
    void whenIsLogInCalledWithoutSessionAndSingleUserModeDisabledThenReturnFalse() {
        when(vaadinSession.getAttribute(UserSession.class)).thenReturn(null);
        when(userProxyService.isSingleUserMode()).thenReturn(false);

        assertFalse(UserSessionService.isLogIn(userProxyService));

        verify(userProxyService).isSingleUserMode();
    }

    @Test
    void whenIsLogInCalledInSingleModeWithRootAccountThenCreateAdminSession() {
        UserDTO admin = new UserDTO(99, "admin", 0);
        when(vaadinSession.getAttribute(UserSession.class)).thenReturn(null);
        when(userProxyService.isSingleUserMode()).thenReturn(true);
        when(userProxyService.loadUserByLogin("admin")).thenReturn(Optional.of(admin));
        when(userProxyService.loadUserRoles(99)).thenReturn(Set.of(UserSession.ROOT_ROLE));
        when(userProxyService.loadUserPermissions(99, Set.of(UserSession.ROOT_ROLE))).thenReturn(Set.of());

        assertTrue(UserSessionService.isLogIn(userProxyService));

        var captor = ArgumentCaptor.forClass(UserSession.class);
        verify(vaadinSession).setAttribute(eq(UserSession.class), captor.capture());
        assertTrue(captor.getValue().isAdminSession());
        verify(userProxyService).loadUserRoles(99);
    }

    @Test
    void whenIsLogInCalledInSingleModeWithoutRootRoleThenDenyAutomaticLogin() {
        when(vaadinSession.getAttribute(UserSession.class)).thenReturn(null);
        when(userProxyService.isSingleUserMode()).thenReturn(true);
        when(userProxyService.loadUserByLogin("admin")).thenReturn(Optional.of(new UserDTO(2, "admin", 0)));
        when(userProxyService.loadUserRoles(2)).thenReturn(Set.of());

        assertFalse(UserSessionService.isLogIn(userProxyService));

        verify(vaadinSession, never()).setAttribute(eq(UserSession.class), any(UserSession.class));
        verify(userProxyService, never()).loadUserPermissions(anyInt(), anySet());
    }

    @Test
    void whenIsLogInCalledInSingleModeWithoutAdminAccountThenReturnFalseWithoutCreatingSession() {
        when(vaadinSession.getAttribute(UserSession.class)).thenReturn(null);
        when(userProxyService.isSingleUserMode()).thenReturn(true);
        when(userProxyService.loadUserByLogin("admin")).thenReturn(Optional.empty());

        assertFalse(UserSessionService.isLogIn(userProxyService));

        verify(vaadinSession, never()).setAttribute(eq(UserSession.class), any(UserSession.class));
        verify(userProxyService, never()).loadUserRoles(anyInt());
        verify(userProxyService, never()).loadUserPermissions(anyInt(), anySet());
    }

    @Test
    void whenIsLogInCalledWithExistingSessionThenReturnTrue() {
        when(vaadinSession.getAttribute(UserSession.class))
                .thenReturn(new UserSession(new UserDTO(2, "admin", 0)));

        assertTrue(UserSessionService.isLogIn(userProxyService));

        verify(userProxyService, never()).isSingleUserMode();
    }

    @Test
    void whenDestroyUserSessionCalledThenClearSessionAttribute() {
        when(vaadinSession.getAttribute(UserSession.class))
                .thenReturn(new UserSession(new UserDTO(8, "user", null)));

        UserSessionService.destroyUserSession();

        verify(vaadinSession).setAttribute(UserSession.class, null);
    }

    @Test
    void whenStoreTokenCalledThenSaveTokenForCurrentUser() {
        UserDTO user = new UserDTO(9, "user", null);
        when(vaadinSession.getAttribute(UserSession.class)).thenReturn(new UserSession(user));

        service.storeToken("token-value");

        verify(userProxyService).saveToken("token-value", user);
    }

    @Test
    void whenIsValidCredentialsCalledThenDelegateToUserProxyService() {
        LoginForm loginForm = new LoginForm("user", "password");
        when(userProxyService.isValidCredentials(loginForm)).thenReturn(true);

        assertTrue(service.isValidCredentials(loginForm));

        verify(userProxyService).isValidCredentials(loginForm);
    }



    @Test
    void whenDestroyUserSessionWithoutCurrentUiThenCloseEveryUiBeforeClearingOwner() {
        var user = new UserSession(new UserDTO(8, "owner", null));
        when(vaadinSession.getAttribute(UserSession.class)).thenReturn(user);
        UI first = mock(UI.class);
        UI second = mock(UI.class);
        UISystem firstSystem = mock(UISystem.class);
        UISystem secondSystem = mock(UISystem.class);
        WindowManager firstManager = mock(WindowManager.class);
        WindowManager secondManager = mock(WindowManager.class);
        when(firstSystem.getWindowManager()).thenReturn(firstManager);
        when(secondSystem.getWindowManager()).thenReturn(secondManager);
        UI.setCurrent(first);
        user.setUiSystem(firstSystem);
        UI.setCurrent(second);
        user.setUiSystem(secondSystem);
        UI.setCurrent(null);
        List<UI> closed = new ArrayList<>();
        doAnswer(call -> {
            assertSame(user, vaadinSession.getAttribute(UserSession.class));
            assertSame(first, UI.getCurrent());
            closed.add(first);
            return null;
        }).when(firstManager).detachAll();
        doAnswer(call -> {
            assertSame(user, vaadinSession.getAttribute(UserSession.class));
            assertSame(second, UI.getCurrent());
            closed.add(second);
            return null;
        }).when(secondManager).detachAll();

        UserSessionService.destroyUserSession();

        assertEquals(Set.of(first, second), Set.copyOf(closed));
        assertEquals(2, closed.size());
        verify(vaadinSession).setAttribute(UserSession.class, null);
    }
}
