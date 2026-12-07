package org.pacos.core.component.variable.event.user;

import java.util.List;

import org.pacos.base.component.tab.document.SaveResult;
import org.pacos.base.event.UISystem;
import org.pacos.base.session.UserSession;
import org.pacos.base.utils.notification.NotificationUtils;
import org.pacos.base.variable.ScopeDefinition;
import org.pacos.core.component.variable.dto.UserVariableCollectionDTO;
import org.pacos.core.component.variable.dto.UserVariableDTO;
import org.pacos.core.component.variable.system.user.UserVariableEvent;
import org.pacos.core.component.variable.system.user.UserVariableSystem;
import org.pacos.core.component.variable.view.user.UserVariableForm;
import org.vaadin.addons.variablefield.data.Scope;

public final class SaveUserVariableEvent {

    private SaveUserVariableEvent() {
    }

    public static void fireEvent(UserVariableSystem system, UserVariableCollectionDTO activeCollection, UserVariableForm form) {
        SaveResult<?> result = persist(system, activeCollection, form);
        if (result.committed()) {
            try {
                synchronize(system, activeCollection);
                NotificationUtils.success("Saved");
            } catch (RuntimeException exception) {
                NotificationUtils.error(exception.getMessage());
            }
        } else {
            NotificationUtils.error(result.message());
        }
    }

    public static <K> SaveResult<K> persist(UserVariableSystem system,
            UserVariableCollectionDTO activeCollection, UserVariableForm form) {
        List<UserVariableDTO> saved;
        try {
            createGlobalCollectionIfNotExists(system, activeCollection);
            saved = system.getUserVariableProxy().saveForCollection(activeCollection.getId(), form.getVariables());
        } catch (RuntimeException exception) {
            return SaveResult.failed(exception.getMessage());
        }
        try {
            activeCollection.setVariables(saved);
            form.setVariables(saved);
            return SaveResult.saved();
        } catch (RuntimeException exception) {
            return new SaveResult<>(SaveResult.Status.COMMITTED_WITH_WARNING, exception.getMessage(), null);
        }
    }

    public static void synchronize(UserVariableSystem system, UserVariableCollectionDTO activeCollection) {
        Scope scope = activeCollection.isGlobal()
                ? ScopeDefinition.globalCollectionId(UserSession.getCurrent().getUserId())
                : ScopeDefinition.userCollection(UserSession.getCurrent().getUserId());
        system.getUiSystem().getVariableManager().updateVariablesForScope(scope, true);
        UISystem.getCurrent().notify(UserVariableEvent.REFRESH_VARIABLE_LIST, activeCollection);
    }

    private static void createGlobalCollectionIfNotExists(UserVariableSystem system,
                                                          UserVariableCollectionDTO activeCollection) {
        if (activeCollection.isGlobal() && activeCollection.getId() == null) {
            UserVariableCollectionDTO globalCollection = system.getUserVariableCollectionProxy()
                    .createGlobalCollection(UserSession.getCurrent().getUserId());
            activeCollection.setId(globalCollection.getId());
        }
    }
}
