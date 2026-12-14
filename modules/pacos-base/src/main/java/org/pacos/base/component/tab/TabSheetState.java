package org.pacos.base.component.tab;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Ordered restoration metadata, independent of document contents. */
public record TabSheetState<T>(List<TabState<T>> tabs, String selectedTabId, List<String> accessOrder) {

    public static final int MAX_TABS = 1024;

    public TabSheetState(List<TabState<T>> tabs, String selectedTabId) {
        this(tabs, selectedTabId, null);
    }

    public TabSheetState {
        tabs = List.copyOf(tabs);
        if (tabs.size() > MAX_TABS) {
            throw new IllegalArgumentException("Too many persisted tabs");
        }
        Set<String> ids = new HashSet<>();
        for (TabState<T> tab : tabs) {
            if (!ids.add(tab.tabId())) {
                throw new IllegalArgumentException("Duplicate tab identifier");
            }
        }
        accessOrder = accessOrder == null ? tabs.stream().map(TabState::tabId).toList() : List.copyOf(accessOrder);
        if (accessOrder.size() != ids.size() || !new HashSet<>(accessOrder).equals(ids)) {
            throw new IllegalArgumentException("Invalid tab access order");
        }
        if (tabs.isEmpty() ? selectedTabId != null : !ids.contains(selectedTabId)) {
            throw new IllegalArgumentException("Selected tab must identify a persisted tab");
        }
    }
}
