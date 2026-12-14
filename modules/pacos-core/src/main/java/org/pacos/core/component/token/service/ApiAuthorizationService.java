package org.pacos.core.component.token.service;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import org.pacos.base.security.PermissionScope;
import org.pacos.core.component.security.domain.AppPermission;
import org.pacos.core.component.token.domain.ApiTokenStatus;
import org.pacos.core.component.token.dto.ApiPrincipal;
import org.pacos.core.component.token.repository.ApiTokenRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Resolves current external-token grants and checks the active plugin's declared permission. */
@Service
public class ApiAuthorizationService {

    private final ApiTokenRepository tokens;
    private final ApiPermissionCatalog catalog;

    public ApiAuthorizationService(ApiTokenRepository tokens, ApiPermissionCatalog catalog) {
        this.tokens = tokens;
        this.catalog = catalog;
    }

    @Transactional(value = "coreTransactionManager", readOnly = true)
    public Optional<ApiPrincipal> authenticate(String credential) {
        if (credential == null || credential.isBlank()) {
            return Optional.empty();
        }
        return tokens.findActiveWithPermissions(credential, LocalDate.now(), ApiTokenStatus.ACTIVE)
                .map(token -> new ApiPrincipal(token.getName(), token.getPermissions().stream()
                        .filter(p -> p.getScope() == PermissionScope.API)
                        .map(AppPermission::getKey).collect(Collectors.toUnmodifiableSet())));
    }

    public boolean isAuthorized(ApiPrincipal principal, UUID activationId, String pluginName, String permission) {
        return principal != null && permission != null && principal.permissions().contains(permission)
                && catalog.keysFor(activationId, pluginName).contains(permission);
    }
}
