package org.pacos.core.component.plugin.view.plugin;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import org.pacos.base.component.NoContent;
import com.vaadin.flow.component.html.Span;
import static org.mockito.Mockito.when;

import java.util.List;

import com.vaadin.flow.component.UI;
import org.config.ProxyMock;
import org.config.VaadinMock;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.pacos.base.utils.notification.NotificationUtils;
import org.pacos.config.repository.info.Plugin;
import org.pacos.core.component.plugin.proxy.PluginProxy;

class PluginListViewTest {

    @AfterEach
    void clearCurrentUi() {
        UI.setCurrent(null);
    }

    @Test
    void whenPluginListIsNullThenShowEmptyStateWithoutThrowing() {
        VaadinMock.mockSystem();
        PluginProxy pluginProxy = ProxyMock.pluginProxyMock();
        when(pluginProxy.getPluginService().findAll()).thenReturn(List.of());

        try (MockedStatic<NotificationUtils> notifications = Mockito.mockStatic(NotificationUtils.class)) {
            PluginListView view = new PluginListView(pluginProxy,false);

            assertDoesNotThrow(() -> {
                view.listLoaded(null);
                VaadinMock.executeAllUiCommands();
            });
        }
    }

    @Test
    void whenRepositoryIsEmptyThenShowIllustratedEmptyState() {
        VaadinMock.mockSystem();
        PluginProxy pluginProxy = ProxyMock.pluginProxyMock();
        when(pluginProxy.getPluginService().findAll()).thenReturn(List.of());
        PluginListView view = new PluginListView(pluginProxy, false);

        view.listLoaded(List.of());
        VaadinMock.executeAllUiCommands();

        NoContent content = assertInstanceOf(NoContent.class, view.getComponentAt(0));
        assertEquals("No plugins available", assertInstanceOf(Span.class, content.getComponentAt(1)).getText());
    }

    @Test
    void whenRepositoryCannotBeLoadedThenShowErrorInEmptyState() {
        VaadinMock.mockSystem();
        PluginProxy pluginProxy = ProxyMock.pluginProxyMock();
        when(pluginProxy.getPluginService().findAll()).thenReturn(List.of());
        PluginListView view = new PluginListView(pluginProxy, false);

        view.listLoaded(null);
        VaadinMock.executeAllUiCommands();

        NoContent content = assertInstanceOf(NoContent.class, view.getComponentAt(0));
        assertEquals("Repository unavailable", assertInstanceOf(Span.class, content.getComponentAt(1)).getText());
    }

    @Test
    void whenPluginListContainsPluginsThenRenderMarketplaceWithoutThrowing() {
        VaadinMock.mockSystem();
        PluginProxy pluginProxy = ProxyMock.pluginProxyMock();
        when(pluginProxy.getPluginService().findAll()).thenReturn(List.of());
        Plugin plugin = new Plugin("org.pacos", "test-plugin", "", "1.0", "", "");

        PluginListView view = new PluginListView(pluginProxy,false);

        assertDoesNotThrow(() -> {
            view.listLoaded(List.of(plugin));
            VaadinMock.executeAllUiCommands();
        });
    }
}
