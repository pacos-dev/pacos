package org.pacos.core.component.variable.view.user;

import org.pacos.base.window.shortcut.ShortcutPlatformResolver;
import org.pacos.theme.PacosSvgIcon;
import org.pacos.common.view.menu.ModuleMenuBar;
import org.pacos.core.component.variable.system.user.UserVariableEvent;
import org.pacos.core.component.variable.system.user.UserVariableSystem;


public class VariableMenuBar extends ModuleMenuBar {

    public VariableMenuBar(UserVariableSystem system) {
        this(() -> system.notify(UserVariableEvent.COPY_SHORTCUT_EVENT),
                () -> system.notify(UserVariableEvent.PASTE_SHORTCUT_EVENT));
    }

    public VariableMenuBar(Runnable copy, Runnable paste) {
        super();

        String modifier = ShortcutPlatformResolver.getModifierLabel();
        addMenuItem(() -> "Copy selected variables to clipboard [" + modifier + " + C]",
                PacosSvgIcon.COPY.create(),
                e -> copy.run());

        addMenuItem(() -> "Paste variables from clipboard [" + modifier + " + V]",
                PacosSvgIcon.PASTE.create(),
                e -> paste.run());
    }
}
