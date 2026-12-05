package org.pacos.common.view.search;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.pacos.base.component.search.FieldMatch;
import org.pacos.base.component.search.SearchEntry;
import org.pacos.base.component.search.SearchField;
import org.pacos.base.component.search.SearchMatch;

/** Case-insensitive literal matching with non-overlapping UTF-16 ranges. */
public final class LiteralSearchMatcher {

    private LiteralSearchMatcher() {
    }

    public static <T, K> Optional<SearchMatch<T, K>> match(
            SearchEntry<T, K> entry, String query, boolean includeContent) {
        String normalized = query == null ? "" : query.strip();
        if (normalized.isEmpty()) {
            return Optional.empty();
        }
        List<FieldMatch> matches = new ArrayList<>();
        for (SearchField field : entry.fields()) {
            if (includeContent || field.kind() == SearchField.Kind.ROW) {
                collect(field, normalized, matches);
            }
        }
        return matches.isEmpty() ? Optional.empty()
                : Optional.of(new SearchMatch<>(entry.key(), entry.item(), matches));
    }

    private static void collect(SearchField field, String query, List<FieldMatch> matches) {
        String value = field.value();
        if (value == null) {
            return;
        }
        int index = 0;
        while (index <= value.length() - query.length()) {
            if (value.regionMatches(true, index, query, 0, query.length())) {
                int end = index + query.length();
                matches.add(new FieldMatch(field.key(), field.label(), field.kind(),
                        field.revealKey(), index, end));
                index = end;
            } else {
                index++;
            }
        }
    }
}
