package org.pacos.core.component.variable.view.user;

import java.util.Set;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.function.ValueProvider;
import org.pacos.core.component.variable.dto.UserVariableCollectionDTO;

public class UserCollectionValueProvider implements ValueProvider<UserVariableCollectionDTO, Component> {

    private transient Set<UserVariableDocumentKey> modifiedKeys = Set.of();

    Set<UserVariableDocumentKey> modifiedKeys() {
        return modifiedKeys;
    }

    void setModifiedKeys(Set<UserVariableDocumentKey> keys) {
        modifiedKeys = Set.copyOf(keys);
    }

    @Override
    public Component apply(UserVariableCollectionDTO collectionDTO) {
        Span label = new Span(collectionDTO.isGlobal() ? "Global" : collectionDTO.getName());
        if (collectionDTO.isGlobal()) {
            label.getStyle().set("font-weight", "bold");
        }
        label.setClassName("pacos-unsaved-label", modifiedKeys.contains(UserVariableDocumentKey.of(collectionDTO)));
        return label;
    }
}
