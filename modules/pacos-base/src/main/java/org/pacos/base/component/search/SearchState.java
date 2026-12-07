package org.pacos.base.component.search;

import java.util.List;

/** Immutable snapshot of the results and active position of a search session. */
public record SearchState<T, K>(String query, List<SearchMatch<T, K>> matches,
                                int activeIndex, int activeFieldIndex, SearchNavigationMode mode,
                                boolean pending, Throwable error) {

    public SearchState {
        matches = List.copyOf(matches);
    }

    /** Returns the active match, or null when no result is selected. */
    public SearchMatch<T, K> activeMatch() {
        return activeIndex < 0 ? null : matches.get(activeIndex);
    }

    /** Returns the active field occurrence, if one is selected. */
    public FieldMatch activeOccurrence() {
        if (activeFieldIndex < 0) {
            return null;
        }
        SearchMatch<T, K> match = activeMatch();
        return match == null ? null : match.fields().get(activeFieldIndex);
    }

    /** Counts results according to the active navigation mode. */
    public int resultCount() {
        return mode == SearchNavigationMode.ITEM ? matches.size()
                : matches.stream().mapToInt(match -> match.fields().size()).sum();
    }

    /** Returns the one-based active result number, or zero when none is selected. */
    public int resultNumber() {
        if (activeIndex < 0 || mode == SearchNavigationMode.ITEM) {
            return activeIndex + 1;
        }
        int index = activeFieldIndex;
        for (int row = 0; row < activeIndex; row++) {
            index += matches.get(row).fields().size();
        }
        return index + 1;
    }
}
