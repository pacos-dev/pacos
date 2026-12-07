package org.pacos.common.view.tab;

import java.util.List;
import java.util.concurrent.CompletableFuture;

import com.vaadin.flow.shared.Registration;
import org.junit.jupiter.api.Test;
import org.pacos.base.component.tab.document.BatchResult;
import org.pacos.base.window.DesktopWindow;
import org.pacos.base.window.manager.ShortcutManager;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class EditorWindowBindingTest {

    private final DesktopWindow owner = mock(DesktopWindow.class);
    private final ShortcutManager shortcuts = mock(ShortcutManager.class);
    private final Registration registration = mock(Registration.class);

    @Test
    void whenCloseCommittedWithWarningAndEmptyThenShutdown() {
        var sheet = sheet();
        when(sheet.requestWorkspaceClose()).thenReturn(CompletableFuture.completedFuture(
                new BatchResult<>(BatchResult.Status.COMMITTED_WITH_WARNING, List.of(), List.of("Warning"))));
        when(sheet.keys()).thenReturn(List.of());
        var binding = binding(sheet);

        binding.requestClose(sheet).toCompletableFuture().join();

        verify(sheet).dispose();
        verify(owner).shutDown();
    }

    @Test
    void whenCloseCommittedButDocumentsRemainThenKeepWindowOpen() {
        var sheet = sheet();
        when(sheet.requestWorkspaceClose()).thenReturn(CompletableFuture.completedFuture(
                new BatchResult<>(BatchResult.Status.COMMITTED_WITH_WARNING, List.of())));
        when(sheet.keys()).thenReturn(List.of("one"));
        var binding = binding(sheet);

        binding.requestClose(sheet).toCompletableFuture().join();

        verify(owner, never()).shutDown();
        verify(sheet, never()).dispose();
    }

    @Test
    void whenClosePendingThenRejectDuplicateAndIgnoreCompletionAfterDisposal() {
        var sheet = sheet();
        var pending = new CompletableFuture<BatchResult<String>>();
        when(sheet.requestWorkspaceClose()).thenReturn(pending);
        var binding = binding(sheet);
        binding.requestClose(sheet);

        assertEquals(BatchResult.Status.BUSY, binding.requestClose(sheet).toCompletableFuture().join().status());
        binding.close();
        binding.close();
        pending.complete(new BatchResult<>(BatchResult.Status.COMPLETED, List.of()));

        verify(registration).remove();
        verify(owner, never()).shutDown();
    }

    private EditorWindowBinding binding(PacosEditorTabSheet<String> sheet) {
        when(shortcuts.registerShortcutSequence(eq(owner), any(), any())).thenReturn(registration);
        return new EditorWindowBinding(owner, shortcuts, () -> sheet);
    }

    @SuppressWarnings("unchecked")
    private PacosEditorTabSheet<String> sheet() {
        return mock(PacosEditorTabSheet.class);
    }
}
