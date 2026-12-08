package org.pacos.core.component.plugin.event;

import java.util.concurrent.CompletableFuture;

import org.config.ProxyMock;
import org.config.VaadinMock;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.pacos.base.session.UserSession;
import org.pacos.base.window.ModalWindow;
import org.pacos.base.window.config.impl.ModalWindowConfig;
import org.pacos.base.window.manager.WindowManager;
import org.pacos.core.component.plugin.dto.PluginDTO;
import org.pacos.core.component.plugin.proxy.PluginProxy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;

class RemovePluginEventTest {

    @Test
    void whenRemovePluginEventThenShowConfirmationWindow() {
        VaadinMock.mockSystem();
        PluginProxy proxy = ProxyMock.pluginProxyMock();
        //when
        RemovePluginEvent.fireEvent(proxy, new PluginDTO(), () -> {
        });
        //then
        ArgumentCaptor<ModalWindowConfig> windowConfigArgumentCaptor = ArgumentCaptor.forClass(ModalWindowConfig.class);

        WindowManager windowManager = UserSession.getCurrent().getUISystem().getWindowManager();
        verify(windowManager).showModalWindow(windowConfigArgumentCaptor.capture());
        assertEquals(ModalWindow.class, windowConfigArgumentCaptor.getValue().activatorClass());
    }

    @Test
    void whenUninstallSucceedsThenNotifyCompletion() {
        VaadinMock.mockSystem();
        PluginProxy proxy = ProxyMock.pluginProxyMock();
        PluginDTO plugin = Mockito.mock(PluginDTO.class);
        OnRemoveFinishEvent event = Mockito.mock(OnRemoveFinishEvent.class);
        when(proxy.getPluginManager().uninstallPlugin(plugin)).thenReturn(CompletableFuture.completedFuture(null));

        assertTrue(RemovePluginEvent.onConfirmEvent(proxy, plugin, event));

        verify(proxy.getPluginManager()).uninstallPlugin(plugin);
        verify(event).finish();
    }

    @Test
    void whenUninstallFailsThenDoNotNotifyCompletion() {
        VaadinMock.mockSystem();
        PluginProxy proxy = ProxyMock.pluginProxyMock();
        PluginDTO plugin = Mockito.mock(PluginDTO.class);
        OnRemoveFinishEvent event = Mockito.mock(OnRemoveFinishEvent.class);
        when(proxy.getPluginManager().uninstallPlugin(plugin)).thenReturn(
                CompletableFuture.failedFuture(new IllegalStateException("Stop vetoed")));

        assertTrue(RemovePluginEvent.onConfirmEvent(proxy, plugin, event));

        verify(event, never()).finish();
        verify(proxy.getPluginService(), never()).removePluginVersion(plugin);
    }
}
