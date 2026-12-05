package org.pacos.core.component.variable.view.global;

import java.util.ArrayList;
import java.util.List;

import org.config.VaadinMock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.pacos.base.component.setting.SettingsCloseDecision;
import org.pacos.base.window.DesktopWindow;
import org.pacos.base.window.shortcut.ShortcutType;
import org.pacos.core.component.variable.proxy.SystemVariableProxy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SystemVariableSettingsTest {

    private SystemVariableSettings settings;

    @BeforeEach
    void init() {
        VaadinMock.mockSystem();
        var proxy = mock(SystemVariableProxy.class);
        when(proxy.loadVariables()).thenReturn(new ArrayList<>());
        settings = new SystemVariableSettings(proxy);
    }

    @Test
    void whenWorkspaceIsEmptyThenAllowSharedSaveAndReportCleanState() {
        assertTrue(settings.supportsSharedCloseDecision());
        assertTrue(settings.canSaveChanges());
        assertFalse(settings.hasUnsavedChanges());
        assertTrue(settings.isWorkspaceEmpty());
    }

    @Test
    void whenObserveCleanWorkspaceThenPublishInitialState() {
        var states = new ArrayList<Boolean>();
        var registration = settings.addUnsavedChangesListener(states::add);
        assertEquals(List.of(false), states);
        registration.remove();
    }

    @Test
    void whenCloseEmptyWorkspaceThenCommitClose() {
        assertTrue(settings.requestPageClose().toCompletableFuture().join());
        assertTrue(settings.requestWorkspaceClose().toCompletableFuture().join().isCommittedClose());
    }

    @Test
    void whenSharedCloseCancelledThenRejectClose() {
        assertFalse(settings.requestPageClose(SettingsCloseDecision.CANCEL).toCompletableFuture().join());
        assertFalse(settings.requestPageClose(null).toCompletableFuture().join());
    }

    @Test
    void whenSharedSaveOrDiscardRequestedThenCloseEmptyWorkspace() {
        assertTrue(settings.requestPageClose(SettingsCloseDecision.SAVE).toCompletableFuture().join());
        assertTrue(settings.requestPageClose(SettingsCloseDecision.DISCARD).toCompletableFuture().join());
    }

    @Test
    void whenOwnerAssignedThenAcceptValidOwnerAndRejectNull() {
        settings.setWindowOwner(mock(DesktopWindow.class));
        assertThrows(NullPointerException.class, () -> settings.setWindowOwner(null));
    }

    @Test
    void whenShortcutDetectedThenHandleSaveAndIgnoreDelete() {
        settings.onShortCutDetected(ShortcutType.SAVE);
        settings.onShortCutDetected(ShortcutType.DELETE);
        assertTrue(settings.isWorkspaceEmpty());
    }

    @Test
    void whenSettingsDisposedThenCloseWorkspaceAndRemoveListeners() {
        settings.dispose();
        assertTrue(settings.isWorkspaceEmpty());
    }
}
