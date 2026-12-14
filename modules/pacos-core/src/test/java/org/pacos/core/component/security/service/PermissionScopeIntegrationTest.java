package org.pacos.core.component.security.service;

import java.util.List;
import java.util.Set;

import org.config.IntegrationTestContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.pacos.base.exception.PacosException;
import org.pacos.base.security.Permission;
import org.pacos.base.security.PermissionName;
import org.pacos.base.security.PermissionScope;
import org.pacos.core.component.plugin.manager.runtime.PermissionDefinition;
import org.pacos.core.component.security.domain.Role;
import org.pacos.core.component.security.dto.RoleDTO;
import org.pacos.core.component.security.repository.PermissionRepository;
import org.springframework.beans.factory.annotation.Autowired;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PermissionScopeIntegrationTest extends IntegrationTestContext {

    private static final PermissionDefinition UI = new PermissionDefinition("scope.test.view", "View", "Test", "");
    private static final PermissionDefinition API =
            new PermissionDefinition("scope.test.api.read", "Read", "Test", "", PermissionScope.API);

    @Autowired
    private PermissionService service;
    @Autowired
    private PermissionRepository repository;

    @BeforeEach
    void registerPermissions() {
        service.resolvePermissionDefinition(List.of(UI, API));
    }

    @Test
    void whenDiscoverApiPermissionThenPreserveScope() {
        assertEquals(PermissionScope.UI, PermissionDefinition.copyOf(UI).getScope());
        assertEquals(PermissionScope.API, PermissionDefinition.copyOf(API).getScope());
        assertTrue(repository.findAllByScopeOrderByCategoryAscKeyAsc(PermissionScope.API).stream()
                .anyMatch(p -> API.getKey().equals(p.getKey())));
    }

    @Test
    void whenLoadRolePermissionsThenExcludeApiPermissions() {
        var role = new RoleDTO();
        role.setId(Role.ROOT_ROLE);

        var config = service.loadPermissionsConfig(role);

        assertTrue(config.stream().anyMatch(p -> UI.getKey().equals(p.getKey())));
        assertFalse(config.stream().anyMatch(p -> API.getKey().equals(p.getKey())));
        var effective = service.loadUserPermission(2, Set.of(Role.ROOT_ROLE));
        assertTrue(effective.contains(new PermissionName(UI.getKey())));
        assertFalse(effective.contains(new PermissionName(API.getKey())));
    }

    @Test
    void whenAssignApiPermissionToRoleThenReject() {
        var id = repository.findAllByScopeOrderByCategoryAscKeyAsc(PermissionScope.API).stream()
                .filter(p -> API.getKey().equals(p.getKey())).findFirst().orElseThrow().getId();

        assertThrows(PacosException.class, () -> service.savePermissionState(id, true, Role.GUEST_ROLE));
    }

    @Test
    void whenRedefineExistingPermissionScopeThenReject() {
        var conflicting = List.<Permission>of(
                new PermissionDefinition(UI.getKey(), "Read", "Test", "", PermissionScope.API));

        assertThrows(PacosException.class, () -> service.resolvePermissionDefinition(conflicting));
        assertTrue(repository.findAllByScopeOrderByCategoryAscKeyAsc(PermissionScope.UI).stream()
                .anyMatch(p -> UI.getKey().equals(p.getKey())));
    }
}
