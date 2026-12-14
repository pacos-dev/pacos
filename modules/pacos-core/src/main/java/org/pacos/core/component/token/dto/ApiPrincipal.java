package org.pacos.core.component.token.dto;

import java.util.Set;

/** Authenticated external application, without its secret. */
public record ApiPrincipal(String name, Set<String> permissions) {

    public ApiPrincipal {
        permissions = Set.copyOf(permissions);
    }
}
