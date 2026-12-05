package org.pacos.core.component.variable.view.user;

import org.pacos.core.component.variable.dto.UserVariableCollectionDTO;

/** Global collection identity does not change when the first save assigns a database ID. */
public record UserVariableDocumentKey(boolean global, Integer collectionId) {

    static UserVariableDocumentKey of(UserVariableCollectionDTO collection) {
        return new UserVariableDocumentKey(collection.isGlobal(), collection.isGlobal() ? null : collection.getId());
    }
}
