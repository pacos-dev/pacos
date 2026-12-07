package org.pacos.base.component.workbench;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.function.Supplier;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Span;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorkbenchViewTest {

    private final Supplier<Component> icon = Span::new;
    private final Function<String, Component> content = ignored -> new Div();

    @Test
    void whenWorkspaceFactoryInvokedThenIgnoreContextAndCreateContentLazily() {
        var component = new Div();
        var calls = new AtomicInteger();
        var view = WorkbenchView.<String>workspace("editor", "Editor", icon, () -> {
            calls.incrementAndGet();
            return component;
        });

        assertEquals(0, calls.get());
        assertEquals("editor", view.id());
        assertEquals("Editor", view.label());
        assertSame(icon, view.icon());
        assertFalse(view.contextDependent());
        assertSame(component, view.content().apply("document"));
        assertSame(component, view.content().apply(null));
        assertEquals(2, calls.get());
    }

    @Test
    void whenContextualFactoryInvokedThenPassCurrentContextIncludingNull() {
        var selected = new Div();
        var empty = new Div();
        var view = WorkbenchView.<String>contextual("editor", "Editor", icon,
                context -> context == null ? empty : selected);

        assertTrue(view.contextDependent());
        assertSame(selected, view.content().apply("document"));
        assertSame(empty, view.content().apply(null));
    }

    @Test
    void whenLabelBlankThenRejectRegistration() {
        assertThrows(IllegalArgumentException.class,
                () -> new WorkbenchView<>("editor", " ", icon, content, false));
    }

    @Test
    void whenLabelNullThenRejectRegistration() {
        assertThrows(NullPointerException.class,
                () -> new WorkbenchView<>("editor", null, icon, content, false));
    }

    @Test
    void whenIdInvalidThenRejectRegistration() {
        assertThrows(IllegalArgumentException.class,
                () -> new WorkbenchView<>(" editor", "Editor", icon, content, false));
    }

    @Test
    void whenIconNullThenRejectRegistration() {
        assertThrows(NullPointerException.class,
                () -> new WorkbenchView<>("editor", "Editor", null, content, false));
    }

    @Test
    void whenContentNullThenRejectContextualRegistration() {
        assertThrows(NullPointerException.class,
                () -> WorkbenchView.<String>contextual("editor", "Editor", icon, null));
    }

    @Test
    void whenContentNullThenRejectWorkspaceRegistration() {
        assertThrows(NullPointerException.class,
                () -> WorkbenchView.<String>workspace("editor", "Editor", icon, null));
    }
}
