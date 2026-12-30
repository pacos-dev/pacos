package org.pacos.core.component.plugin.manager.runtime;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.pacos.base.automation.AutomationExecutionListener;
import org.pacos.base.automation.AutomationExtensions;
import org.pacos.base.automation.AutomationPluginListener;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AutomationRuntimeNotificationsTest {

    private final PluginRuntime consumer = mock(PluginRuntime.class);
    private final PluginRuntime provider = mock(PluginRuntime.class);
    private final UUID owner = UUID.randomUUID();
    private final AutomationRuntimeNotifications notifications =
            new AutomationRuntimeNotifications(consumer, UUID.randomUUID());
    private final AutomationRuntimeNotifications source = new AutomationRuntimeNotifications(provider, owner);

    @Test
    void whenConsumerHasNoAutomationListenersThenSkipDiscovery() {
        when(consumer.automationListeners()).thenReturn(Set.of());

        notifications.initialized(source);

        verifyNoInteractions(provider);
    }

    @Test
    void whenDiscoveryFailsThenLeaveListenersUntouched() {
        var listener = mock(AutomationPluginListener.class);
        when(consumer.automationListeners()).thenReturn(Set.of(listener));
        when(provider.discoverAutomationExtensions()).thenThrow(new IllegalStateException("Bean discovery failed"));

        notifications.initialized(source);

        verifyNoInteractions(listener);
    }

    @Test
    void whenOneListenerRejectsExtensionsThenOtherListenerReceivesThem() {
        var rejected = mock(AutomationPluginListener.class);
        var accepted = mock(AutomationPluginListener.class);
        var cleanup = mock(AutomationExecutionListener.class);
        var extensions = new AutomationExtensions(List.of(), List.of(cleanup));
        when(consumer.automationListeners()).thenReturn(Set.of(rejected, accepted));
        when(provider.discoverAutomationExtensions()).thenReturn(extensions);
        doThrow(new IllegalArgumentException("Conflicting block type")).when(rejected).pluginInitialized(owner, extensions);

        notifications.initialized(source);

        verify(accepted).pluginInitialized(owner, extensions);
    }

    @Test
    void whenRemovalCallbackFailsThenStillNotifyOtherListener() {
        var rejected = mock(AutomationPluginListener.class);
        var accepted = mock(AutomationPluginListener.class);
        when(consumer.automationListeners()).thenReturn(Set.of(rejected, accepted));
        doThrow(new IllegalStateException("Removal failed")).when(rejected).pluginRemoved(owner);

        notifications.removed(source);

        verify(accepted).pluginRemoved(owner);
    }

    @Test
    void whenListenerDiscoveryFailsOnShutdownThenReturnVetoAndTolerateRemovalNotification() {
        var failure = new IllegalStateException("Listener discovery failed");
        when(consumer.automationListeners()).thenThrow(failure);

        assertEquals(List.of(failure), notifications.prepareDependency(source));
        notifications.removed(source);
    }
}
