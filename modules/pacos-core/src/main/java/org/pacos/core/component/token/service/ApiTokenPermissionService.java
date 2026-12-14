package org.pacos.core.component.token.service;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import org.pacos.base.exception.PacosException;
import org.pacos.base.security.PermissionScope;
import org.pacos.core.component.security.domain.AppPermission;
import org.pacos.core.component.security.dto.AppPermissionConfig;
import org.pacos.core.component.security.repository.PermissionRepository;
import org.pacos.core.component.token.ApiPermissions;
import org.pacos.core.component.token.domain.ApiToken;
import org.pacos.core.component.token.dto.ApiTokenPermissionSnapshot;
import org.pacos.core.component.token.repository.ApiTokenRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Manages explicit API grants independently of token generation and rotation. */
@Service
public class ApiTokenPermissionService {

    private final ApiTokenRepository tokens;
    private final PermissionRepository permissions;
    private final ApiPermissionCatalog catalog;

    public ApiTokenPermissionService(ApiTokenRepository tokens, PermissionRepository permissions, ApiPermissionCatalog catalog) {
        this.tokens = tokens;
        this.permissions = permissions;
        this.catalog = catalog;
    }

    @Transactional("coreTransactionManager")
    public ApiTokenPermissionSnapshot loadPermissionsConfig(String tokenName) {
        TokenManagementAccess.require(ApiPermissions.GENERATE_TOKEN);
        var token = tokens.findById(tokenName)
                .orElseThrow(() -> new PacosException("Token not found"));
        requireActive(token);
        Set<AppPermission> assigned = token.getPermissions();
        Set<String> activeKeys = catalog.activeKeys();
        List<AppPermissionConfig> available = permissions.findAllByScopeOrderByCategoryAscKeyAsc(PermissionScope.API).stream()
                .filter(p -> activeKeys.contains(p.getKey()) || assigned.contains(p))
                .map(p -> new AppPermissionConfig(p.getId(), p.getKey(), p.getLabel(),
                        p.getCategory(), activeKeys.contains(p.getKey()) ? p.getDescription()
                                : "Currently unavailable. Remove this grant to revoke future access.", assigned.contains(p)))
                .toList();
        return new ApiTokenPermissionSnapshot(tokenName, token.getCreationTime(), assignedIds(token), available);
    }

    @Transactional("coreTransactionManager")
    public void replacePermissions(ApiTokenPermissionSnapshot snapshot, Set<Integer> permissionIds) {
        TokenManagementAccess.require(ApiPermissions.GENERATE_TOKEN);
        Set<Integer> requested = Set.copyOf(permissionIds);
        ApiToken token = tokens.findForPermissionUpdate(snapshot.tokenName())
                .orElseThrow(() -> new PacosException("Token not found"));
        requireActive(token);
        if (!Objects.equals(snapshot.createdAt(), token.getCreationTime())
                || !snapshot.assignedIds().equals(assignedIds(token))) {
            throw new PacosException("Token permissions changed. Reopen the editor and try again.");
        }
        Set<String> activeKeys = catalog.activeKeys();
        List<AppPermission> selected = permissions.findAllById(requested);
        if (selected.size() != requested.size()
                || selected.stream().anyMatch(p -> p.getScope() != PermissionScope.API
                        || (!activeKeys.contains(p.getKey()) && !snapshot.assignedIds().contains(p.getId())))) {
            throw new PacosException("Only registered API permissions can be assigned to tokens");
        }
        token.replacePermissions(new HashSet<>(selected));
    }

    private static Set<Integer> assignedIds(ApiToken token) {
        return token.getPermissions().stream().map(AppPermission::getId)
                .collect(Collectors.toUnmodifiableSet());
    }

    private static void requireActive(ApiToken token) {
        if (!token.getStatus().isActive() || (token.getExpiredOn() != null
                && !token.getExpiredOn().isAfter(LocalDate.now()))) {
            throw new PacosException("Token is not active");
        }
    }

}
