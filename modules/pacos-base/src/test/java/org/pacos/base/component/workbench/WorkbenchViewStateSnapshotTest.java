package org.pacos.base.component.workbench;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class WorkbenchViewStateSnapshotTest {

    @Test
    void whenSnapshotCreatedThenPreserveOpaquePayloadAndRevision() {
        var snapshot = new WorkbenchViewStateSnapshot("revision", 2, "{\"selected\":7}");

        assertEquals("revision", snapshot.revision());
        assertEquals(2, snapshot.version());
        assertEquals("{\"selected\":7}", snapshot.json());
    }

    @Test
    void whenVersionNonpositiveThenRejectSnapshot() {
        assertThrows(IllegalArgumentException.class,
                () -> new WorkbenchViewStateSnapshot("revision", 0, "{}"));
        assertThrows(IllegalArgumentException.class,
                () -> new WorkbenchViewStateSnapshot("revision", -1, "{}"));
    }

    @Test
    void whenRevisionMissingThenRejectSnapshot() {
        assertThrows(NullPointerException.class,
                () -> new WorkbenchViewStateSnapshot(null, 1, "{}"));
    }

    @Test
    void whenPayloadMissingThenRejectSnapshot() {
        assertThrows(NullPointerException.class,
                () -> new WorkbenchViewStateSnapshot("revision", 1, null));
    }
}
