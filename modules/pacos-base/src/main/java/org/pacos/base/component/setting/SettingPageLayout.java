package org.pacos.base.component.setting;

import java.util.function.Consumer;

import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.shared.Registration;
import org.pacos.base.window.shortcut.ShortcutType;

/**
 * Functional interface for displayed setting page.
 */
public abstract class SettingPageLayout extends VerticalLayout {

    /**
     * Called when a registered shortcut is detected on the active settings page
     */
    public abstract void onShortCutDetected(ShortcutType shortcutType);

    /** Observes unsaved changes for settings navigation; pages without drafts remain clean. */
    public Registration addUnsavedChangesListener(Consumer<Boolean> listener) {
        listener.accept(false);
        return () -> {};
    }

}
