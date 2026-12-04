package org.pacos.core.system.window;

import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.html.Anchor;
import org.config.ProxyMock;
import org.config.VaadinMock;
import org.junit.jupiter.api.Test;
import org.pacos.core.component.registry.proxy.RegistryProxy;
import org.pacos.core.system.window.config.SystemInfoConfig;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SystemInfoConfigPanelTest {

    @Test
    void whenInitializeThenNoException() {
        VaadinMock.mockSystem();
        RegistryProxy registryProxy = ProxyMock.registryProxy();
        assertDoesNotThrow(() -> new SystemInfoConfigPanel(new SystemInfoConfig(), registryProxy));
    }

    @Test
    void whenInitializeThenRenderCompactSystemInfoLayout() {
        VaadinMock.mockSystem();
        SystemInfoConfigPanel panel = new SystemInfoConfigPanel(new SystemInfoConfig(), ProxyMock.registryProxy());

        VerticalLayout content = assertInstanceOf(VerticalLayout.class, panel.getContent().getComponentAt(0));
        assertTrue(content.hasClassName("pacos-system-info"));
        assertEquals(4, content.getComponentCount());
        assertEquals("auto", panel.getHeight());
    }

    @Test
    void whenInitializeThenReleaseNotesOpenExternalPage() {
        VaadinMock.mockSystem();
        SystemInfoConfigPanel panel = new SystemInfoConfigPanel(new SystemInfoConfig(), ProxyMock.registryProxy());

        VerticalLayout content = assertInstanceOf(VerticalLayout.class, panel.getContent().getComponentAt(0));
        HorizontalLayout footer = assertInstanceOf(HorizontalLayout.class, content.getComponentAt(3));
        Anchor link = assertInstanceOf(Anchor.class, footer.getComponentAt(1));

        assertEquals("https://pacos.dev/whats-new", link.getHref());
        assertEquals("_blank", link.getElement().getAttribute("target"));
        assertEquals("noopener noreferrer", link.getElement().getAttribute("rel"));
    }
}