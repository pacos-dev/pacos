package org.pacos.common.view.tab;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import org.pacos.common.view.tab.document.EditorDocument;

/** Prepares a selection transition without altering the currently visible editor. */
final class EditorTabSelection {

    private EditorTabSelection() {
    }

    static CompletionStage<Boolean> prepare(EditorDocument<?> previous,
            Supplier<CompletionStage<Boolean>> workspacePrepare,
            BooleanSupplier valid, Executor executor) {
        return CompletableFuture.completedFuture(true)
                .thenComposeAsync(ignored -> valid.getAsBoolean()
                        ? workspacePrepare.get() : CompletableFuture.completedFuture(false), executor)
                .thenComposeAsync(prepared -> prepareDocument(previous, prepared, valid), executor);
    }

    private static CompletionStage<Boolean> prepareDocument(EditorDocument<?> previous,
            Boolean prepared, BooleanSupplier valid) {
        if (!Boolean.TRUE.equals(prepared) || !valid.getAsBoolean()) {
            return CompletableFuture.completedFuture(false);
        }
        return previous == null ? CompletableFuture.completedFuture(true) : previous.prepare();
    }
}
