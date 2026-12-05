package org.pacos.base.component.setting;

import java.util.function.Consumer;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.shared.Registration;
import org.pacos.base.window.shortcut.ShortcutType;
import org.pacos.base.window.DesktopWindow;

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
        listener.accept(hasUnsavedChanges());
        return () -> {};
    }

    /** Returns the current draft state, independent of visibility or listener registration. */
    public boolean hasUnsavedChanges() {
        return false;
    }

    /**
     * Requests permission to close this page, including any pending operations.
     * Implementations with drafts must resolve them before returning true.
     * The default refuses to close a dirty page without an explicit resolution policy.
     */
    public CompletionStage<Boolean> requestPageClose() {
        return CompletableFuture.completedFuture(!hasUnsavedChanges());
    }

    /** Supplies the owning Settings window for managed child dialogs. */
    public void setWindowOwner(DesktopWindow owner) {
        // Stateless pages do not require a window owner.
    }

    /** Releases page-owned resources on definitive removal, not on temporary detach. */
    public void dispose() {
        // Stateless pages do not require explicit cleanup.
    }
}
