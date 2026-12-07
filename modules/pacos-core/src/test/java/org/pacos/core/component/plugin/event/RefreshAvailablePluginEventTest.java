package org.pacos.core.component.plugin.event;

import org.junit.jupiter.api.Test;
import org.pacos.config.repository.data.AppRepository;
import org.pacos.core.component.plugin.loader.PluginInfoLoader;
import org.pacos.core.component.plugin.loader.PluginRefreshListener;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

class RefreshAvailablePluginEventTest {

    @Test
    void whenFireEventThenDelegateToLoader() {
        PluginRefreshListener listener = mock(PluginRefreshListener.class);

        try (var loader = mockStatic(PluginInfoLoader.class)) {
            RefreshAvailablePluginEvent.fireEvent(listener);

            loader.verify(() -> PluginInfoLoader.refreshPluginList(listener));
        }
    }

    @Test
    void whenFireEventWithRepositoryThenDelegateToLoader() {
        AppRepository repository = new AppRepository("test", "https://repo.example.com/maven");
        PluginRefreshListener listener = mock(PluginRefreshListener.class);

        try (var loader = mockStatic(PluginInfoLoader.class)) {
            RefreshAvailablePluginEvent.fireEvent(repository, listener);

            loader.verify(() -> PluginInfoLoader.refreshPluginList(repository, listener));
        }
    }

    @Test
    void whenFireEventWithOwnerThenDelegateToLoader() {
        AppRepository repository = new AppRepository("test", "https://repo.example.com/maven");
        Object owner = new Object();
        PluginRefreshListener listener = mock(PluginRefreshListener.class);

        try (var loader = mockStatic(PluginInfoLoader.class)) {
            RefreshAvailablePluginEvent.fireEvent(repository, owner, listener);

            loader.verify(() -> PluginInfoLoader.refreshPluginList(repository, owner, listener));
        }
    }
}
