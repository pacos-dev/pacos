package org.pacos.common.view.tab.document;

import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

import org.pacos.base.component.tab.document.EditorDocument;
import org.pacos.base.component.tab.document.SaveResult;

/** Shared save pipeline for ordinary saves and Save as. All callbacks run on the owning UI. */
public final class DocumentSavePipeline {

    private DocumentSavePipeline() {
    }

    @SuppressWarnings("java:S4276") // Preserve the public function-based plugin contract.
    public static <K> CompletionStage<SaveResult<K>> execute(EditorDocument<K> document,
            Predicate<EditorDocument<K>> valid, Predicate<EditorDocument<K>> allowed,
            Function<EditorDocument<K>, CompletionStage<SaveResult<K>>> persist,
            Function<SaveResult<K>, SaveResult<K>> reconcile, Executor executor) {
        long revision = document.state().revision();
        return CompletableFuture.completedFuture(true)
                .thenComposeAsync(ignored -> valid.test(document) && allowed.test(document)
                        ? document.preSave() : CompletableFuture.completedFuture(false), executor)
                .thenComposeAsync(prepared -> {
                    if (!valid.test(document)) {
                        return result(SaveResult.Status.CANCELLED);
                    }
                    if (document.state().revision() != revision) {
                        return result(SaveResult.Status.CONFLICT);
                    }
                    if (!allowed.test(document)) {
                        return result(SaveResult.Status.PERMISSION_DENIED);
                    }
                    if (!Boolean.TRUE.equals(prepared)) {
                        return result(SaveResult.Status.VALIDATION_FAILED);
                    }
                    return persist.apply(document);
                }, executor)
                .handleAsync(DocumentSavePipeline::resolveOutcome, executor)
                .thenComposeAsync(saved -> afterCommit(document, saved, valid, reconcile::apply, executor), executor);
    }

    private static <K> SaveResult<K> resolveOutcome(SaveResult<K> saved, Throwable error) {
        if (error == null && saved != null) {
            return saved;
        }
        return SaveResult.failed(error == null ? "Missing save result" : error.getMessage());
    }

    private static <K> CompletionStage<SaveResult<K>> afterCommit(EditorDocument<K> document,
            SaveResult<K> saved, Predicate<EditorDocument<K>> valid,
            UnaryOperator<SaveResult<K>> reconcile, Executor executor) {
        if (!saved.committed() || !valid.test(document)) {
            return CompletableFuture.completedFuture(saved);
        }
        SaveResult<K> reconciled;
        try {
            reconciled = Objects.requireNonNull(reconcile.apply(saved), "reconciled result");
        } catch (RuntimeException exception) {
            reconciled = warning(saved, exception.getMessage());
        }
        SaveResult<K> outcome = reconciled;
        return CompletableFuture.completedFuture(true)
                .thenComposeAsync(ignored -> valid.test(document)
                        ? document.postSave(outcome) : CompletableFuture.completedFuture(null), executor)
                .handleAsync((ignored, error) -> error == null ? outcome
                        : warning(outcome, error.getMessage()), executor);
    }

    private static <K> SaveResult<K> warning(SaveResult<K> saved, String message) {
        String detail = message == null ? "Post-commit processing failed" : message;
        if (saved.message() != null) {
            detail = saved.message() + "; " + detail;
        }
        return new SaveResult<>(SaveResult.Status.COMMITTED_WITH_WARNING, detail, saved.replacementKey());
    }

    private static <K> CompletionStage<SaveResult<K>> result(SaveResult.Status status) {
        return CompletableFuture.completedFuture(new SaveResult<>(status, null, null));
    }
}
