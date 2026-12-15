package org.pacos.core.component.token.service;

import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.pacos.base.exception.PacosException;
import org.pacos.base.security.PermissionScope;
import org.pacos.core.component.plugin.manager.runtime.PermissionDefinition;
import org.pacos.core.component.plugin.manager.runtime.PluginActivation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ApiPermissionCatalogTest {

    private static final String READ = "proxy.api.server.read";
    private final ApiPermissionCatalog catalog = new ApiPermissionCatalog();

    @Test
    void whenRegisterThenExposeOnlyApiKeysToOwningActivation() {
        var activation = activation("proxy");
        catalog.register(activation, Set.of(api(READ), new PermissionDefinition("proxy.view", "View", "Proxy", "")));

        assertEquals(Set.of(READ), catalog.activeKeys());
        assertEquals(Set.of(READ), catalog.keysFor(activation.id(), "proxy"));
        assertTrue(catalog.keysFor(activation.id(), "database").isEmpty());
        assertTrue(catalog.keysFor(UUID.randomUUID(), "proxy").isEmpty());
    }

    @Test
    void whenForeignNamespaceOrConflictingDefinitionThenRejectRegistration() {
        var activation = activation("database");
        var foreign = Set.of(api(READ));
        assertThrows(PacosException.class, () -> catalog.register(activation, foreign));
        var duplicate = Set.of(api("database.api.query.execute"),
                new PermissionDefinition("database.api.query.execute", "Different label", "Database", "", PermissionScope.API));
        assertThrows(PacosException.class, () -> catalog.register(activation, duplicate));
        assertTrue(catalog.activeKeys().isEmpty());
    }

    @Test
    void whenDuplicateOwnerThenRejectAndPreserveOriginalActivation() {
        var first = activation("proxy");
        var second = activation("proxy");
        var definitions = Set.of(api(READ));
        catalog.register(first, definitions);

        assertThrows(PacosException.class, () -> catalog.register(second, definitions));
        assertEquals(Set.of(READ), catalog.keysFor(first.id(), "proxy"));
        assertTrue(catalog.keysFor(second.id(), "proxy").isEmpty());
    }

    @Test
    void whenRemoveAndReinstallThenOnlyReplacementActivationOwnsKeys() {
        var original = activation("proxy");
        var replacement = activation("proxy");
        var definitions = Set.of(api(READ));
        catalog.register(original, definitions);
        catalog.remove(original);
        assertTrue(catalog.activeKeys().isEmpty());
        catalog.register(replacement, definitions);
        catalog.remove(original);

        assertTrue(catalog.keysFor(original.id(), "proxy").isEmpty());
        assertEquals(Set.of(READ), catalog.keysFor(replacement.id(), "proxy"));
    }

    @Test
    void whenRedefineExistingActivationThenReject() {
        var activation = activation("proxy");
        catalog.register(activation, Set.of(api(READ)));
        var changed = Set.of(api("proxy.api.server.control"));

        assertThrows(PacosException.class, () -> catalog.register(activation, changed));
        assertEquals(Set.of(READ), catalog.activeKeys());
    }

    @Test
    void whenRegisterMalformedApiKeyThenRejectRegistration() {
        var activation = activation("proxy");
        for (String key : Set.of("proxy.api.", "proxy.api.1read", "proxy.api.Read", "proxy.api.read_")) {
            var definitions = Set.of(api(key));
            assertThrows(PacosException.class, () -> catalog.register(activation, definitions));
        }
        assertTrue(catalog.activeKeys().isEmpty());
    }

    @Test
    void whenRegisterRepeatedApiSegmentsThenPreserveValidKey() {
        var activation = activation("proxy");
        var key = "proxy.api.read.api.1";
        catalog.register(activation, Set.of(api(key)));

        assertEquals(Set.of(key), catalog.activeKeys());
    }

    @Test
    void whenRegisterLongMalformedApiKeyThenRejectRegistration() {
        var activation = activation("proxy");
        var definitions = Set.of(api("proxy.api." + "a.api.".repeat(2048) + "!"));

        assertThrows(PacosException.class, () -> catalog.register(activation, definitions));
    }

    private static PluginActivation activation(String name) {
        return new PluginActivation(UUID.randomUUID(), "org.pacos.plugin", name, "1");
    }

    private static PermissionDefinition api(String key) {
        return new PermissionDefinition(key, "Operation", "Test", "", PermissionScope.API);
    }
}
