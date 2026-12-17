package org.pacos.base.window;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.shared.Registration;

import java.util.Objects;

/**
 * Manages auxiliary dialogs within the lifecycle of their owning component.
 * Desktop windows themselves remain managed by the window manager.
 */
public final class OwnedDialogs {

    private OwnedDialogs() {
    }

    /**
     * Opens a dialog under the current UI session lock. Closing the dialog releases
     * its ownership registrations and detaches it without waiting for the client.
     * Owner detachment or definitive desktop window disposal closes the dialog.
     * A closed dialog can be opened again with a new ownership registration.
     *
     * @param owner component responsible for the dialog lifecycle
     * @param dialog auxiliary dialog to open
     * @throws IllegalArgumentException if the dialog is a desktop window
     * @throws IllegalStateException if the owning desktop window is already disposed
     */
    public static void open(Component owner, Dialog dialog) {
        Objects.requireNonNull(owner, "owner");
        Objects.requireNonNull(dialog, "dialog");
        if (dialog instanceof DesktopWindow) {
            throw new IllegalArgumentException("Desktop windows must use WindowManager");
        }
        if (dialog.isOpened()) {
            return;
        }
        Registration windowClose = findWindow(owner) instanceof DesktopWindow window
                ? window.addCloseAction(() -> close(dialog)) : () -> {};
        Registration detach = owner.addDetachListener(event -> close(dialog));
        Registration[] opened = new Registration[1];
        opened[0] = dialog.addOpenedChangeListener(event -> {
            if (!event.isOpened()) {
                detach.remove();
                windowClose.remove();
                opened[0].remove();
                dialog.getElement().removeFromParent();
            }
        });
        try {
            dialog.open();
        } catch (RuntimeException exception) {
            detach.remove();
            windowClose.remove();
            opened[0].remove();
            close(dialog);
            throw exception;
        }
    }

    private static Component findWindow(Component owner) {
        Component current = owner;
        while (current != null && !(current instanceof DesktopWindow)) {
            current = current.getParent().orElse(null);
        }
        return current;
    }

    private static void close(Dialog dialog) {
        try {
            dialog.close();
        } finally {
            dialog.getElement().removeFromParent();
        }
    }
}
