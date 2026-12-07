package org.pacos.core.component.workbench.service;

import java.util.ConcurrentModificationException;
import java.util.Optional;

import com.vaadin.flow.server.VaadinSession;
import org.junit.jupiter.api.Test;

import org.pacos.base.component.workbench.WorkbenchKey;
import org.pacos.base.component.workbench.WorkbenchViewStateKey;
import org.pacos.base.session.UserDTO;
import org.pacos.base.session.UserSession;
import org.pacos.core.component.user.domain.User;
import org.pacos.core.component.user.repository.UserRepository;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

class WorkbenchPreferenceAccessTest {

    private final UserRepository users = mock(UserRepository.class);
    private final WorkbenchPreferenceAccess access = new WorkbenchPreferenceAccess(users);

    @Test
    void whenSessionIsMissingThenRejectAccess() {
        try (var sessions = mockStatic(VaadinSession.class)) {
            sessions.when(VaadinSession::getCurrent).thenReturn(null);
            assertThrows(IllegalStateException.class, access::requireSession);
        }
    }

    @Test
    void whenVaadinSessionHasNoUserThenRejectAccess() {
        var vaadin = mock(VaadinSession.class);
        try (var sessions = mockStatic(VaadinSession.class)) {
            sessions.when(VaadinSession::getCurrent).thenReturn(vaadin);
            assertThrows(IllegalStateException.class, access::requireSession);
        }
    }

    @Test
    void whenSessionHasUserThenResolveOwner() {
        var vaadin = mock(VaadinSession.class);
        var user = new UserSession(new UserDTO(5, "owner", null));
        when(vaadin.getAttribute(UserSession.class)).thenReturn(user);
        try (var sessions = mockStatic(VaadinSession.class)) {
            sessions.when(VaadinSession::getCurrent).thenReturn(vaadin);
            assertSame(user, access.requireSession());
        }
    }

    @Test
    void whenOwnerExistsThenLockAndContinue() {
        when(users.findForWorkbenchUpdate(5)).thenReturn(Optional.of(new User()));

        assertDoesNotThrow(() -> access.lockOwner(5));
    }

    @Test
    void whenOwnerDoesNotExistThenRejectWrite() {
        when(users.findForWorkbenchUpdate(5)).thenReturn(Optional.empty());

        assertThrows(IllegalStateException.class, () -> access.lockOwner(5));
    }

    @Test
    void whenRevisionMatchesThenAllowWrite() {
        assertDoesNotThrow(() -> WorkbenchPreferenceAccess.verifyRevision(null, null));
        assertDoesNotThrow(() -> WorkbenchPreferenceAccess.verifyRevision("same", "same"));
    }

    @Test
    void whenRevisionDiffersThenRejectWrite() {
        assertThrows(ConcurrentModificationException.class,
                () -> WorkbenchPreferenceAccess.verifyRevision("new", "old"));
    }

    @Test
    void whenIdentifiersExceedColumnSizeThenRejectBeforeAccessingDatabase() {
        String longId = "x".repeat(256);
        var key = new WorkbenchKey("database", "main");
        var plugin = new WorkbenchKey(longId, "main");
        var workbench = new WorkbenchKey("database", longId);
        var workspace = new WorkbenchKey("database", "main", longId);
        var view = new WorkbenchViewStateKey(key, longId, null);
        var scope = new WorkbenchViewStateKey(key, "editor", longId);

        assertThrows(IllegalArgumentException.class, () -> WorkbenchPreferenceAccess.validateKey(plugin));
        assertThrows(IllegalArgumentException.class, () -> WorkbenchPreferenceAccess.validateKey(workbench));
        assertThrows(IllegalArgumentException.class, () -> WorkbenchPreferenceAccess.validateKey(workspace));
        assertThrows(IllegalArgumentException.class, () -> WorkbenchPreferenceAccess.validateViewKey(view));
        assertThrows(IllegalArgumentException.class, () -> WorkbenchPreferenceAccess.validateViewKey(scope));
        assertDoesNotThrow(() -> WorkbenchPreferenceAccess.validateKey(key));
    }
}
