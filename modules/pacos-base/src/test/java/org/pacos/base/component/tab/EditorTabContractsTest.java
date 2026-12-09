package org.pacos.base.component.tab;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.pacos.base.component.tab.document.BatchResult;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EditorTabContractsTest {

    @Test
    void whenCreateEventWithoutOriginThenUseProgrammaticOrigin() {
        var outcome = new BatchResult<String>(BatchResult.Status.COMPLETED, List.of());
        var event = new EditorTabEvent<>(EditorTabEvent.Kind.REORDERED, "b", "a", 0, 1, outcome);

        assertEquals(new EditorTabEvent<>(EditorTabEvent.Kind.REORDERED, "b", "a", 0, 1,
                outcome, EditorTabEvent.Origin.PROGRAMMATIC), event);
    }

    @Test
    void whenCreateTabSnapshotThenPreserveOrderAndSelectionIndependentlyOfInput() {
        var keys = new ArrayList<>(List.of("b", "a"));
        var snapshot = new EditorTabSnapshot<>(keys, "a");

        keys.clear();

        assertEquals(List.of("b", "a"), snapshot.keys());
        assertEquals("a", snapshot.selectedKey());
        assertThrows(UnsupportedOperationException.class, () -> snapshot.keys().clear());
    }

    @Test
    void whenCreateWorkspaceStateThenCaptureUnsavedKeysAndReportDirtyState() {
        var keys = new ArrayList<>(List.of("draft"));
        var state = new EditorWorkspaceState<>(keys);

        keys.clear();

        assertEquals(List.of("draft"), state.unsavedKeys());
        assertTrue(state.hasUnsavedChanges());
        assertFalse(new EditorWorkspaceState<>(List.of()).hasUnsavedChanges());
        assertThrows(UnsupportedOperationException.class, () -> state.unsavedKeys().clear());
    }

    @Test
    void whenCreateStateSnapshotThenPreserveRevisionSchemaAndPayload() {
        var snapshot = new TabSheetStateSnapshot("r1", 2, "{\"selected\":\"a\"}");

        assertEquals("r1", snapshot.revision());
        assertEquals(2, snapshot.schemaVersion());
        assertEquals("{\"selected\":\"a\"}", snapshot.json());
    }

    @Test
    void whenCreateStateSnapshotWithInvalidEnvelopeThenRejectIt() {
        assertThrows(NullPointerException.class, () -> new TabSheetStateSnapshot(null, 1, "{}"));
        assertThrows(NullPointerException.class, () -> new TabSheetStateSnapshot("r1", 1, null));
        assertThrows(IllegalArgumentException.class, () -> new TabSheetStateSnapshot("r1", 0, "{}"));
    }
}
