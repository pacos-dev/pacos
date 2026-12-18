package org.pacos.common.view.tab.document;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import org.pacos.base.component.tab.document.BatchResult;
import org.pacos.base.component.tab.document.CloseCommitResult;
import org.pacos.base.component.tab.document.CloseDecision;
import org.pacos.base.component.tab.document.DocumentState;
import org.pacos.base.component.tab.document.EditorDocument;
import org.pacos.base.component.tab.document.SaveResult;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class EditorLifecycleTest {

    @Test
    void whenExecutorRejectsOperationThenCompleteFailureAndReleaseReservation() {
        EditorLifecycle<String> lifecycle = new EditorLifecycle<>(command -> {
            throw new RejectedExecutionException();
        });
        var operation = lifecycle.saveAll(List.of(document("one", true))).toCompletableFuture();

        assertTrue(operation.isDone());
        assertEquals(BatchResult.Status.FAILED, operation.join().status());
        assertFalse(lifecycle.isBusy());
    }

    @Test
    void whenCloseCancelledThenDoNotCommit() {
        EditorLifecycle<String> lifecycle = new EditorLifecycle<>(Runnable::run);
        EditorDocument<String> document = document("one", true);
        AtomicInteger commits = new AtomicInteger();

        BatchResult<String> result = lifecycle.close(List.of(document),
                targets -> CompletableFuture.completedFuture(CloseDecision.CANCEL),
                target -> true, targets -> {
                    commits.incrementAndGet();
                    return CompletableFuture.completedFuture(true);
                }).toCompletableFuture().join();

        assertEquals(BatchResult.Status.CANCELLED, result.status());
        assertEquals(0, commits.get());
        assertFalse(lifecycle.isBusy());
    }

    @Test
    void whenSecondSaveFailsThenKeepFirstOutcome() {
        EditorLifecycle<String> lifecycle = new EditorLifecycle<>(Runnable::run);
        EditorDocument<String> first = document("one", true);
        EditorDocument<String> second = document("two", true);
        when(first.save()).thenReturn(CompletableFuture.completedFuture(SaveResult.saved()));
        when(second.save()).thenReturn(CompletableFuture.completedFuture(SaveResult.failed("failure")));

        BatchResult<String> result = lifecycle.saveAll(List.of(first, second)).toCompletableFuture().join();

        assertEquals(BatchResult.Status.FAILED, result.status());
        assertEquals(2, result.entries().size());
        assertTrue(result.entries().getFirst().result().committed());
        assertFalse(lifecycle.isBusy());
    }

    @Test
    void whenSavePendingThenRejectConcurrentOperation() {
        EditorLifecycle<String> lifecycle = new EditorLifecycle<>(Runnable::run);
        EditorDocument<String> document = document("one", true);
        CompletableFuture<SaveResult<String>> pending = new CompletableFuture<>();
        when(document.save()).thenReturn(pending);

        var first = lifecycle.saveAll(List.of(document));
        var second = lifecycle.saveAll(List.of(document)).toCompletableFuture().join();

        assertTrue(lifecycle.isBusy());
        assertEquals(BatchResult.Status.BUSY, second.status());
        pending.complete(SaveResult.saved());
        assertEquals(BatchResult.Status.COMPLETED, first.toCompletableFuture().join().status());
        assertFalse(lifecycle.isBusy());
    }

    @Test
    void whenCancelPendingSaveThenDoNotStartNextDocument() {
        EditorLifecycle<String> lifecycle = new EditorLifecycle<>(Runnable::run);
        EditorDocument<String> first = document("one", true);
        EditorDocument<String> second = document("two", true);
        CompletableFuture<SaveResult<String>> pending = new CompletableFuture<>();
        when(first.save()).thenReturn(pending);

        var operation = lifecycle.saveAll(List.of(first, second));
        lifecycle.cancelPending();
        pending.complete(SaveResult.saved());

        assertEquals(BatchResult.Status.STALE, operation.toCompletableFuture().join().status());
        verify(second, never()).save();
        assertFalse(lifecycle.isBusy());
    }

    @Test
    void whenDocumentChangesDuringConfirmationThenRejectDiscard() {
        EditorLifecycle<String> lifecycle = new EditorLifecycle<>(Runnable::run);
        EditorDocument<String> document = document("one", true);
        CompletableFuture<CloseDecision> decision = new CompletableFuture<>();
        AtomicInteger commits = new AtomicInteger();

        var operation = lifecycle.close(List.of(document), targets -> decision,
                target -> true, targets -> {
                    commits.incrementAndGet();
                    return CompletableFuture.completedFuture(true);
                });
        when(document.state()).thenReturn(new DocumentState(1, true, false, false, false));
        decision.complete(CloseDecision.DISCARD);

        assertEquals(BatchResult.Status.STALE, operation.toCompletableFuture().join().status());
        assertEquals(0, commits.get());
    }

    @Test
    void whenPreCloseRejectsThenDoNotConfirmOrCommit() {
        EditorLifecycle<String> lifecycle = new EditorLifecycle<>(Runnable::run);
        EditorDocument<String> document = document("one", true);
        when(document.preClose()).thenReturn(CompletableFuture.completedFuture(false));
        AtomicInteger calls = new AtomicInteger();

        var result = lifecycle.close(List.of(document), targets -> {
            calls.incrementAndGet();
            return CompletableFuture.completedFuture(CloseDecision.DISCARD);
        }, target -> true, targets -> {
            calls.incrementAndGet();
            return CompletableFuture.completedFuture(true);
        }).toCompletableFuture().join();

        assertEquals(BatchResult.Status.CANCELLED, result.status());
        assertEquals(0, calls.get());
    }

    @Test
    void whenCloseCapabilityDeniedThenDoNotCommitBatch() {
        EditorLifecycle<String> lifecycle = new EditorLifecycle<>(Runnable::run);
        EditorDocument<String> first = document("one", false);
        EditorDocument<String> second = document("two", false);
        when(second.canClose()).thenReturn(false);
        AtomicInteger commits = new AtomicInteger();

        var result = lifecycle.close(List.of(first, second),
                targets -> CompletableFuture.completedFuture(CloseDecision.DISCARD),
                target -> true, targets -> {
                    commits.incrementAndGet();
                    return CompletableFuture.completedFuture(true);
                }).toCompletableFuture().join();

        assertEquals(BatchResult.Status.CANCELLED, result.status());
        assertEquals(0, commits.get());
    }

    @Test
    void whenWorkspacePreparationRejectedThenSkipDocumentPreparation() {
        var lifecycle = new EditorLifecycle<String>(Runnable::run);
        var document = document("one", true);
        lifecycle.setWorkspacePrepare(() -> CompletableFuture.completedFuture(false));

        assertEquals(BatchResult.Status.CANCELLED, lifecycle.saveAll(List.of(document)).toCompletableFuture().join().status());
        verify(document, never()).prepare();
        assertFalse(lifecycle.isBusy());
    }

    @Test
    void whenWorkspacePreparationFailsThenReleaseBusyState() {
        var lifecycle = new EditorLifecycle<String>(Runnable::run);
        lifecycle.setWorkspacePrepare(() -> CompletableFuture.failedFuture(new IllegalStateException("Preparation failed")));

        assertEquals(BatchResult.Status.FAILED, lifecycle.saveAll(List.of()).toCompletableFuture().join().status());
        assertFalse(lifecycle.isBusy());
    }

    @Test
    void whenDocumentPreparationRejectedThenSkipSave() {
        var lifecycle = new EditorLifecycle<String>(Runnable::run);
        var document = document("one", true);
        when(document.prepare()).thenReturn(CompletableFuture.completedFuture(false));

        assertEquals(BatchResult.Status.CANCELLED, lifecycle.saveAll(List.of(document)).toCompletableFuture().join().status());
        verify(document, never()).save();
    }

    @Test
    void whenDocumentNoLongerOpenThenRejectOperationAsStale() {
        var lifecycle = new EditorLifecycle<String>(Runnable::run);
        var document = document("one", true);

        assertEquals(BatchResult.Status.STALE, lifecycle.saveAll(List.of(document), value -> false)
                .toCompletableFuture().join().status());
        verify(document, never()).prepare();
    }

    @Test
    void whenCleanDocumentSavedThenSkipPersistence() {
        var lifecycle = new EditorLifecycle<String>(Runnable::run);
        var document = document("one", false);

        var result = lifecycle.saveAll(List.of(document)).toCompletableFuture().join();

        assertEquals(BatchResult.Status.COMPLETED, result.status());
        assertEquals(SaveResult.Status.SKIPPED, result.entries().getFirst().result().status());
        verify(document, never()).save();
    }

    @Test
    void whenDirtyDocumentCannotSaveThenReportPermissionDenied() {
        var lifecycle = new EditorLifecycle<String>(Runnable::run);
        var document = document("one", true);
        when(document.canSave()).thenReturn(false);

        var result = lifecycle.saveAll(List.of(document)).toCompletableFuture().join();

        assertEquals(BatchResult.Status.FAILED, result.status());
        assertEquals(SaveResult.Status.PERMISSION_DENIED, result.entries().getFirst().result().status());
        verify(document, never()).save();
    }

    @Test
    void whenCleanDocumentClosedThenCommitWithoutConfirmation() {
        var lifecycle = new EditorLifecycle<String>(Runnable::run);
        var document = document("one", false);

        var result = lifecycle.close(List.of(document), targets -> {
            throw new AssertionError("Unexpected confirmation");
        }, target -> true, targets -> CompletableFuture.completedFuture(true)).toCompletableFuture().join();

        assertEquals(BatchResult.Status.COMPLETED, result.status());
        verify(document, never()).save();
    }

    @Test
    void whenConfirmationReturnsNullThenCancelClose() {
        var lifecycle = new EditorLifecycle<String>(Runnable::run);
        var document = document("one", true);

        var result = lifecycle.close(List.of(document), targets -> CompletableFuture.completedFuture(null),
                target -> true, targets -> {
                    throw new AssertionError("Unexpected close");
                }).toCompletableFuture().join();

        assertEquals(BatchResult.Status.CANCELLED, result.status());
    }

    @Test
    void whenCloseCommitRejectedThenReportFailure() {
        var lifecycle = new EditorLifecycle<String>(Runnable::run);
        var document = document("one", false);

        var result = lifecycle.close(List.of(document), targets -> CompletableFuture.completedFuture(CloseDecision.DISCARD),
                target -> true, targets -> CompletableFuture.completedFuture(false)).toCompletableFuture().join();

        assertEquals(BatchResult.Status.FAILED, result.status());
    }

    @Test
    void whenCloseCommittedWithWarningsThenPreserveWarnings() {
        var lifecycle = new EditorLifecycle<String>(Runnable::run);
        var document = document("one", false);

        var result = lifecycle.closeWithOutcome(List.of(document),
                targets -> CompletableFuture.completedFuture(CloseDecision.DISCARD),
                target -> true, context -> CompletableFuture.completedFuture(CloseCommitResult.accepted(List.of("Refresh failed"))),
                (target, saved) -> saved, EditorDocument::key).toCompletableFuture().join();

        assertEquals(BatchResult.Status.COMMITTED_WITH_WARNING, result.status());
        assertEquals(List.of("Refresh failed"), result.warnings());
    }

    @SuppressWarnings("unchecked")
    private EditorDocument<String> document(String key, boolean dirty) {
        EditorDocument<String> document = mock(EditorDocument.class);
        when(document.canClose()).thenReturn(true);
        when(document.preClose()).thenReturn(CompletableFuture.completedFuture(true));
        when(document.key()).thenReturn(key);
        when(document.state()).thenReturn(new DocumentState(0, dirty, false, false, false));
        when(document.canSave()).thenReturn(true);
        when(document.prepare()).thenReturn(CompletableFuture.completedFuture(true));
        when(document.preSave()).thenReturn(CompletableFuture.completedFuture(true));
        when(document.postSave(any())).thenReturn(CompletableFuture.completedFuture(null));
        return document;
    }
}
