package org.pacos.common.view.tab.document;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

import org.pacos.base.component.tab.document.BatchResult;
import org.pacos.base.component.tab.document.CloseContext;
import org.pacos.base.component.tab.document.CloseDecision;
import org.pacos.base.component.tab.document.DocumentState;
import org.pacos.base.component.tab.document.EditorDocument;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CloseContextTest {

    @Test
    void whenCloseCleanDocumentThenDoNotMarkExplicitDiscard() {
        EditorDocument<String> document = document(false);
        AtomicReference<CloseContext<String>> captured = new AtomicReference<>();

        var result = close(document, captured);

        assertEquals(BatchResult.Status.COMPLETED, result.status());
        assertFalse(captured.get().discardsChanges());
        assertEquals("registered", captured.get().targets().getFirst().key());
    }

    @Test
    void whenDiscardDirtyDocumentThenCaptureDecisionAndExpectedState() {
        EditorDocument<String> document = document(true);
        AtomicReference<CloseContext<String>> captured = new AtomicReference<>();

        var result = close(document, captured);

        assertEquals(BatchResult.Status.COMPLETED, result.status());
        assertTrue(captured.get().discardsChanges());
        assertEquals(document.state(), captured.get().targets().getFirst().expectedState());
    }

    @Test
    void whenConstructContextThenCopyTargets() {
        EditorDocument<String> document = document(true);
        List<CloseContext.Target<String>> targets = new ArrayList<>();
        targets.add(new CloseContext.Target<>("a", document, document.state()));
        CloseContext<String> context = new CloseContext<>(targets, CloseDecision.DISCARD, true);

        targets.clear();

        assertEquals(1, context.targets().size());
    }

    private BatchResult<String> close(EditorDocument<String> document,
            AtomicReference<CloseContext<String>> captured) {
        EditorLifecycle<String> lifecycle = new EditorLifecycle<>(Runnable::run);
        return lifecycle.closeWithContext(List.of(document),
                targets -> CompletableFuture.completedFuture(CloseDecision.DISCARD),
                target -> true, context -> {
                    captured.set(context);
                    return CompletableFuture.completedFuture(true);
                }, (target, result) -> result, target -> "registered").toCompletableFuture().join();
    }

    @SuppressWarnings("unchecked")
    private EditorDocument<String> document(boolean dirty) {
        EditorDocument<String> document = mock(EditorDocument.class);
        when(document.canClose()).thenReturn(true);
        when(document.preClose()).thenReturn(CompletableFuture.completedFuture(true));
        when(document.prepare()).thenReturn(CompletableFuture.completedFuture(true));
        when(document.state()).thenReturn(new DocumentState(1, dirty, false, false, false));
        return document;
    }
}
