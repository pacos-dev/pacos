package org.pacos.core.component.variable.view.user;

import org.pacos.theme.PacosColor;
import org.pacos.theme.PacosSvgIcon;
import org.pacos.common.view.menu.ModuleMenuBar;
import org.pacos.core.component.variable.event.user.AddNewCollectionEvent;
import org.pacos.core.component.variable.event.user.CloneCollectionEvent;
import org.pacos.core.component.variable.event.user.RemoveCollectionEvent;
import org.pacos.core.component.variable.event.user.ShowVariableHelpWindowEvent;
import org.pacos.core.component.variable.system.user.UserVariableSystem;


public class CollectionMenuBar extends ModuleMenuBar {

    public CollectionMenuBar(UserVariableSystem system) {
        super();

        addMenuItem(() -> "Add new collection",
                PacosSvgIcon.PLUS.create(PacosColor.SUCCESS),
                e -> AddNewCollectionEvent.fireEvent(system));

        addMenuItem(() -> "Clone collection",
                PacosSvgIcon.COPY.create(PacosColor.TEXT),
                e -> CloneCollectionEvent.fireEvent(system));


        addMenuItem(() -> "Remove collection [del]",
                PacosSvgIcon.TRASH.create(PacosColor.ERROR),
                e -> RemoveCollectionEvent.fireEvent(system));
        addMenuItem(() -> "About variables",
                PacosSvgIcon.HELP.create(PacosColor.WARNING),
                e -> ShowVariableHelpWindowEvent.fireEvent(system));
    }
}
