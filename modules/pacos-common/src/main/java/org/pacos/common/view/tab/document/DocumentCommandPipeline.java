package org.pacos.common.view.tab.document;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

/** Prepares and executes optional document commands independently of tab presentation. */
public final class DocumentCommandPipeline {

    private DocumentCommandPipeline() {
    }

    public static <K> CompletionStage<SaveResult<K>> execute(EditorDocument<K> document,
            Supplier<CompletionStage<Boolean>> workspacePrepare,
            Predicate<EditorDocument<K>> valid, Predicate<EditorDocument<K>> allowed,
            Function<EditorDocument<K>, CompletionStage<SaveResult<K>>> operation, Executor executor) {
        return CompletableFuture.completedFuture(true)
                .thenComposeAsync(ignored -> valid.test(document)
                        ? workspacePrepare.get() : CompletableFuture.completedFuture(false), executor)
                .thenComposeAsync(prepared -> Boolean.TRUE.equals(prepared) && valid.test(document)
                        ? document.prepare() : CompletableFuture.completedFuture(false), executor)
                .thenComposeAsync(prepared -> {
                    if (!Boolean.TRUE.equals(prepared) || !valid.test(document)) {
                        return result(SaveResult.Status.CANCELLED);
                    }
                    if (!allowed.test(document)) {
                        return result(SaveResult.Status.PERMISSION_DENIED);
                    }
                    return operation.apply(document);
                }, executor)
                .handleAsync((outcome, error) -> error == null && outcome != null ? outcome
                        : SaveResult.<K>failed(error == null ? "Missing operation result" : error.getMessage()), executor);
    }

    private static <K> CompletionStage<SaveResult<K>> result(SaveResult.Status status) {
        return CompletableFuture.completedFuture(new SaveResult<>(status, null, null));
    }
}
