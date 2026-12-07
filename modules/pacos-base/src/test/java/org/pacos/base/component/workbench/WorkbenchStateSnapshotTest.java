package org.pacos.base.component.workbench;

import java.util.Map;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class WorkbenchStateSnapshotTest {

    @Test
    void whenSnapshotCreatedThenPreserveRevisionAndLayout() {
        var state = new WorkbenchState(Map.of(), Map.of(), Map.of(), Map.of());
        var snapshot = new WorkbenchStateSnapshot("revision", state);

        assertEquals("revision", snapshot.revision());
        assertSame(state, snapshot.state());
    }

    @Test
    void whenLayoutUnreadableThenRetainRevisionWithoutState() {
        var snapshot = new WorkbenchStateSnapshot("revision", null);

        assertEquals("revision", snapshot.revision());
        assertNull(snapshot.state());
    }

    @Test
    void whenRevisionMissingThenRejectSnapshot() {
        assertThrows(NullPointerException.class, () -> new WorkbenchStateSnapshot(null, null));
    }
}
