package org.pacos.core.component.plugin.manager.runtime;

import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PluginRuntimeContractTest {

    @Test
    void whenRuntimeHasNoOptionalExtensionsThenReturnEmptyContracts() {
        var runtime = mock(PluginRuntime.class, CALLS_REAL_METHODS);
        assertTrue(runtime.discoverPermissions().isEmpty());
        assertTrue(runtime.activationListeners().isEmpty());
        assertTrue(runtime.dependencyPreparations().isEmpty());
        assertTrue(runtime.discoverAutomationExtensions().blocks().isEmpty());
        assertTrue(runtime.discoverAutomationExtensions().cleanupListeners().isEmpty());
        assertTrue(runtime.automationListeners().isEmpty());
    }

    @Test
    void whenListenerDoesNotImplementRemovalThenDefaultCallbackIsNoOp() {
        var activation = new PluginActivation(UUID.randomUUID(), "org.pacos.plugin", "probe", "1.0");
        var listener = mock(PluginActivationListener.class, CALLS_REAL_METHODS);
        assertDoesNotThrow(() -> listener.removed(activation));
        verify(listener, never()).initialized(any(), anySet());
    }
}
