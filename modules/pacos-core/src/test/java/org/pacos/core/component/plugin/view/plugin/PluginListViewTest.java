package org.pacos.core.component.plugin.view.plugin;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.html.Span;
import java.util.List;

import org.config.ProxyMock;
import org.config.VaadinMock;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.pacos.base.component.NoContent;
import org.pacos.base.utils.notification.NotificationUtils;
import org.pacos.config.repository.info.Plugin;
import org.pacos.core.component.plugin.proxy.PluginProxy;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PluginListViewTest {

    @AfterEach
    void clearCurrentUi() {
        UI.setCurrent(null);
    }

    @Test
    void whenCallConstructorThenShowIllustratedLoadingState() {
        VaadinMock.mockSystem();
        PluginListView view = new PluginListView(ProxyMock.pluginProxyMock(), false);

        NoContent content = assertInstanceOf(NoContent.class, view.getComponentAt(0));
        assertEquals("Loading plugins", assertInstanceOf(Span.class, content.getComponentAt(1)).getText());
        assertEquals("status", content.getElement().getAttribute("role"));
    }

    @Test
    void whenCallListLoadedThenNotifyCompletion() {
        VaadinMock.mockSystem();
        PluginProxy pluginProxy = ProxyMock.pluginProxyMock();
        when(pluginProxy.getPluginService().findAll()).thenReturn(List.of());
        PluginListView view = new PluginListView(pluginProxy, false);
        Runnable callback = mock(Runnable.class);
        view.setOnLoaded(callback);

        view.listLoaded(List.of());
        VaadinMock.executeAllUiCommands();

        verify(callback).run();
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
