package org.pacos.common.view.search;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;

import com.vaadin.flow.component.html.Span;

import org.pacos.base.component.search.FieldMatch;
import org.pacos.base.component.search.SearchField;
import org.pacos.base.component.search.SearchMatch;

/** Decorates a freshly created, text-only row label, retaining its existing classes and styles.
 * Icons and other renderer components remain owned by the caller.
 */
public final class SearchResultRenderer {

    private SearchResultRenderer() {
    }

    public static Span decorate(Span label, String fieldKey, String query, SearchMatch<?, ?> match,
            boolean highlight, boolean showContentMatchCount) {
        Objects.requireNonNull(label);
        if (match == null || query == null || query.isBlank()) {
            return label;
        }
        if (highlight) {
            highlight(label, fieldKey, query, match.fields());
        }
        if (showContentMatchCount && match.contentMatchCount() > 0) {
            long count = match.contentMatchCount();
            Span suffix = new Span("+" + count);
            suffix.addClassName("pacos-search-content-count");
            suffix.getElement().setAttribute("aria-label", count + " additional content matches");
            suffix.getElement().setAttribute("title", count + " additional content matches");
            label.add(suffix);
        }
        return label;
    }

    private static void highlight(Span label, String fieldKey, String query, List<FieldMatch> fields) {
        String text = label.getText();
        List<FieldMatch> ranges = fields.stream()
                .filter(field -> field.kind() == SearchField.Kind.ROW && field.fieldKey().equals(fieldKey))
                .filter(field -> validRange(field, text, query))
                .sorted(Comparator.comparingInt(FieldMatch::start))
                .toList();
        if (ranges.isEmpty()) {
            return;
        }
        label.setText("");
        int offset = 0;
        for (FieldMatch range : ranges) {
            if (range.start() < offset) {
                continue;
            }
            if (range.start() > offset) {
                label.add(new Span(text.substring(offset, range.start())));
            }
            Span marked = new Span(text.substring(range.start(), range.end()));
            marked.addClassName("pacos-search-match");
            label.add(marked);
            offset = range.end();
        }
        if (offset < text.length()) {
            label.add(new Span(text.substring(offset)));
        }
    }

    private static boolean validRange(FieldMatch field, String text, String query) {
        return field.start() >= 0 && field.end() <= text.length()
                && field.end() - field.start() == query.length()
                && text.regionMatches(true, field.start(), query, 0, query.length());
    }
}
