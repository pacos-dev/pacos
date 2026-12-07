package org.pacos.common.view.tab;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.function.Supplier;

import com.vaadin.flow.shared.Registration;
import org.pacos.base.component.tab.EditorTabEvent.Origin;
import org.pacos.base.component.tab.document.BatchResult;
import org.pacos.base.window.DesktopWindow;
import org.pacos.base.window.manager.ShortcutManager;
import org.pacos.base.window.shortcut.ShortcutSequence;
import org.pacos.base.window.shortcut.ShortcutType;

/**
 * Window-owned dispatcher for editor commands. One instance per window, with the
 * active sheet supplied by the owning workbench. Forced teardown remains owner-controlled.
 */
public final class EditorWindowBinding implements AutoCloseable {

    private final DesktopWindow owner;
    private final Supplier<PacosEditorTabSheet<?>> activeSheet;
    private final Registration saveRegistration;
    private boolean closed;
    private boolean closePending;

    @SuppressWarnings("java:S4968") // Accept typed suppliers from plugin workbenches.
    public EditorWindowBinding(DesktopWindow owner, ShortcutManager shortcuts,
            Supplier<? extends PacosEditorTabSheet<?>> activeSheet) {
        this.owner = Objects.requireNonNull(owner, "owner");
        Objects.requireNonNull(activeSheet, "activeSheet");
        this.activeSheet = activeSheet::get;
        Objects.requireNonNull(shortcuts, "shortcuts");
        saveRegistration = shortcuts.registerShortcutSequence(owner,
                new ShortcutSequence(ShortcutType.SAVE.getShortcut()), event -> saveActive());
    }

    private void saveActive() {
        if (closed || closePending) {
            return;
        }
        PacosEditorTabSheet<?> sheet = activeSheet.get();
        if (sheet != null && sheet.isAttached() && sheet.isVisible() && !sheet.isBusy()) {
            saveSelected(sheet);
        }
    }

    private static <K> void saveSelected(PacosEditorTabSheet<K> sheet) {
        sheet.save(sheet.selectedKey(), Origin.SHORTCUT);
    }

    /**
     * Requests guarded shutdown. The caller must route the window's user close
     * command here, not intercept DesktopWindow.close() during forced teardown.
     */
    public <K> CompletionStage<BatchResult<K>> requestClose(PacosEditorTabSheet<K> sheet) {
        Objects.requireNonNull(sheet, "sheet");
        if (closed || closePending) {
            return CompletableFuture.completedFuture(
                    new BatchResult<>(BatchResult.Status.BUSY, List.of()));
        }
        closePending = true;
        return sheet.requestWorkspaceClose().whenComplete((result, error) -> {
            closePending = false;
            if (!closed && error == null && result != null && result.isCommittedClose()
                    && sheet.keys().isEmpty()) {
                sheet.dispose();
                owner.shutDown();
            }
        });
    }

    /** Releases only registrations owned by this binding. */
    @Override
    public void close() {
        if (!closed) {
            closed = true;
            saveRegistration.remove();
        }
    }
}
