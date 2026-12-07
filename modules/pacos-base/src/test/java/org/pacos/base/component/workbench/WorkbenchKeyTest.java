package org.pacos.base.component.workbench;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class WorkbenchKeyTest {

    @Test
    void whenCreateKeyWithoutWorkspaceThenUsePluginAndWorkbenchNamespace() {
        var key = new WorkbenchKey("database", "main");

        assertEquals("database", key.pluginId());
        assertEquals("main", key.workbenchId());
        assertNull(key.workspaceId());
    }

    @Test
    void whenCreateKeysForDifferentWorkspacesThenKeepThemIndependent() {
        assertNotEquals(new WorkbenchKey("automata", "main", "one"),
                new WorkbenchKey("automata", "main", "two"));
    }

    @Test
    void whenRequiredIdentifierIsBlankThenRejectKey() {
        assertThrows(IllegalArgumentException.class, () -> new WorkbenchKey(" ", "main"));
        assertThrows(IllegalArgumentException.class, () -> new WorkbenchKey("database", ""));
    }

    @Test
    void whenIdentifierIsNullThenRejectKey() {
        assertThrows(NullPointerException.class, () -> new WorkbenchKey(null, "main"));
    }

    @Test
    void whenWorkspaceIsBlankOrPaddedThenRejectKey() {
        assertThrows(IllegalArgumentException.class, () -> new WorkbenchKey("automata", "main", ""));
        assertThrows(IllegalArgumentException.class, () -> new WorkbenchKey("automata", "main", " one"));
    }
}
