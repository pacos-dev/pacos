package org.pacos.common.view.tab;

import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import org.junit.jupiter.api.Test;
import org.pacos.base.component.tab.document.DocumentState;
import org.pacos.base.component.tab.document.EditorDocument;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class EditorTabHeaderTest {

    @Test
    void whenRefreshWithCompositeTitleThenRetainOriginalComponent() {
        EditorDocument<?> document = mock(EditorDocument.class);
        HorizontalLayout title = new HorizontalLayout(new Span("Icon"), new Span("Name"));
        when(document.title()).thenReturn(title);
        when(document.displayName()).thenReturn("Name");
        when(document.state()).thenReturn(new DocumentState(0, false, false, false, false));
        EditorTabHeader header = new EditorTabHeader(null, () -> {});

        header.refresh(document, false);
        var parent = title.getParent().orElseThrow();
        header.refresh(document, true);

        assertSame(parent, title.getParent().orElseThrow());
        assertTrue(header.getChildren().anyMatch(component -> component == parent));
    }

    @Test
    void whenTitleComponentChangesThenReplaceOldComponent() {
        EditorDocument<?> document = mock(EditorDocument.class);
        Span previous = new Span("Old");
        Span next = new Span("New");
        when(document.title()).thenReturn(previous, next);
        when(document.displayName()).thenReturn("Name");
        when(document.state()).thenReturn(new DocumentState(0, false, false, false, false));
        EditorTabHeader header = new EditorTabHeader(null, () -> {});

        header.refresh(document, false);
        header.refresh(document, false);

        assertTrue(previous.getParent().isEmpty());
        assertTrue(next.getParent().isPresent());
    }
    @Test
    void whenDocumentStateChangesThenUpdateTitleStyleAndAccessibleStatus() {
        EditorDocument<?> document = mock(EditorDocument.class);
        when(document.title()).thenReturn(new Span("Name"));
        when(document.displayName()).thenReturn("Name");
        when(document.state()).thenReturn(new DocumentState(1, true, false, false, false));
        EditorTabHeader header = new EditorTabHeader(null, () -> {});

        header.refresh(document, false);

        assertTrue(header.hasClassName("pacos-editor-tab-dirty"));
        assertEquals("Name — Unsaved changes", header.getElement().getAttribute("aria-label"));

        when(document.state()).thenReturn(new DocumentState(1, false, false, false, false));
        header.refresh(document, false);

        assertFalse(header.hasClassName("pacos-editor-tab-dirty"));
        assertEquals("Name", header.getElement().getAttribute("aria-label"));
    }
}
