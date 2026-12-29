package org.pacos.core.component.credential.service;

import com.vaadin.flow.server.VaadinSession;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.pacos.base.credential.CredentialAccessException;
import org.pacos.base.credential.CredentialDescriptor;
import org.pacos.base.credential.CredentialQuery;
import org.pacos.base.credential.CredentialReference;
import org.pacos.base.credential.ResolvedCredential;
import org.pacos.base.session.UserSession;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PluginCredentialServiceTest {

    @Test
    void whenFindAvailableThenUseBoundPluginIdentityAndExposeOnlyPluginMetadata() {
        CredentialVaultService vaultService = mock(CredentialVaultService.class);
        CredentialAdminDescriptor adminDescriptor = adminDescriptor();
        when(vaultService.findAvailable(any(), any())).thenReturn(List.of(adminDescriptor));
        PluginCredentialService service = new PluginCredentialService(vaultService, "apinity");

        List<CredentialDescriptor> result = service.findAvailable(new CredentialQuery(null, null));

        assertEquals(List.of(pluginDescriptor(adminDescriptor)), result);
        verify(vaultService).findAvailable(new CredentialQuery(null, null),
                CredentialAccessContext.forPlugin("apinity"));
    }

    @Test
    void whenFindByIdThenUseBoundPluginIdentityAndExposeOnlyPluginMetadata() {
        CredentialVaultService vaultService = mock(CredentialVaultService.class);
        CredentialReference reference = new CredentialReference(UUID.randomUUID());
        CredentialAdminDescriptor adminDescriptor = adminDescriptor();
        when(vaultService.findById(reference, CredentialAccessContext.forPlugin("apinity")))
                .thenReturn(adminDescriptor);
        PluginCredentialService service = new PluginCredentialService(vaultService, "apinity");

        assertEquals(pluginDescriptor(adminDescriptor), service.findById(reference));
    }

    @Test
    void whenResolveThenUseBoundPluginIdentity() {
        CredentialVaultService vaultService = mock(CredentialVaultService.class);
        CredentialReference reference = new CredentialReference(UUID.randomUUID());
        ResolvedCredential resolved = mock(ResolvedCredential.class);
        when(vaultService.resolve(reference, CredentialAccessContext.forPlugin("apinity")))
                .thenReturn(resolved);
        PluginCredentialService service = new PluginCredentialService(vaultService, "apinity");

        assertSame(resolved, service.resolve(reference));
    }

    @Test
    void whenCallFindAvailableThenIntersectUserAndPluginGrants() {
        try (VaultSession ignored = new VaultSession()) {
            CredentialVaultService vault = mock(CredentialVaultService.class);
            CredentialAdminDescriptor both = adminDescriptor();
            CredentialQuery query = CredentialQuery.all();
            when(vault.findAvailable(query, CredentialAccessContext.forUser(7)))
                    .thenReturn(List.of(both, adminDescriptor()));
            when(vault.findAvailable(query, CredentialAccessContext.forPlugin("ai")))
                    .thenReturn(List.of(adminDescriptor(), both));
            PluginCredentialService service = new PluginCredentialService(vault, "ai");
            assertEquals(List.of(pluginDescriptor(both)), service.findAvailable(query));
        }
    }

    @Test
    void whenCallResolveThenRejectCredentialUnavailableToUser() {
        try (VaultSession ignored = new VaultSession()) {
            CredentialVaultService vault = mock(CredentialVaultService.class);
            CredentialReference reference = new CredentialReference(UUID.randomUUID());
            when(vault.findById(reference, CredentialAccessContext.forUser(7)))
                    .thenThrow(new CredentialAccessException("Denied"));
            PluginCredentialService service = new PluginCredentialService(vault, "ai");
            assertThrows(CredentialAccessException.class, () -> service.resolve(reference));
            verify(vault, never()).resolve(reference, CredentialAccessContext.forPlugin("ai"));
        }
    }

    private static final class VaultSession implements AutoCloseable {
        private final VaadinSession previous = VaadinSession.getCurrent();
        private final VaadinSession current = mock(VaadinSession.class);

        private VaultSession() {
            UserSession user = mock(UserSession.class);
            when(user.getUserId()).thenReturn(7);
            when(current.getAttribute(UserSession.class)).thenReturn(user);
            VaadinSession.setCurrent(current);
        }

        @Override
        public void close() {
            VaadinSession.setCurrent(previous);
        }
    }

    private static CredentialAdminDescriptor adminDescriptor() {
        return new CredentialAdminDescriptor(
                UUID.randomUUID(), "Production API", "Production credentials", "bearer-token",
                7, CredentialVisibility.PRIVATE, Instant.now(), Instant.now(),
                Set.of("token"), Set.of(), true);
    }

    private static CredentialDescriptor pluginDescriptor(CredentialAdminDescriptor descriptor) {
        return new CredentialDescriptor(
                descriptor.id(), descriptor.name(), descriptor.description(), descriptor.type(),
                descriptor.configuredFields(), descriptor.configuredFiles());
    }
}
