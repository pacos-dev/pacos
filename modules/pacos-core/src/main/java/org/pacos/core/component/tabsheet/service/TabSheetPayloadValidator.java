package org.pacos.core.component.tabsheet.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import tools.jackson.databind.JsonNode;

import org.pacos.base.component.tab.TabSheetState;
import org.pacos.base.component.tab.TabSheetStateStore;
import org.pacos.base.component.tab.TabState;
import org.pacos.base.utils.ObjectMapperUtils;

/** Validates the platform envelope without interpreting plugin data. */
final class TabSheetPayloadValidator {

    private TabSheetPayloadValidator() {
    }

    static void validate(int version, String json) {
        Objects.requireNonNull(json, "json");
        if (version < 1 || json.length() > TabSheetStateStore.MAX_JSON_LENGTH) {
            throw new IllegalArgumentException("Invalid tab sheet schema version or payload size");
        }
        JsonNode root;
        try {
            root = ObjectMapperUtils.getMapper().readTree(json);
        } catch (RuntimeException exception) {
            throw new IllegalArgumentException("Invalid tab sheet JSON", exception);
        }
        if (root == null || !root.isObject()) {
            throw new IllegalArgumentException("Tab sheet state must be a JSON object");
        }
        JsonNode tabs = root.get("tabs");
        JsonNode selected = root.get("selectedTabId");
        if (tabs == null || !tabs.isArray() || tabs.size() > TabSheetState.MAX_TABS
                || selected == null || (!selected.isNull() && !selected.isString())) {
            throw new IllegalArgumentException("Invalid tab sheet envelope");
        }
        List<TabState<JsonNode>> entries = new ArrayList<>();
        for (JsonNode tab : tabs) {
            if (!tab.isObject()) {
                throw new IllegalArgumentException("Invalid tab entry");
            }
            JsonNode id = tab.get("tabId");
            JsonNode data = tab.get("data");
            if (id == null || !id.isString() || data == null || data.isNull()) {
                throw new IllegalArgumentException("Invalid tab entry");
            }
            entries.add(new TabState<>(id.stringValue(), data));
        }
        new TabSheetState<>(entries, selected.isNull() ? null : selected.stringValue());
    }
}
