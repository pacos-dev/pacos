package org.pacos.core.component.credential.service;

import com.vaadin.flow.server.VaadinSession;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.pacos.base.credential.CredentialAccessException;
import org.pacos.base.credential.CredentialDescriptor;
import org.pacos.base.credential.CredentialQuery;
import org.pacos.base.credential.CredentialReference;
import org.pacos.base.credential.CredentialService;
import org.pacos.base.credential.ResolvedCredential;
import org.pacos.base.session.UserSession;

/**
 * Plugin-scoped read-only credential facade.
 *
 * <p>The plugin identity is supplied by the host during plugin-context creation and cannot be
 * selected or overridden by plugin code. Interactive Vaadin calls also require access
 * for the authenticated user. Administrative metadata is reduced to the public
 * non-secret descriptor before it crosses the plugin API boundary.</p>
 */
public final class PluginCredentialService implements CredentialService {

    private final CredentialVaultService credentialVaultService;
    private final CredentialAccessContext accessContext;

    public PluginCredentialService(CredentialVaultService credentialVaultService, String pluginId) {
        this.credentialVaultService = Objects.requireNonNull(credentialVaultService);
        this.accessContext = CredentialAccessContext.forPlugin(pluginId);
    }

    @Override
    public List<CredentialDescriptor> findAvailable(CredentialQuery query) {
        CredentialAccessContext user = currentUserContext();
        List<CredentialAdminDescriptor> granted = credentialVaultService.findAvailable(query, accessContext);
        if (user == null) {
            return granted.stream().map(PluginCredentialService::toPluginDescriptor).toList();
        }
        Set<UUID> visible = credentialVaultService.findAvailable(query, user).stream()
                .map(CredentialAdminDescriptor::id)
                .collect(Collectors.toSet());
        return granted.stream()
                .filter(descriptor -> visible.contains(descriptor.id()))
                .map(PluginCredentialService::toPluginDescriptor)
                .toList();
    }

    @Override
    public CredentialDescriptor findById(CredentialReference reference) {
        checkUserAccess(reference);
        return toPluginDescriptor(credentialVaultService.findById(reference, accessContext));
    }

    @Override
    public ResolvedCredential resolve(CredentialReference reference) {
        checkUserAccess(reference);
        return credentialVaultService.resolve(reference, accessContext);
    }

    /** Restricts interactive requests to keys visible to the authenticated user. */
    private void checkUserAccess(CredentialReference reference) {
        CredentialAccessContext user = currentUserContext();
        if (user != null) {
            credentialVaultService.findById(reference, user);
        }
    }

    /** Retrieves the authenticated host identity for an interactive request. */
    private CredentialAccessContext currentUserContext() {
        if (VaadinSession.getCurrent() == null) {
            return null;
        }
        UserSession session = UserSession.getCurrent();
        if (session == null) {
            throw new CredentialAccessException("Credential access denied");
        }
        return CredentialAccessContext.forUser(session.getUserId());
    }

    private static CredentialDescriptor toPluginDescriptor(CredentialAdminDescriptor descriptor) {
        return new CredentialDescriptor(
                descriptor.id(),
                descriptor.name(),
                descriptor.description(),
                descriptor.type(),
                descriptor.configuredFields(),
                descriptor.configuredFiles());
    }
}
