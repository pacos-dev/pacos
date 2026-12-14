package org.pacos.common.view.clipboard;

import java.util.concurrent.CompletableFuture;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.UIDetachedException;
import org.pacos.base.event.UISystem;
import org.pacos.base.utils.notification.NotificationUtils;

/** Presents clipboard confirmation only after the shared browser operation settles. */
public final class ClipboardActions {

    private ClipboardActions() {
    }

    /** Copies literal text from an active UI and reports the confirmed outcome. */
    public static void copy(String value, String successMessage) {
        UI owner = UI.getCurrent();
        if (owner == null) {
            return;
        }
        CompletableFuture<Void> write;
        try {
            write = UISystem.getCurrent().getClipboardManager().writeClipboard(value);
        } catch (RuntimeException failure) {
            NotificationUtils.error("Could not copy to clipboard");
            return;
        }
        write.whenComplete((ignored, failure) -> {
            try {
                owner.access(() -> {
                    if (failure == null) {
                        NotificationUtils.success(successMessage);
                    } else {
                        NotificationUtils.error("Could not copy to clipboard");
                    }
                });
            } catch (UIDetachedException detached) {
                // A late browser result must not reopen a closed UI.
            }
        });
    }
}
