package org.pacos.base.component.search;

/** Controls visibility and presentation independently of navigation mode. */
public enum SearchMode {
    HIGHLIGHT,
    FILTER,
    FILTER_AND_HIGHLIGHT;

    public boolean filters() {
        return this != HIGHLIGHT;
    }

    public boolean highlights() {
        return this != FILTER;
    }
}
