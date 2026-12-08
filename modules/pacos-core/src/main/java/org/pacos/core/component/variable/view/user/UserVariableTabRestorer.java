package org.pacos.core.component.variable.view.user;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import org.pacos.base.component.tab.document.EditorDocument;
import org.pacos.base.session.UserSession;
import org.pacos.core.component.variable.dto.UserVariableCollectionDTO;
import org.pacos.core.component.variable.dto.UserVariableDTO;
import org.pacos.core.component.variable.system.user.UserVariableSystem;

/** Loads only requested, authorized collections in one batch during restoration. */
final class UserVariableTabRestorer {

    private final UserVariableSystem system;
    private final UserVariableCollectionGrid grid;
    private final Map<UserVariableDocumentKey, UserVariableCollectionDTO> collections = new HashMap<>();
    private Map<Integer, List<UserVariableDTO>> rows = Map.of();

    UserVariableTabRestorer(UserVariableSystem system, UserVariableCollectionGrid grid) {
        this.system = system;
        this.grid = grid;
    }

    void prepare(List<UserVariableDocumentKey> keys) {
        collections.putAll(grid.findCollections(keys));
        List<Integer> ids = collections.values().stream().map(UserVariableCollectionDTO::getId)
                .filter(Objects::nonNull).distinct().toList();
        if (!ids.isEmpty()) {
            rows = system.getUserVariableProxy().loadVariablesForCollections(UserSession.getCurrent().getUserId(), ids);
        }
    }

    Optional<EditorDocument<UserVariableDocumentKey>> resolve(String tabId, UserVariableDocumentKey key) {
        return Optional.ofNullable(collections.remove(key))
                .map(collection -> new UserVariableDocument(system, collection,
                        collection.getId() == null ? List.of() : rows.getOrDefault(collection.getId(), List.of())));
    }

    void clear() {
        collections.clear();
        rows = Map.of();
    }
}
