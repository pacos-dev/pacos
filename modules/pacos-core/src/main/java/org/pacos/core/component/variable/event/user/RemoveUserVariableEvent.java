package org.pacos.core.component.variable.event.user;

import java.util.Optional;

import org.pacos.base.event.UISystem;
import org.pacos.base.session.UserSession;
import org.pacos.base.variable.ScopeDefinition;
import org.pacos.core.component.variable.dto.UserVariableCollectionDTO;
import org.pacos.core.component.variable.dto.UserVariableDTO;
import org.pacos.core.component.variable.dto.mapper.UserVariableToVariableMapper;
import org.pacos.core.component.variable.proxy.UserVariableCollectionProxy;
import org.pacos.core.component.variable.proxy.UserVariableProxy;
import org.pacos.core.component.variable.system.user.UserVariableEvent;
import org.vaadin.addons.variablefield.data.Scope;
import org.vaadin.addons.variablefield.data.Variable;

public final class RemoveUserVariableEvent {

    private RemoveUserVariableEvent() {
    }

    public static void fireEvent(UserVariableDTO variable,
                                 UserVariableProxy userVariableProxy,
                                 UserVariableCollectionProxy userVariableCollectionProxy) {
        Optional<UserVariableCollectionDTO> collection = userVariableCollectionProxy.loadCollection(variable.getCollectionId());
        if (collection.isEmpty()) {
            return;
        }

        userVariableProxy.deleteVariable(variable);
        Variable mapped = UserVariableToVariableMapper.map(variable);
        Scope scope = collection.get().isGlobal()
                ? ScopeDefinition.globalCollectionId(UserSession.getCurrent().getUserId())
                : ScopeDefinition.userCollection(UserSession.getCurrent().getUserId());
        UISystem.getCurrent().getVariableManager().removeVariable(scope, mapped);
        UISystem.getCurrent().notify(UserVariableEvent.REFRESH_VARIABLE, variable);
    }
}
