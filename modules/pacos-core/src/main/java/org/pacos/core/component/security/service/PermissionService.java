package org.pacos.core.component.security.service;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import org.pacos.base.exception.PacosException;
import org.pacos.base.security.Permission;
import org.pacos.base.security.PermissionName;
import org.pacos.base.security.PermissionScope;
import org.pacos.base.session.UserDTO;
import org.pacos.core.component.security.domain.AppPermission;
import org.pacos.core.component.security.domain.Role;
import org.pacos.core.component.security.dto.AppPermissionConfig;
import org.pacos.core.component.security.dto.RoleDTO;
import org.pacos.core.component.security.repository.PermissionRepository;
import org.pacos.core.component.security.repository.RoleRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PermissionService {

    private static final Logger LOG = LoggerFactory.getLogger(PermissionService.class);
    private final PermissionRepository permissionRepository;
    private final RoleRepository roleRepository;

    public PermissionService(PermissionRepository permissionRepository, RoleRepository roleRepository) {
        this.permissionRepository = permissionRepository;
        this.roleRepository = roleRepository;
    }

    @Transactional("coreTransactionManager")
    public int resolvePermissionDefinition(Collection<Permission> incomingActions) {
        Map<String, PermissionScope> scopes = new HashMap<>();
        permissionRepository.findAll().forEach(p -> scopes.put(p.getKey(), p.getScope()));
        Map<String, Permission> missing = new HashMap<>();
        for (Permission permission : incomingActions) {
            PermissionScope scope = Objects.requireNonNull(permission.getScope());
            PermissionScope previous = scopes.putIfAbsent(permission.getKey(), scope);
            if (previous != null && previous != scope) {
                throw new PacosException("Conflicting permission scope for " + permission.getKey());
            }
            if (previous == null) {
                missing.put(permission.getKey(), permission);
            }
        }

        if (!missing.isEmpty()) {
            LOG.info("Adding missing action definition for {} actions", incomingActions.size());
            permissionRepository.saveAll(missing.values().stream().map(AppPermission::new).collect(Collectors.toSet()));
        }
        return missing.size();
    }

    @Transactional("coreTransactionManager")
    public List<AppPermissionConfig> loadPermissionsConfig(RoleDTO roleDTO) {
        Set<AppPermission> rolePermissions = roleRepository.findById(roleDTO.getId()).map(Role::getAppPermissions).orElse(Set.of());
        List<AppPermission> allPermissions = permissionRepository.findAllByScopeOrderByCategoryAscKeyAsc(PermissionScope.UI);
        return allPermissions.stream().map(p ->
                        new AppPermissionConfig(p.getId(), p.getKey(), p.getLabel(), p.getCategory(), p.getDescription(), rolePermissions.contains(p)))
                .toList();
    }

    @Transactional("coreTransactionManager")
    public void savePermissionState(Integer permissionId, Boolean state, Integer roleId) {
        if (Boolean.TRUE.equals(state)) {
            var permission = permissionRepository.findById(permissionId)
                    .orElseThrow(() -> new PacosException("Permission not found"));
            if (permission.getScope() != PermissionScope.UI) {
                throw new PacosException("Only UI permissions can be assigned to roles");
            }
            permissionRepository.addPermissionForRole(permissionId, roleId);
        } else {
            permissionRepository.removePermissionFromRole(permissionId, roleId);
        }
    }

    public Set<PermissionName> loadUserPermission(int userId, Set<Integer> roleIds) {
        if (userId != UserDTO.GUEST_ID && roleIds.contains(Role.ROOT_ROLE)) {
            return permissionRepository.findAll().stream()
                    .filter(p -> p.getScope() == PermissionScope.UI)
                    .map(p -> new PermissionName(p.getKey())).collect(Collectors.toSet());
        }
        return permissionRepository.findAllByUserId(userId)
                .stream().filter(Objects::nonNull)
                .map(PermissionName::new)
                .collect(Collectors.toSet());
    }
}