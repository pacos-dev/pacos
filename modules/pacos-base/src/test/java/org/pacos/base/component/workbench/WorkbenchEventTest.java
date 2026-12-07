package org.pacos.base.component.workbench;

import java.util.Map;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class WorkbenchEventTest {

    private final WorkbenchState previous = new WorkbenchState(Map.of(), Map.of(), Map.of(),
            Map.of(WorkbenchSplitter.MAIN_HORIZONTAL, 30.0));
    private final WorkbenchState current = new WorkbenchState(Map.of(), Map.of(), Map.of(),
            Map.of(WorkbenchSplitter.MAIN_HORIZONTAL, 50.0));

    @Test
    void whenEventCreatedThenPreserveTransitionMetadataAndState() {
        var event = new WorkbenchEvent(WorkbenchEvent.Kind.RESIZED, null,
                WorkbenchSplitter.MAIN_HORIZONTAL, previous, current);

        assertEquals(WorkbenchEvent.Kind.RESIZED, event.kind());
        assertNull(event.viewId());
        assertEquals(WorkbenchSplitter.MAIN_HORIZONTAL, event.splitter());
        assertSame(previous, event.previous());
        assertSame(current, event.current());
    }

    @Test
    void whenKindMissingThenRejectEvent() {
        assertThrows(NullPointerException.class,
                () -> new WorkbenchEvent(null, null, null, previous, current));
    }

    @Test
    void whenPreviousStateMissingThenRejectEvent() {
        assertThrows(NullPointerException.class,
                () -> new WorkbenchEvent(WorkbenchEvent.Kind.RESET, null, null, null, current));
    }

    @Test
    void whenCurrentStateMissingThenRejectEvent() {
        assertThrows(NullPointerException.class,
                () -> new WorkbenchEvent(WorkbenchEvent.Kind.RESET, null, null, previous, null));
    }
}
