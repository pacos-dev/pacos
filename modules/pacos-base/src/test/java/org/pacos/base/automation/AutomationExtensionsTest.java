package org.pacos.base.automation;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AutomationExtensionsTest {

    @Test
    void whenCreateExtensionsThenRetainImmutableCopies() {
        var cleanup = mock(AutomationExecutionListener.class);
        var blocks = new ArrayList<ExecutableBlock<?>>();
        var listeners = new ArrayList<>(List.of(cleanup));
        var extensions = new AutomationExtensions(blocks, listeners);
        listeners.clear();
        assertEquals(List.of(cleanup), extensions.cleanupListeners());
        assertTrue(extensions.blocks().isEmpty());
        var stored = extensions.cleanupListeners();
        assertThrows(UnsupportedOperationException.class, stored::clear);
    }

    @Test
    void whenPluginRemovedThenPrepareDependencyShutdown() {
        var listener = mock(AutomationPluginListener.class, CALLS_REAL_METHODS);
        var activation = UUID.randomUUID();
        listener.pluginRemoved(activation);
        verify(listener).prepareForDependencyShutdown(activation);
    }
}
