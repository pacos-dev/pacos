package org.pacos.core.component.variable.view.user;

import com.vaadin.flow.component.Component;
import java.util.Set;
import com.vaadin.flow.component.html.Span;
import org.junit.jupiter.api.Test;
import org.pacos.core.component.variable.dto.UserVariableCollectionDTO;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertFalse;

class UserCollectionValueProviderTest {

    private final UserCollectionValueProvider valueProvider = new UserCollectionValueProvider();

    @Test
    void whenGlobalCollectionThenReturnBoldGlobalLabel() {
        UserVariableCollectionDTO collection = UserVariableCollectionDTO.builder()
                .global(true)
                .name(UserVariableCollectionDTO.GLOBAL_NAME)
                .build();

        Component result = valueProvider.apply(collection);

        assertInstanceOf(Span.class, result);
        assertEquals("Global", result.getElement().getText());
        assertEquals("bold", result.getElement().getStyle().get("font-weight"));
    }

    @Test
    void whenUserCollectionThenReturnCollectionName() {
        UserVariableCollectionDTO collection = UserVariableCollectionDTO.builder()
                .global(false)
                .name("My collection")
                .build();

        Component result = valueProvider.apply(collection);

        assertInstanceOf(Span.class, result);
        assertEquals("My collection", result.getElement().getText());
    }

    @Test
    void whenCollectionModifiedThenHighlightOnlyMatchingKey() {
        var first = UserVariableCollectionDTO.builder().id(1).name("First").build();
        var second = UserVariableCollectionDTO.builder().id(2).name("Second").build();
        valueProvider.setModifiedKeys(Set.of(UserVariableDocumentKey.of(first)));

        assertTrue(((Span) valueProvider.apply(first)).hasClassName("pacos-unsaved-label"));
        assertFalse(((Span) valueProvider.apply(second)).hasClassName("pacos-unsaved-label"));

        valueProvider.setModifiedKeys(Set.of());

        assertFalse(((Span) valueProvider.apply(first)).hasClassName("pacos-unsaved-label"));
    }

    @Test
    void whenGlobalCollectionReceivesIdThenKeepModifiedLabel() {
        var global = UserVariableCollectionDTO.builder().global(true).name("Global").build();
        valueProvider.setModifiedKeys(Set.of(UserVariableDocumentKey.of(global)));

        global.setId(42);

        var label = (Span) valueProvider.apply(global);
        assertTrue(label.hasClassName("pacos-unsaved-label"));
        assertEquals("bold", label.getStyle().get("font-weight"));
    }
}
