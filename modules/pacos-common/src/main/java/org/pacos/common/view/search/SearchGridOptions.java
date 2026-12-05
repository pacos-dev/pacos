package org.pacos.common.view.search;

import java.util.Objects;

import org.pacos.base.component.search.SearchMode;

/** Per-view configuration. Content counts are deliberately disabled by default. */
public record SearchGridOptions(SearchMode mode, boolean selectResult, boolean scrollToResult,
                                boolean expandAncestors, boolean synchronizeSelection,
                                boolean showContentMatchCount) {

    public SearchGridOptions {
        Objects.requireNonNull(mode, "mode");
    }

    public static SearchGridOptions defaults() {
        return new SearchGridOptions(SearchMode.FILTER_AND_HIGHLIGHT, true, true, true, true, false);
    }
}
