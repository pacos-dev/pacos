package org.pacos.common.view.tab.document;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.Test;

import org.pacos.base.component.tab.document.DocumentState;
import org.pacos.base.component.tab.document.EditorDocument;
import org.pacos.base.component.tab.document.SaveResult;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DocumentSavePipelineTest {

    @Test
    void whenSaveSucceedsThenInvokeHooksInOrder() {
        EditorDocument<String> document = document();
        List<String> order = new ArrayList<>();
        when(document.preSave()).thenAnswer(invocation -> {
            order.add("pre");
            return CompletableFuture.completedFuture(true);
        });
        when(document.save()).thenAnswer(invocation -> {
            order.add("save");
            return CompletableFuture.completedFuture(SaveResult.saved());
        });
        when(document.postSave(any())).thenAnswer(invocation -> {
            order.add("post");
            return CompletableFuture.completedFuture(null);
        });

        var result = DocumentSavePipeline.execute(document, value -> true, value -> true,
                EditorDocument::save, saved -> {
                    order.add("reconcile");
                    return saved;
                }, Runnable::run).toCompletableFuture().join();

        assertEquals(SaveResult.Status.SAVED, result.status());
        assertEquals(List.of("pre", "save", "reconcile", "post"), order);
    }

    @Test
    void whenPreSaveRejectsThenDoNotPersist() {
        EditorDocument<String> document = document();
        when(document.preSave()).thenReturn(CompletableFuture.completedFuture(false));

        var result = DocumentSavePipeline.execute(document, value -> true, value -> true,
                EditorDocument::save, saved -> saved, Runnable::run).toCompletableFuture().join();

        assertEquals(SaveResult.Status.VALIDATION_FAILED, result.status());
        verify(document, never()).save();
        verify(document, never()).postSave(any());
    }

    @Test
    void whenPostSaveFailsThenReportCommittedWarning() {
        EditorDocument<String> document = document();
        when(document.save()).thenReturn(CompletableFuture.completedFuture(
                new SaveResult<>(SaveResult.Status.SAVED, null, "replacement")));
        when(document.postSave(any())).thenReturn(
                CompletableFuture.failedFuture(new IllegalStateException("Refresh failed")));

        var result = DocumentSavePipeline.execute(document, value -> true, value -> true,
                EditorDocument::save, saved -> saved, Runnable::run).toCompletableFuture().join();

        assertEquals(SaveResult.Status.COMMITTED_WITH_WARNING, result.status());
        assertEquals("replacement", result.replacementKey());
    }

    @Test
    void whenRevisionChangesDuringPreSaveThenDoNotPersist() {
        EditorDocument<String> document = document();
        CompletableFuture<Boolean> pending = new CompletableFuture<>();
        when(document.preSave()).thenReturn(pending);

        var operation = DocumentSavePipeline.execute(document, value -> true, value -> true,
                EditorDocument::save, result -> result, Runnable::run);
        when(document.state()).thenReturn(new DocumentState(1, true, false, false, false));
        pending.complete(true);

        assertEquals(SaveResult.Status.CONFLICT, operation.toCompletableFuture().join().status());
        verify(document, never()).save();
    }

    @Test
    void whenPermissionDeniedThenSkipPersistence() {
        var document = document();

        var result = DocumentSavePipeline.execute(document, value -> true, value -> false,
                EditorDocument::save, saved -> saved, Runnable::run).toCompletableFuture().join();

        assertEquals(SaveResult.Status.PERMISSION_DENIED, result.status());
        verify(document, never()).preSave();
        verify(document, never()).save();
    }

    @Test
    void whenSaveReturnsNullThenReportFailure() {
        var document = document();
        when(document.save()).thenReturn(CompletableFuture.completedFuture(null));

        var result = DocumentSavePipeline.execute(document, value -> true, value -> true,
                EditorDocument::save, saved -> saved, Runnable::run).toCompletableFuture().join();

        assertEquals(SaveResult.Status.FAILED, result.status());
        assertEquals("Missing save result", result.message());
        verify(document, never()).postSave(any());
    }

    @Test
    void whenReconciliationFailsThenPreserveCommittedResult() {
        var document = document();
        when(document.save()).thenReturn(CompletableFuture.completedFuture(
                new SaveResult<>(SaveResult.Status.SAVED, "Persisted", "replacement")));

        var result = DocumentSavePipeline.execute(document, value -> true, value -> true,
                EditorDocument::save, saved -> {
                    throw new IllegalStateException("Refresh failed");
                }, Runnable::run).toCompletableFuture().join();

        assertEquals(SaveResult.Status.COMMITTED_WITH_WARNING, result.status());
        assertEquals("Persisted; Refresh failed", result.message());
        assertEquals("replacement", result.replacementKey());
    }

    @Test
    void whenDocumentInvalidBeforePreparationThenCancelWithoutCallingHooks() {
        var document = document();

        var result = DocumentSavePipeline.execute(document, value -> false, value -> true,
                EditorDocument::save, saved -> saved, Runnable::run).toCompletableFuture().join();

        assertEquals(SaveResult.Status.CANCELLED, result.status());
        verify(document, never()).preSave();
        verify(document, never()).save();
    }

    @Test
    void whenPermissionRevokedDuringPreparationThenDenyPersistence() {
        var document = document();
        var allowed = new AtomicBoolean(true);
        var pending = new CompletableFuture<Boolean>();
        when(document.preSave()).thenReturn(pending);

        var operation = DocumentSavePipeline.execute(document, value -> true, value -> allowed.get(),
                EditorDocument::save, saved -> saved, Runnable::run);
        allowed.set(false);
        pending.complete(true);

        assertEquals(SaveResult.Status.PERMISSION_DENIED, operation.toCompletableFuture().join().status());
        verify(document, never()).save();
    }

    @Test
    void whenDocumentInvalidatedDuringPersistenceThenPreserveCommitWithoutReconciliation() {
        var document = document();
        var valid = new AtomicBoolean(true);
        var pending = new CompletableFuture<SaveResult<String>>();
        when(document.save()).thenReturn(pending);

        var operation = DocumentSavePipeline.execute(document, value -> valid.get(), value -> true,
                EditorDocument::save, saved -> {
                    throw new AssertionError("Unexpected reconciliation");
                }, Runnable::run);
        valid.set(false);
        pending.complete(SaveResult.saved());

        assertEquals(SaveResult.Status.SAVED, operation.toCompletableFuture().join().status());
        verify(document, never()).postSave(any());
    }

    @Test
    void whenReconciliationInvalidatesDocumentThenSkipPostSave() {
        var document = document();
        var valid = new AtomicBoolean(true);
        when(document.save()).thenReturn(CompletableFuture.completedFuture(SaveResult.saved()));

        var result = DocumentSavePipeline.execute(document, value -> valid.get(), value -> true,
                EditorDocument::save, saved -> {
                    valid.set(false);
                    return saved;
                }, Runnable::run).toCompletableFuture().join();

        assertEquals(SaveResult.Status.SAVED, result.status());
        verify(document, never()).postSave(any());
    }

    @Test
    void whenPersistenceFailsExceptionallyThenReturnFailure() {
        var document = document();
        when(document.save()).thenReturn(CompletableFuture.failedFuture(new IllegalStateException("Storage failed")));

        var result = DocumentSavePipeline.execute(document, value -> true, value -> true,
                EditorDocument::save, saved -> saved, Runnable::run).toCompletableFuture().join();

        assertEquals(SaveResult.Status.FAILED, result.status());
        verify(document, never()).postSave(any());
    }

    @Test
    void whenReconciliationThrowsWithoutMessageThenProvideDefaultWarning() {
        var document = document();
        when(document.save()).thenReturn(CompletableFuture.completedFuture(SaveResult.saved()));

        var result = DocumentSavePipeline.execute(document, value -> true, value -> true,
                EditorDocument::save, saved -> {
                    throw new IllegalStateException();
                }, Runnable::run).toCompletableFuture().join();

        assertEquals(SaveResult.Status.COMMITTED_WITH_WARNING, result.status());
        assertEquals("Post-commit processing failed", result.message());
    }

    @SuppressWarnings("unchecked")
    private EditorDocument<String> document() {
        EditorDocument<String> document = mock(EditorDocument.class);
        when(document.state()).thenReturn(new DocumentState(0, true, false, false, false));
        when(document.preSave()).thenReturn(CompletableFuture.completedFuture(true));
        when(document.postSave(any())).thenReturn(CompletableFuture.completedFuture(null));
        return document;
    }
}
