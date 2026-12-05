package org.pacos.core.component.variable.view.user;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.pacos.core.component.variable.dto.UserVariableCollectionDTO;
import org.pacos.core.component.variable.dto.UserVariableDTO;
import org.pacos.core.component.variable.proxy.UserVariableProxy;
import org.pacos.core.component.variable.system.user.UserVariableSystem;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class UserVariableFormTest {

    @Test
    void whenPasteExistingNameThenPreserveIdentityAndInitialValue() {
        UserVariableDTO original = row("name", "old");
        original.setInitialValue("initial");
        original.setEnabled(false);
        UserVariableForm form = form(List.of(original));
        long revision = form.revision();

        assertTrue(form.mergePastedVariables(List.of(row("NAME", "new"))));

        assertEquals(1, form.getVariables().size());
        assertEquals(original.getUuid(), form.getVariables().getFirst().getUuid());
        assertEquals("initial", original.getInitialValue());
        assertEquals("new", original.getCurrentValue());
        assertTrue(original.isEnabled());
        assertTrue(form.isDirty());
        assertTrue(form.revision() > revision);
    }

    @Test
    void whenPasteNewNameThenAddRowWithCollectionIdentity() {
        UserVariableForm form = form(List.of());

        assertTrue(form.mergePastedVariables(List.of(row("name", "value"))));

        assertEquals(1, form.getVariables().size());
        assertEquals(1, form.getVariables().getFirst().getCollectionId());
        assertTrue(form.isDirty());
    }

    @Test
    void whenAddBlankRowThenRequireValidNameBeforeSave() {
        UserVariableForm form = form(List.of());

        assertTrue(form.getVariableGrid().addRow());

        assertTrue(form.isDirty());
        assertFalse(form.isValid());
    }

    @Test
    void whenRemoveNewRowThenRestoreCleanState() {
        UserVariableForm form = form(List.of());
        form.getVariableGrid().addRow();

        form.getVariableGrid().removeRow(form.getVariables().getFirst().getUuid());

        assertFalse(form.isDirty());
        assertTrue(form.revision() > 0);
    }

    @Test
    void whenPasteInvalidNameThenRejectEntireBatch() {
        UserVariableForm form = form(List.of());

        assertFalse(form.mergePastedVariables(List.of(row("valid", "value"), row("", "invalid"))));

        assertTrue(form.getVariables().isEmpty());
        assertFalse(form.isDirty());
    }

    @Test
    void whenGlobalCollectionReceivesIdThenDocumentKeyRemainsStable() {
        UserVariableCollectionDTO collection = UserVariableCollectionDTO.builder().global(true).name("Global").build();
        var key = UserVariableDocumentKey.of(collection);

        collection.setId(42);

        assertEquals(key, UserVariableDocumentKey.of(collection));
    }

    private UserVariableForm form(List<UserVariableDTO> rows) {
        UserVariableSystem system = mock(UserVariableSystem.class);
        UserVariableProxy proxy = mock(UserVariableProxy.class);
        when(system.getUserVariableProxy()).thenReturn(proxy);
        when(proxy.loadVariables(1)).thenReturn(rows);
        return new UserVariableForm(system, UserVariableCollectionDTO.builder().id(1).name("Collection").build());
    }

    private UserVariableDTO row(String name, String value) {
        UserVariableDTO row = new UserVariableDTO();
        row.setName(name);
        row.setInitialValue(value);
        row.setCurrentValue(value);
        return row;
    }
}
