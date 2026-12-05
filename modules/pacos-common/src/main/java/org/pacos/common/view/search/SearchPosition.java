package org.pacos.common.view.search;

import java.util.List;
import java.util.Objects;

import org.pacos.base.component.search.FieldMatch;
import org.pacos.base.component.search.SearchMatch;
import org.pacos.base.component.search.SearchNavigationMode;

/** Internal cursor and conversion between row and occurrence navigation. */
record SearchPosition(int row, int field) {

    static final SearchPosition EMPTY = new SearchPosition(-1, -1);

    static <T, K> SearchPosition first(List<SearchMatch<T, K>> matches, SearchNavigationMode mode) {
        return matches.isEmpty() ? EMPTY : atRow(0, mode);
    }

    static SearchPosition atRow(int row, SearchNavigationMode mode) {
        if (row < 0) {
            return EMPTY;
        }
        return new SearchPosition(row, mode == SearchNavigationMode.ITEM ? -1 : 0);
    }

    static <T, K> int count(List<SearchMatch<T, K>> matches, SearchNavigationMode mode) {
        return mode == SearchNavigationMode.ITEM ? matches.size()
                : matches.stream().mapToInt(match -> match.fields().size()).sum();
    }

    <T, K> int ordinal(List<SearchMatch<T, K>> matches, SearchNavigationMode mode) {
        if (row < 0 || mode == SearchNavigationMode.ITEM) {
            return row;
        }
        int index = field;
        for (int i = 0; i < row; i++) {
            index += matches.get(i).fields().size();
        }
        return index;
    }

    static <T, K> SearchPosition fromOrdinal(List<SearchMatch<T, K>> matches,
            SearchNavigationMode mode, int ordinal) {
        if (mode == SearchNavigationMode.ITEM) {
            return atRow(ordinal, mode);
        }
        int remaining = ordinal;
        for (int row = 0; row < matches.size(); row++) {
            int size = matches.get(row).fields().size();
            if (remaining < size) {
                return new SearchPosition(row, remaining);
            }
            remaining -= size;
        }
        return EMPTY;
    }

    static <T, K> SearchPosition restore(List<SearchMatch<T, K>> matches,
            SearchNavigationMode mode, K key, FieldMatch occurrence) {
        for (int row = 0; row < matches.size(); row++) {
            SearchMatch<T, K> match = matches.get(row);
            if (Objects.equals(match.key(), key)) {
                return restoreRow(match, row, mode, occurrence);
            }
        }
        return first(matches, mode);
    }

    private static <T, K> SearchPosition restoreRow(SearchMatch<T, K> match, int row,
            SearchNavigationMode mode, FieldMatch occurrence) {
        if (mode == SearchNavigationMode.OCCURRENCE && occurrence != null) {
            for (int field = 0; field < match.fields().size(); field++) {
                if (sameOccurrence(match.fields().get(field), occurrence)) {
                    return new SearchPosition(row, field);
                }
            }
        }
        return atRow(row, mode);
    }

    private static boolean sameOccurrence(FieldMatch first, FieldMatch second) {
        return first.fieldKey().equals(second.fieldKey())
                && first.kind() == second.kind()
                && Objects.equals(first.revealKey(), second.revealKey())
                && first.start() == second.start() && first.end() == second.end();
    }
}
