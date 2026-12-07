package org.pacos.core.component.plugin.view.window;

import org.config.ProxyMock;
import org.config.VaadinMock;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.pacos.core.component.plugin.event.RefreshAvailablePluginEvent;
import org.pacos.core.component.plugin.proxy.PluginProxy;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

import static org.mockito.Mockito.mockStatic;

class AppStoreLayoutTest {

    private MockedStatic<RefreshAvailablePluginEvent> refreshEvent;

    @BeforeEach
    void isolateRepositoryRefresh() {
        refreshEvent = mockStatic(RefreshAvailablePluginEvent.class);
    }

    @AfterEach
    void releaseRepositoryRefresh() {
        refreshEvent.close();
    }


    @Test
    void whenInitializedThenNoException() {
        PluginProxy pluginProxy = ProxyMock.pluginProxyMock();
        VaadinMock.mockSystem();
        //when
        assertDoesNotThrow(() -> new AppStoreLayout(pluginProxy));
    }
}