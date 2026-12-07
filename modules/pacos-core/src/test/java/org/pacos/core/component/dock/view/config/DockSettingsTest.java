package org.pacos.core.component.dock.view.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.doThrow;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.util.Set;
import java.util.List;
import java.util.ArrayList;
import java.util.Optional;
import org.pacos.base.component.setting.SettingsCloseDecision;
import org.pacos.base.utils.component.CheckboxUtils;
import org.pacos.base.window.shortcut.ShortcutType;
import org.pacos.core.component.registry.service.RegistryName;

import org.config.util.TestWindowConfig;
import org.junit.jupiter.api.Test;
import com.vaadin.flow.component.Component;
import org.mockito.MockedStatic;
import org.pacos.core.component.plugin.manager.PluginResource;
import org.pacos.core.component.registry.proxy.RegistryProxy;

class DockSettingsTest {

    @Test
    void whenInitializeThenDisplayAllApplicationIcon() {
        RegistryProxy registryProxy = mock(RegistryProxy.class);
        when(registryProxy.isSingleMode()).thenReturn(false);
        try (MockedStatic<PluginResource> pluginMock = mockStatic(PluginResource.class)) {
            TestWindowConfig config = new TestWindowConfig();
            TestWindowConfig config2 = new TestWindowConfig();
            pluginMock.when(PluginResource::getAllWindowConfig).thenReturn(Set.of(config, config2));
            //when
            DockSettings settingPage = new DockSettings(registryProxy);
            //then
            assertEquals(2, settingPage.appIconContent.getChildren().count());

        }

    }

    @Test
    void whenCheckboxChangedAndRevertedThenPublishDirtyAndCleanState() {
        var proxy = mock(RegistryProxy.class);
        var page = createPage(proxy);
        var states = new ArrayList<Boolean>();
        var registration = page.addUnsavedChangesListener(states::add);

        checkbox(page).setValue(true);
        assertTrue(page.hasUnsavedChanges());
        checkbox(page).setValue(false);

        assertFalse(page.hasUnsavedChanges());
        assertEquals(List.of(false, true, false), states);
        registration.remove();
        checkbox(page).setValue(true);
        assertEquals(3, states.size());
    }

    @Test
    void whenDockConfigurationSavedThenClearDirtyState() {
        var proxy = mock(RegistryProxy.class);
        var page = createPage(proxy);
        checkbox(page).setValue(true);

        page.onShortCutDetected(ShortcutType.SAVE);

        assertFalse(page.hasUnsavedChanges());
        verify(proxy).saveRegistry(RegistryName.DEFAULT_DOCK_CONFIG,
                new ActivatorConfig(List.of(new TestWindowConfig().activatorClass().getSimpleName())));
    }

    @Test
    void whenDockSaveFailsThenKeepDirtyState() {
        var proxy = mock(RegistryProxy.class);
        doThrow(new IllegalStateException("Save failed")).when(proxy)
                .saveRegistry(eq(RegistryName.DEFAULT_DOCK_CONFIG), any(ActivatorConfig.class));
        var page = createPage(proxy);
        checkbox(page).setValue(true);

        page.onShortCutDetected(ShortcutType.SAVE);

        assertTrue(page.hasUnsavedChanges());
    }

    @Test
    void whenDirtyPageHasNoOwnerThenRejectClose() {
        var page = createPage(mock(RegistryProxy.class));
        assertTrue(page.requestPageClose().toCompletableFuture().join());
        checkbox(page).setValue(true);

        assertFalse(page.requestPageClose().toCompletableFuture().join());
    }

    @Test
    void whenSharedDiscardThenRestoreCheckboxWithoutSaving() {
        var proxy = mock(RegistryProxy.class);
        var page = createPage(proxy);
        checkbox(page).setValue(true);

        assertTrue(page.requestPageClose(SettingsCloseDecision.DISCARD).toCompletableFuture().join());
        assertFalse(checkbox(page).getValue());
        assertFalse(page.hasUnsavedChanges());
        verify(proxy, never()).saveRegistry(eq(RegistryName.DEFAULT_DOCK_CONFIG), any(ActivatorConfig.class));
    }

    @Test
    void whenSharedSaveThenPersistAndClearDirtyState() {
        var proxy = mock(RegistryProxy.class);
        var page = createPage(proxy);
        checkbox(page).setValue(true);

        assertTrue(page.requestPageClose(SettingsCloseDecision.SAVE).toCompletableFuture().join());
        assertFalse(page.hasUnsavedChanges());
        verify(proxy).saveRegistry(eq(RegistryName.DEFAULT_DOCK_CONFIG), any(ActivatorConfig.class));
    }

    @Test
    void whenSharedCancelThenPreserveDraft() {
        var page = createPage(mock(RegistryProxy.class));
        checkbox(page).setValue(true);

        assertFalse(page.requestPageClose(SettingsCloseDecision.CANCEL).toCompletableFuture().join());
        assertTrue(page.hasUnsavedChanges());
    }

    private DockSettings createPage(RegistryProxy proxy) {
        when(proxy.readRegistry(RegistryName.DEFAULT_DOCK_CONFIG, ActivatorConfig.class))
                .thenReturn(Optional.empty());
        try (MockedStatic<PluginResource> plugin = mockStatic(PluginResource.class)) {
            plugin.when(PluginResource::getAllWindowConfig).thenReturn(Set.of(new TestWindowConfig()));
            return new DockSettings(proxy);
        }
    }

    private CheckboxUtils checkbox(DockSettings page) {
        return page.appIconContent.getChildren().flatMap(Component::getChildren)
                .filter(CheckboxUtils.class::isInstance).map(CheckboxUtils.class::cast)
                .findFirst().orElseThrow();
    }
}
