package org.pacos.core.component.plugin.manager.runtime;

import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.pacos.base.component.statusbar.StatusBarExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

class StatusBarDiscoveryTest {
    @Test
    void whenCreatePluginExtensionsThenRetainImmutableStatusBarSnapshot() {
        StatusBarExtension extension = mock(StatusBarExtension.class);
        Set<StatusBarExtension> source = new HashSet<>(Set.of(extension));
        PluginExtensions extensions = new PluginExtensions(Set.of(), Set.of(), Set.of(), Set.of(), source);
        source.clear();
        assertEquals(Set.of(extension), extensions.statusBarExtensions());
        assertThrows(UnsupportedOperationException.class, () -> extensions.statusBarExtensions().clear());
    }

    @Test
    void whenCreateLegacyPluginExtensionsThenStatusBarIsEmpty() {
        assertTrue(new PluginExtensions(Set.of(), Set.of(), Set.of(), Set.of()).statusBarExtensions().isEmpty());
    }
}
