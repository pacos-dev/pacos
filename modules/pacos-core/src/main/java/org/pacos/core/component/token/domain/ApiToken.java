package org.pacos.core.component.token.domain;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.Table;

import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import org.pacos.base.security.PermissionScope;
import org.pacos.core.component.security.domain.AppPermission;
import org.pacos.core.config.database.AbstractEntity;

/**
 * Credential and explicit permissions of an external API client.
 */
@Entity
@Table(name = "app_api_token")
@Getter(AccessLevel.PUBLIC)
@EqualsAndHashCode(of = "name", callSuper = false)
public class ApiToken extends AbstractEntity {

    @Id
    @Column(name = "name")
    private String name;

    @Column(name = "token")
    private String token;

    @Column(name = "expired_on")
    private LocalDate expiredOn;

    @Column(name = "status")
    @Enumerated(EnumType.STRING)
    private ApiTokenStatus status;

    @Getter(AccessLevel.NONE)
    @ManyToMany
    @JoinTable(name = "APP_API_TOKEN_PERMISSION",
            joinColumns = @JoinColumn(name = "token_name"),
            inverseJoinColumns = @JoinColumn(name = "permission_id"))
    // JPA owns this persistent association; transient would break the mapped token permissions.
    @SuppressWarnings("java:S1948")
    private Set<AppPermission> permissions = new HashSet<>();

    public Set<AppPermission> getPermissions() {
        return Set.copyOf(permissions);
    }

    public void replacePermissions(Set<AppPermission> updatedPermissions) {
        if (updatedPermissions.stream().anyMatch(p -> p.getScope() != PermissionScope.API)) {
            throw new IllegalArgumentException("Only API permissions can be assigned to tokens");
        }
        permissions.clear();
        permissions.addAll(updatedPermissions);
    }

    public ApiToken() {
    }

    public ApiToken(String name, String token, LocalDate expiredOn) {
        this.name = name;
        this.token = token;
        this.expiredOn = expiredOn;
        this.status = ApiTokenStatus.ACTIVE;
    }

}
