package org.pacos.core.component.token.dto;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

import org.pacos.core.component.security.dto.AppPermissionConfig;

/** Original state of a permission editor, without the token credential. */
public record ApiTokenPermissionSnapshot(String tokenName, LocalDateTime createdAt,
                                         Set<Integer> assignedIds, List<AppPermissionConfig> permissions) {

    public ApiTokenPermissionSnapshot {
        assignedIds = Set.copyOf(assignedIds);
        permissions = List.copyOf(permissions);
    }
}
