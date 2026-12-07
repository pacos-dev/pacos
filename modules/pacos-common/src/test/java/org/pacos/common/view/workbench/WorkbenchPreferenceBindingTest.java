package org.pacos.common.view.workbench;

import java.util.ConcurrentModificationException;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import org.pacos.base.component.workbench.WorkbenchEvent;
import org.pacos.base.component.workbench.WorkbenchKey;
import org.pacos.base.component.workbench.WorkbenchSplitter;
import org.pacos.base.component.workbench.WorkbenchState;
import org.pacos.base.component.workbench.WorkbenchStateSnapshot;
import org.pacos.base.component.workbench.WorkbenchStateStore;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class WorkbenchPreferenceBindingTest {

    private final WorkbenchKey key = new WorkbenchKey("apinity", "main");
    private final WorkbenchState initial = new WorkbenchState(Map.of(), Map.of(), Map.of(),
            Map.of(WorkbenchSplitter.MAIN_HORIZONTAL, 30.0));
    private final WorkbenchState changed = new WorkbenchState(Map.of(), Map.of(), Map.of(),
            Map.of(WorkbenchSplitter.MAIN_HORIZONTAL, 40.0));
    private final WorkbenchStateStore store = mock(WorkbenchStateStore.class);
    private final WorkbenchPreferenceBinding binding = new WorkbenchPreferenceBinding(key, store);
    private final WorkbenchEvent change = new WorkbenchEvent(WorkbenchEvent.Kind.RESIZED, null,
            WorkbenchSplitter.MAIN_HORIZONTAL, initial, changed);

    @Test
    void whenStoredLayoutExistsThenUseRevisionForSaveAndReset() {
        when(store.load(key)).thenReturn(Optional.of(new WorkbenchStateSnapshot("first", initial)));
        when(store.save(key, changed, "first")).thenReturn("second");

        assertSame(initial, binding.load());
        binding.changed(change);
        binding.reset();

        verify(store).save(key, changed, "first");
        verify(store).reset(key, "second");
    }

    @Test
    void whenNoSavedLayoutThenWriteWithAbsentRevision() {
        when(store.load(key)).thenReturn(Optional.empty());
        when(store.save(key, changed, null)).thenReturn("first");

        assertNull(binding.load());
        binding.changed(change);
        binding.changed(change);

        verify(store).save(key, changed, null);
        verify(store).save(key, changed, "first");
    }

    @Test
    void whenLoadFailsThenDoNotAttemptBlindWrites() {
        when(store.load(key)).thenThrow(new IllegalStateException("Unavailable"));

        assertNull(binding.load());
        binding.changed(change);
        binding.reset();

        verify(store, never()).save(key, changed, null);
        verify(store, never()).reset(key, null);
    }

    @Test
    void whenRevisionConflictsThenSuspendWritesUntilReopen() {
        when(store.load(key)).thenReturn(Optional.of(new WorkbenchStateSnapshot("old", initial)));
        when(store.save(key, changed, "old")).thenThrow(new ConcurrentModificationException());

        binding.load();
        binding.changed(change);
        binding.changed(change);
        binding.reset();

        verify(store, times(1)).save(key, changed, "old");
        verify(store, never()).reset(key, "old");
    }

    @Test
    void whenSaveTemporarilyFailsThenRetryOnNextChange() {
        when(store.load(key)).thenReturn(Optional.of(new WorkbenchStateSnapshot("old", initial)));
        when(store.save(key, changed, "old")).thenThrow(new IllegalStateException("Unavailable"))
                .thenReturn("new");

        binding.load();
        binding.changed(change);
        binding.changed(change);
        binding.reset();

        verify(store, times(2)).save(key, changed, "old");
        verify(store).reset(key, "new");
    }
}
