package org.pacos.base.component.workbench;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class WorkbenchViewStateKeyTest {

    private final WorkbenchKey workbench = new WorkbenchKey("database", "main");

    @Test
    void whenScopeOmittedThenRepresentSharedViewPreferences() {
        var key = new WorkbenchViewStateKey(workbench, "editor", null);

        assertEquals(workbench, key.workbench());
        assertEquals("editor", key.viewId());
        assertNull(key.scope());
    }

    @Test
    void whenScopesDifferThenRepresentIndependentPreferences() {
        var first = new WorkbenchViewStateKey(workbench, "editor", "one");
        var second = new WorkbenchViewStateKey(workbench, "editor", "two");

        assertEquals("one", first.scope());
        assertNotEquals(first, second);
    }

    @Test
    void whenWorkbenchMissingThenRejectKey() {
        assertThrows(NullPointerException.class,
                () -> new WorkbenchViewStateKey(null, "editor", null));
    }

    @Test
    void whenViewIdInvalidThenRejectKey() {
        assertThrows(IllegalArgumentException.class,
                () -> new WorkbenchViewStateKey(workbench, " ", null));
    }

    @Test
    void whenScopeInvalidThenRejectKey() {
        assertThrows(IllegalArgumentException.class,
                () -> new WorkbenchViewStateKey(workbench, "editor", " document"));
    }
}
