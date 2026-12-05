package org.pacos.common.view.grid;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.pacos.common.view.grid.EditableGridColumnLayout.ColumnState;

/** Resolves saved preferences against the current column schema. */
final class EditableGridColumnPolicy {

    private EditableGridColumnPolicy() {
    }

    static EditableGridColumnLayout resolve(EditableGridColumnLayout defaults,
            EditableGridColumnLayout saved, Set<String> required, String actionKey) {
        Map<String, ColumnState> available = new LinkedHashMap<>();
        defaults.columns().forEach(column -> available.put(column.key(), column));
        Map<String, ColumnState> resolved = new LinkedHashMap<>();
        for (ColumnState column : saved.columns()) {
            if (available.containsKey(column.key())) {
                resolved.putIfAbsent(column.key(), column);
            }
        }
        available.forEach(resolved::putIfAbsent);
        List<ColumnState> result = new ArrayList<>();
        resolved.values().stream().filter(column -> !column.key().equals(actionKey))
                .map(column -> new ColumnState(column.key(), required.contains(column.key()) || column.visible(),
                        column.width())).forEach(result::add);
        if (actionKey != null && resolved.containsKey(actionKey)) {
            result.add(new ColumnState(actionKey, true, available.get(actionKey).width()));
        }
        return new EditableGridColumnLayout(result);
    }
}
