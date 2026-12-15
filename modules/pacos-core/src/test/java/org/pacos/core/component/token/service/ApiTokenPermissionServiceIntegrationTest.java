package org.pacos.core.component.token.service;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import jakarta.persistence.EntityManager;

import com.vaadin.flow.server.VaadinSession;
import org.config.IntegrationTestContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;
import java.util.UUID;
import org.pacos.core.component.plugin.manager.runtime.PluginActivation;
import org.junit.jupiter.api.Test;
import org.pacos.base.exception.PacosException;
import org.pacos.base.security.PermissionScope;
import org.pacos.base.session.UserSession;
import org.pacos.core.component.plugin.manager.runtime.PermissionDefinition;
import org.pacos.core.component.security.domain.AppPermission;
import org.pacos.core.component.security.repository.PermissionRepository;
import org.pacos.core.component.security.service.PermissionService;
import org.pacos.core.component.token.ApiPermissions;
import org.pacos.core.component.token.dto.ApiTokenForm;
import org.pacos.core.component.token.dto.ApiTokenPermissionSnapshot;
import org.pacos.core.component.token.repository.ApiTokenRepository;
import org.springframework.beans.factory.annotation.Autowired;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

class ApiTokenPermissionServiceIntegrationTest extends IntegrationTestContext {

    private static final String NAME = "scope-test";
    private static final String API_KEY = "test.api.read";
    private static final String UI_KEY = "test.view";

    @Autowired
    private ApiTokenService tokenService;
    @Autowired
    private ApiTokenPermissionService grantService;
    @Autowired
    private PermissionService permissionService;
    @Autowired
    private PermissionRepository permissions;
    @Autowired
    private ApiTokenRepository tokens;
    @Autowired
    private EntityManager entityManager;

    @Autowired
    private ApiPermissionCatalog catalog;
    private PluginActivation activation;

    private AppPermission api;
    private AppPermission ui;

    @BeforeEach
    void prepare() {
        permissionService.resolvePermissionDefinition(List.of(
                new PermissionDefinition(API_KEY, "Read", "Test", "", PermissionScope.API),
                new PermissionDefinition(UI_KEY, "View", "Test", "")));
        activation = new PluginActivation(UUID.randomUUID(), "test", "test", "1");
        catalog.register(activation, Set.of(new PermissionDefinition(API_KEY, "Read", "Test", "", PermissionScope.API)));
        api = findPermission(API_KEY);
        ui = findPermission(UI_KEY);
    }

    @AfterEach
    void clearCatalog() {
        catalog.remove(activation);
    }

    @Test
    void whenCreateAndEditTokenThenPersistOnlyApiGrantsWithoutRotatingSecret() {
        var access = tokenService.createToken(new ApiTokenForm(NAME, null, true));
        var session = authorizedSession();
        try (var current = mockStatic(VaadinSession.class)) {
            current.when(VaadinSession::getCurrent).thenReturn(session);

            var initial = grantService.loadPermissionsConfig(NAME);
            assertTrue(initial.permissions().stream().noneMatch(p -> p.isActive()));
            assertTrue(initial.permissions().stream().noneMatch(p -> UI_KEY.equals(p.getKey())));
            grantService.replacePermissions(grantService.loadPermissionsConfig(NAME), Set.of(api.getId()));
            entityManager.flush();
            entityManager.clear();

            var stored = tokens.findById(NAME).orElseThrow();
            assertEquals(access.token(), stored.getToken());
            assertEquals(Set.of(api), stored.getPermissions());
            assertTrue(grantService.loadPermissionsConfig(NAME).permissions().stream()
                    .anyMatch(p -> API_KEY.equals(p.getKey()) && p.isActive()));

            grantService.replacePermissions(grantService.loadPermissionsConfig(NAME), Set.of());
            entityManager.flush();
            entityManager.clear();
            assertTrue(tokens.findById(NAME).orElseThrow().getPermissions().isEmpty());
        }
    }

    @Test
    void whenAssignUiPermissionThenRejectEntireUpdate() {
        tokenService.createToken(new ApiTokenForm(NAME, null, true));
        var snapshot = storedSnapshot();
        var requested = Set.of(api.getId(), ui.getId());
        var session = authorizedSession();
        try (var current = mockStatic(VaadinSession.class)) {
            current.when(VaadinSession::getCurrent).thenReturn(session);

            assertThrows(PacosException.class, () -> grantService.replacePermissions(snapshot, requested));
            assertTrue(tokens.findById(NAME).orElseThrow().getPermissions().isEmpty());
        }
    }

    @Test
    void whenAssignUnknownPermissionThenRejectUpdate() {
        tokenService.createToken(new ApiTokenForm(NAME, null, true));
        var snapshot = storedSnapshot();
        var requested = Set.of(Integer.MAX_VALUE);
        var session = authorizedSession();
        try (var current = mockStatic(VaadinSession.class)) {
            current.when(VaadinSession::getCurrent).thenReturn(session);

            assertThrows(PacosException.class, () -> grantService.replacePermissions(snapshot, requested));
        }
    }

    @Test
    void whenNoManagementPermissionThenRejectGrantAccess() {
        tokenService.createToken(new ApiTokenForm(NAME, null, true));
        var snapshot = storedSnapshot();
        var requested = Set.of(api.getId());
        VaadinSession session = mock(VaadinSession.class);
        UserSession actor = mock(UserSession.class);
        when(session.getAttribute(UserSession.class)).thenReturn(actor);
        try (var current = mockStatic(VaadinSession.class)) {
            current.when(VaadinSession::getCurrent).thenReturn(session);

            assertThrows(PacosException.class, () -> grantService.replacePermissions(snapshot, requested));
            assertTrue(tokens.findById(NAME).orElseThrow().getPermissions().isEmpty());
        }
    }

    @Test
    void whenNoSessionThenRejectGrantAccess() {
        tokenService.createToken(new ApiTokenForm(NAME, null, true));
        var snapshot = storedSnapshot();
        var requested = Set.of(api.getId());
        try (var current = mockStatic(VaadinSession.class)) {
            current.when(VaadinSession::getCurrent).thenReturn(null);

            assertThrows(PacosException.class, () -> grantService.replacePermissions(snapshot, requested));
        }
    }

    @Test
    void whenTokenRevokedThenRejectGrantUpdate() {
        tokenService.createToken(new ApiTokenForm(NAME, null, true));
        tokenService.revokeToken(NAME);
        var snapshot = storedSnapshot();
        var requested = Set.of(api.getId());
        var session = authorizedSession();
        try (var current = mockStatic(VaadinSession.class)) {
            current.when(VaadinSession::getCurrent).thenReturn(session);

            assertThrows(PacosException.class, () -> grantService.replacePermissions(snapshot, requested));
        }
    }

    @Test
    void whenTokenExpiredThenRejectGrantUpdate() {
        tokenService.createToken(new ApiTokenForm(NAME, LocalDate.now(), false));
        var snapshot = storedSnapshot();
        var requested = Set.of(api.getId());
        var session = authorizedSession();
        try (var current = mockStatic(VaadinSession.class)) {
            current.when(VaadinSession::getCurrent).thenReturn(session);

            assertThrows(PacosException.class, () -> grantService.replacePermissions(snapshot, requested));
        }
    }

    @Test
    void whenDeleteTokenThenRemoveAssignmentsAndPreserveCatalog() {
        tokenService.createToken(new ApiTokenForm(NAME, null, true));
        var session = authorizedSession();
        try (var current = mockStatic(VaadinSession.class)) {
            current.when(VaadinSession::getCurrent).thenReturn(session);
            grantService.replacePermissions(grantService.loadPermissionsConfig(NAME), Set.of(api.getId()));
            entityManager.flush();
            entityManager.clear();

            tokenService.removeToken(NAME);
            entityManager.flush();
            entityManager.clear();

            assertFalse(tokens.existsById(NAME));
            assertTrue(permissions.existsById(api.getId()));
            assertEquals(0L, ((Number) entityManager.createNativeQuery(
                    "SELECT COUNT(*) FROM APP_API_TOKEN_PERMISSION WHERE TOKEN_NAME = :name")
                    .setParameter("name", NAME).getSingleResult()).longValue());
        }
    }

    @Test
    void whenConcurrentEditorChangesGrantsThenRejectStaleSave() {
        tokenService.createToken(new ApiTokenForm(NAME, null, true));
        var session = authorizedSession();
        try (var current = mockStatic(VaadinSession.class)) {
            current.when(VaadinSession::getCurrent).thenReturn(session);
            var original = grantService.loadPermissionsConfig(NAME);
            grantService.replacePermissions(original, Set.of(api.getId()));

            var emptyPermissions = java.util.Collections.<Integer>emptySet();
            assertThrows(PacosException.class, () -> grantService.replacePermissions(original, emptyPermissions));
            assertEquals(Set.of(api), tokens.findById(NAME).orElseThrow().getPermissions());
        }
    }

    @Test
    void whenTokenRecreatedThenRejectOldEditor() {
        tokenService.createToken(new ApiTokenForm(NAME, null, true));
        var session = authorizedSession();
        try (var current = mockStatic(VaadinSession.class)) {
            current.when(VaadinSession::getCurrent).thenReturn(session);
            var old = grantService.loadPermissionsConfig(NAME);
            tokenService.removeToken(NAME);
            entityManager.flush();
            entityManager.clear();
            tokenService.createToken(new ApiTokenForm(NAME, null, true));

            var requested = Set.of(api.getId());
            assertThrows(PacosException.class, () -> grantService.replacePermissions(old, requested));
            assertTrue(tokens.findById(NAME).orElseThrow().getPermissions().isEmpty());
        }
    }

    private ApiTokenPermissionSnapshot storedSnapshot() {
        var token = tokens.findById(NAME).orElseThrow();
        return new ApiTokenPermissionSnapshot(NAME, token.getCreationTime(), Set.of(), List.of());
    }

    private AppPermission findPermission(String key) {
        return permissions.findAll().stream().filter(p -> key.equals(p.getKey())).findFirst().orElseThrow();
    }

    private VaadinSession authorizedSession() {
        VaadinSession session = mock(VaadinSession.class);
        UserSession actor = mock(UserSession.class);
        when(session.getAttribute(UserSession.class)).thenReturn(actor);
        when(actor.hasPermission(ApiPermissions.GENERATE_TOKEN)).thenReturn(true);
        return session;
    }
}
