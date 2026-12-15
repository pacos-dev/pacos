package org.pacos.core.component.token.service;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import jakarta.persistence.EntityManager;

import org.config.IntegrationTestContext;
import org.config.VaadinMock;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.pacos.base.exception.PacosException;
import org.pacos.base.security.PermissionScope;
import org.pacos.base.session.UserDTO;
import org.pacos.core.component.plugin.manager.runtime.PermissionDefinition;
import org.pacos.core.component.plugin.manager.runtime.PluginActivation;
import org.pacos.core.component.security.service.PermissionService;
import org.pacos.core.component.token.dto.ApiTokenForm;
import org.springframework.beans.factory.annotation.Autowired;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ApiAuthorizationServiceIntegrationTest extends IntegrationTestContext {

    private static final String READ = "fixture.api.read";
    private static final PermissionDefinition DEFINITION =
            new PermissionDefinition(READ, "Read", "Fixture", "", PermissionScope.API);

    @Autowired
    private ApiTokenService tokens;
    @Autowired
    private ApiAuthorizationService authorization;
    @Autowired
    private ApiTokenPermissionService grants;
    @Autowired
    private PermissionService permissions;
    @Autowired
    private ApiPermissionCatalog catalog;
    @Autowired
    private EntityManager entityManager;

    private PluginActivation activation;

    @BeforeEach
    void prepare() {
        VaadinMock.mockSystem();
        activation = new PluginActivation(UUID.randomUUID(), "org.pacos.plugin", "fixture", "1");
        permissions.resolvePermissionDefinition(List.of(DEFINITION));
        catalog.register(activation, Set.of(DEFINITION));
    }

    @AfterEach
    void cleanup() {
        catalog.remove(activation);
    }

    @Test
    void whenGrantEditedThenNextAuthenticationUsesCurrentGrants() {
        var token = tokens.createManagedToken(new ApiTokenForm("external", null, true));
        var original = authorization.authenticate(token.token()).orElseThrow();
        assertTrue(original.permissions().isEmpty());
        assertFalse(authorization.isAuthorized(original, activation.id(), "fixture", READ));
        var snapshot = grants.loadPermissionsConfig(token.name());
        int id = snapshot.permissions().stream().filter(p -> READ.equals(p.getKey())).findFirst().orElseThrow().getId();
        grants.replacePermissions(snapshot, Set.of(id));
        entityManager.flush();
        entityManager.clear();

        var allowed = authorization.authenticate(token.token()).orElseThrow();
        assertEquals(Set.of(READ), allowed.permissions());
        assertTrue(authorization.isAuthorized(allowed, activation.id(), "fixture", READ));
        assertFalse(authorization.isAuthorized(allowed, activation.id(), "foreign", READ));
        assertFalse(authorization.isAuthorized(allowed, UUID.randomUUID(), "fixture", READ));
        assertFalse(authorization.isAuthorized(allowed, activation.id(), "fixture", "fixture.api.unknown"));
        grants.replacePermissions(grants.loadPermissionsConfig(token.name()), Set.of());
        entityManager.flush();
        entityManager.clear();

        assertTrue(authorization.authenticate(token.token()).orElseThrow().permissions().isEmpty());
    }

    @Test
    void whenActivationRemovedThenGrantInertAndOnlyExistingAssignmentCanBeRemoved() {
        var first = tokens.createManagedToken(new ApiTokenForm("assigned", null, true));
        var second = tokens.createManagedToken(new ApiTokenForm("unassigned", null, true));
        var snapshot = grants.loadPermissionsConfig(first.name());
        int id = snapshot.permissions().stream().filter(p -> READ.equals(p.getKey())).findFirst().orElseThrow().getId();
        grants.replacePermissions(snapshot, Set.of(id));
        entityManager.flush();
        entityManager.clear();

        var principal = authorization.authenticate(first.token()).orElseThrow();
        catalog.remove(activation);

        assertFalse(authorization.isAuthorized(principal, activation.id(), "fixture", READ));
        assertTrue(grants.loadPermissionsConfig(first.name()).permissions().stream().anyMatch(p -> p.isActive()));
        var unassigned = grants.loadPermissionsConfig(second.name());
        assertTrue(unassigned.permissions().stream().noneMatch(p -> READ.equals(p.getKey())));
        var requested = Set.of(id);
        assertThrows(PacosException.class, () -> grants.replacePermissions(unassigned, requested));
    }

    @Test
    void whenExpiredRevokedRemovedOrMissingThenAuthenticationFails() {
        var expired = tokens.createToken(new ApiTokenForm("expired", LocalDate.now(), false));
        var revoked = tokens.createManagedToken(new ApiTokenForm("revoked", null, true));
        var removed = tokens.createManagedToken(new ApiTokenForm("removed", null, true));
        tokens.revokeManagedToken(revoked.name());
        tokens.removeManagedToken(removed.name());
        entityManager.flush();
        entityManager.clear();

        assertTrue(authorization.authenticate(expired.token()).isEmpty());
        assertTrue(authorization.authenticate(revoked.token()).isEmpty());
        assertTrue(authorization.authenticate(removed.token()).isEmpty());
        assertTrue(authorization.authenticate(null).isEmpty());
        assertTrue(authorization.authenticate(" ").isEmpty());
        assertTrue(authorization.authenticate("invalid").isEmpty());
    }

    @Test
    void whenUserLacksExistingManagementPermissionsThenRejectAllInteractiveMutations() {
        var token = tokens.createManagedToken(new ApiTokenForm("protected", null, true));
        VaadinMock.mockSystem(new UserDTO(7, "regular", 0));
        var requested = new ApiTokenForm("unauthorized", null, true);

        assertThrows(PacosException.class, () -> tokens.createManagedToken(requested));
        String name = token.name();
        assertThrows(PacosException.class, () -> tokens.revokeManagedToken(name));
        assertThrows(PacosException.class, () -> tokens.removeManagedToken(name));
        assertTrue(authorization.authenticate(token.token()).isPresent());
        assertTrue(tokens.findAll().stream().noneMatch(t -> t.name().equals("unauthorized")));
    }
}
