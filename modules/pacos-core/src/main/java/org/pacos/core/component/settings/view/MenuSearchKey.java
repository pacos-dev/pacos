package org.pacos.core.component.settings.view;

import java.io.Serializable;
import java.util.List;

/** Stable settings identity; group paths cannot collide with tab identifiers. */
record MenuSearchKey(String tabId, List<String> groupPath) implements Serializable {

    static MenuSearchKey of(MenuNode node) {
        if (node.entity() != null) {
            String id = node.entity().getId();
            return new MenuSearchKey(id == null ? node.name() : id, List.of());
        }
        return new MenuSearchKey(null, node.groupPath() == null
                ? List.of(node.name()) : List.copyOf(node.groupPath()));
    }
}
