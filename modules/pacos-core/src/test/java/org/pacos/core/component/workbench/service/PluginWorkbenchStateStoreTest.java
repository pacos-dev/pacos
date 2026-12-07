package org.pacos.core.component.workbench.service;

import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import org.pacos.base.component.workbench.WorkbenchKey;
import org.pacos.base.component.workbench.WorkbenchState;
import org.pacos.base.component.workbench.WorkbenchStateSnapshot;
import org.pacos.base.component.workbench.WorkbenchStateStore;
import org.pacos.base.component.workbench.WorkbenchViewStateKey;
import org.pacos.base.component.workbench.WorkbenchViewStateSnapshot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class PluginWorkbenchStateStoreTest {

    private final WorkbenchStateStore delegate = mock(WorkbenchStateStore.class);
    private final PluginWorkbenchStateStore store = new PluginWorkbenchStateStore(delegate, "database");
    private final WorkbenchKey own = new WorkbenchKey("database", "main");
    private final WorkbenchKey foreign = new WorkbenchKey("apinity", "main");
    private final WorkbenchState state = new WorkbenchState(Map.of(), Map.of(), Map.of(), Map.of());

    @Test
    void whenOwnLayoutIsAccessedThenDelegateAllOperations() {
        var snapshot = new WorkbenchStateSnapshot("old", state);
        when(delegate.load(own)).thenReturn(Optional.of(snapshot));
        when(delegate.save(own, state, "old")).thenReturn("new");

        assertEquals(snapshot, store.load(own).orElseThrow());
        assertEquals("new", store.save(own, state, "old"));
        store.reset(own, "new");

        verify(delegate).reset(own, "new");
    }

    @Test
    void whenOwnViewIsAccessedThenDelegateAllOperations() {
        var key = new WorkbenchViewStateKey(own, "editor", null);
        var snapshot = new WorkbenchViewStateSnapshot("old", 1, "{}");
        when(delegate.loadView(key)).thenReturn(Optional.of(snapshot));
        when(delegate.saveView(key, 1, "{}", "old")).thenReturn("new");

        assertEquals(snapshot, store.loadView(key).orElseThrow());
        assertEquals("new", store.saveView(key, 1, "{}", "old"));
        store.resetView(key, "new");
        verify(delegate).resetView(key, "new");
    }

    @Test
    void whenForeignPluginIsAccessedThenRejectWithoutDelegating() {
        var key = new WorkbenchViewStateKey(foreign, "editor", null);

        assertThrows(IllegalArgumentException.class, () -> store.load(foreign));
        assertThrows(IllegalArgumentException.class, () -> store.save(foreign, state, null));
        assertThrows(IllegalArgumentException.class, () -> store.reset(foreign, null));
        assertThrows(IllegalArgumentException.class, () -> store.loadView(key));
        assertThrows(IllegalArgumentException.class, () -> store.saveView(key, 1, "{}", null));
        assertThrows(IllegalArgumentException.class, () -> store.resetView(key, null));

        verifyNoInteractions(delegate);
    }
}
