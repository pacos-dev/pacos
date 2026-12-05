package org.pacos.core.component.variable.event.user;

import org.pacos.base.event.UISystem;
import org.pacos.core.component.variable.view.user.NewCollectionDialog;
import org.pacos.base.session.UserSession;
import org.pacos.base.utils.notification.NotificationUtils;
import org.pacos.core.component.variable.dto.UserVariableCollectionDTO;
import org.pacos.core.component.variable.system.user.UserVariableEvent;
import org.pacos.core.component.variable.system.user.UserVariableSystem;

public class AddNewCollectionEvent {
    private AddNewCollectionEvent() {

    }

    public static void fireEvent(UserVariableSystem system) {
        new NewCollectionDialog(name -> create(system, name)).open();
    }

    public static boolean create(UserVariableSystem system, String name) {
        try {
            UserVariableCollectionDTO collectionDTO =
                    system.getUserVariableCollectionProxy().createNewCollection(UserSession.getCurrent().getUserId(), name);
            system.notify(UserVariableEvent.ADD_NEW_COLLECTION_TO_GRID, collectionDTO);
            UISystem.getCurrent().notify(UserVariableEvent.REFRESH_COLLECTION_LIST);
            NotificationUtils.success("New collection created");
            return true;
        } catch (Exception e) {
            NotificationUtils.error(e.getMessage());
            return false;
        }
    }
}
