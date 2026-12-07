package org.pacos.core.component.plugin.view.window;

import org.config.ProxyMock;
import org.config.VaadinMock;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.pacos.core.component.plugin.event.RefreshAvailablePluginEvent;
import org.pacos.core.component.plugin.view.config.AppStoreWindowConfig;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import static org.mockito.Mockito.mockStatic;

class AppStoreWindowTest {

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
    void whenConstructedThenSetExpectedSizeAndAddStoreLayout() {
        VaadinMock.mockSystem();

        AppStoreWindow window = new AppStoreWindow(new AppStoreWindowConfig(), ProxyMock.pluginProxyMock());

        assertEquals("800.0px", window.getWidth());
        assertEquals("500.0px", window.getHeight());
        assertEquals(1, window.getContent().getComponentCount());
        assertInstanceOf(AppStoreLayout.class, window.getContent().getComponentAt(0));
    }
}