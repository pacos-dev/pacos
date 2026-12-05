package org.pacos.common.view.search;

import java.util.List;

import com.vaadin.flow.component.html.Span;
import org.junit.jupiter.api.Test;
import org.pacos.base.component.search.FieldMatch;
import org.pacos.base.component.search.SearchField;
import org.pacos.base.component.search.SearchMatch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SearchResultRendererTest {

    private final SearchMatch<String, Integer> mixed = new SearchMatch<>(1, "row", List.of(
            new FieldMatch("title", "Title", SearchField.Kind.ROW, null, 0, 4),
            new FieldMatch("body", "Body", SearchField.Kind.CONTENT, "editor", 0, 4),
            new FieldMatch("body", "Body", SearchField.Kind.CONTENT, "editor", 5, 9)));

    @Test
    void whenDecorateMatchingLabelThenHighlightTextAndKeepExistingClass() {
        Span label = new Span("User details");
        label.addClassName("pacos-unsaved-label");

        assertSame(label, SearchResultRenderer.decorate(label, "title", "user", mixed, true, true));
        List<Span> children = label.getChildren().map(Span.class::cast).toList();
        assertTrue(label.getClassNames().contains("pacos-unsaved-label"));
        assertEquals("User", children.getFirst().getText());
        assertTrue(children.getFirst().getClassNames().contains("pacos-search-match"));
        assertEquals("+2", children.getLast().getText());
        assertTrue(children.getLast().getClassNames().contains("pacos-search-content-count"));
    }

    @Test
    void whenContentOnlyMatchThenDoNotHighlightRowLabel() {
        Span label = new Span("Account");
        var content = new SearchMatch<>(1, "row", List.of(mixed.fields().get(1)));
        SearchResultRenderer.decorate(label, "title", "user", content, true, true);

        List<Span> children = label.getChildren().map(Span.class::cast).toList();
        assertEquals(1, children.size());
        assertEquals("+1", children.getFirst().getText());
    }

    @Test
    void whenCountAndHighlightDisabledThenLeaveLabelUntouched() {
        Span label = new Span("User");
        SearchResultRenderer.decorate(label, "title", "user", mixed, false, false);

        assertEquals("User", label.getText());
        assertEquals(0, label.getChildren().count());
    }

    @Test
    void whenRangeBelongsToAnotherFieldOrInvalidTextThenDoNotHighlight() {
        Span label = new Span("Account");
        SearchResultRenderer.decorate(label, "title", "user", mixed, true, false);
        assertEquals("Account", label.getText());
        assertEquals(0, label.getChildren().count());
    }
}
