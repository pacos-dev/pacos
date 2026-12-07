package org.pacos.common.view.tab;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import org.pacos.base.component.tab.document.EditorDocument;

/** Prepares a selection transition without altering the currently visible editor. */
final class EditorTabSelection {

    private EditorTabSelection() {
    }

    static <K> CompletionStage<Boolean> execute(EditorDocument<K> previous, K previousKey, K nextKey,
            BiFunction<K, K, CompletionStage<Boolean>> commit,
            Supplier<CompletionStage<Boolean>> workspacePrepare,
            BooleanSupplier valid, Executor executor) {
        return CompletableFuture.completedFuture(true)
                .thenComposeAsync(ignored -> valid.getAsBoolean()
                        ? workspacePrepare.get() : CompletableFuture.completedFuture(false), executor)
                .thenComposeAsync(prepared -> prepareDocument(previous, prepared, valid), executor)
                .thenComposeAsync(prepared -> Boolean.TRUE.equals(prepared) && valid.getAsBoolean()
                        ? commit.apply(previousKey, nextKey) : CompletableFuture.completedFuture(false), executor);
    }

    private static CompletionStage<Boolean> prepareDocument(EditorDocument<?> previous,
            Boolean prepared, BooleanSupplier valid) {
        if (!Boolean.TRUE.equals(prepared) || !valid.getAsBoolean()) {
            return CompletableFuture.completedFuture(false);
        }
        return previous == null ? CompletableFuture.completedFuture(true) : previous.prepare();
    }
}
