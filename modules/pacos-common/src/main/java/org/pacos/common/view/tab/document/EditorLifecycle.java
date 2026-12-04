package org.pacos.common.view.tab.document;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;
import java.util.function.Function;
import java.util.function.Predicate;

/** Sequential document operations. The supplied executor must serialize work on the owning UI. */
public final class EditorLifecycle<K> {

    private final Executor executor;
    private boolean busy;

    public EditorLifecycle(Executor executor) {
        this.executor = Objects.requireNonNull(executor, "executor");
    }

    public boolean isBusy() {
        return busy;
    }

    /** Saves dirty or recoverable documents in the given order, stopping on the first failure. */
    public CompletionStage<BatchResult<K>> saveAll(List<EditorDocument<K>> documents) {
        return run(documents, targets -> savePrepared(targets, new ArrayList<>(), 0));
    }

    /** Prepares, confirms, saves if needed, and commits a guarded close batch. */
    public CompletionStage<BatchResult<K>> close(List<EditorDocument<K>> documents,
            Function<List<EditorDocument<K>>, CompletionStage<CloseDecision>> confirm,
            Predicate<EditorDocument<K>> stillOpen,
            Function<List<EditorDocument<K>>, CompletionStage<Boolean>> commitClose) {
        Objects.requireNonNull(confirm, "confirm");
        Objects.requireNonNull(stillOpen, "stillOpen");
        Objects.requireNonNull(commitClose, "commitClose");
        return run(documents, targets -> {
            List<DocumentState> baseline = targets.stream().map(EditorDocument::state).toList();
            List<EditorDocument<K>> protectedTargets = targets.stream()
                    .filter(document -> document.state().requiresConfirmation()).toList();
            CompletionStage<CloseDecision> decision = protectedTargets.isEmpty()
                    ? CompletableFuture.completedFuture(CloseDecision.DISCARD)
                    : confirm.apply(protectedTargets);
            return decision.thenComposeAsync(choice -> {
                if (choice == null || choice == CloseDecision.CANCEL) {
                    return completed(BatchResult.Status.CANCELLED, List.of());
                }
                if (!unchanged(targets, baseline, stillOpen)) {
                    return completed(BatchResult.Status.STALE, List.of());
                }
                CompletionStage<BatchResult<K>> saved = choice == CloseDecision.SAVE
                        ? savePrepared(targets, new ArrayList<>(), 0)
                        : completed(BatchResult.Status.COMPLETED, List.of());
                return saved.thenComposeAsync(result -> {
                    if (result.status() != BatchResult.Status.COMPLETED) {
                        return CompletableFuture.completedFuture(result);
                    }
                    if (!targets.stream().allMatch(stillOpen)
                            || (choice == CloseDecision.SAVE && targets.stream()
                                    .anyMatch(document -> document.state().requiresConfirmation()))
                            || (choice == CloseDecision.DISCARD && !unchanged(targets, baseline, stillOpen))) {
                        return completed(BatchResult.Status.STALE, result.entries());
                    }
                    return commitClose.apply(targets).thenApplyAsync(committed ->
                            new BatchResult<>(Boolean.TRUE.equals(committed)
                                    ? BatchResult.Status.COMPLETED : BatchResult.Status.FAILED,
                                    result.entries()), executor);
                }, executor);
            }, executor);
        });
    }

    private boolean unchanged(List<EditorDocument<K>> targets, List<DocumentState> baseline,
            Predicate<EditorDocument<K>> stillOpen) {
        for (int index = 0; index < targets.size(); index++) {
            EditorDocument<K> document = targets.get(index);
            if (!stillOpen.test(document) || !baseline.get(index).equals(document.state())) {
                return false;
            }
        }
        return true;
    }

    private CompletionStage<BatchResult<K>> run(List<EditorDocument<K>> documents,
            Function<List<EditorDocument<K>>, CompletionStage<BatchResult<K>>> operation) {
        List<EditorDocument<K>> targets = List.copyOf(documents);
        if (busy) {
            return completed(BatchResult.Status.BUSY, List.of());
        }
        busy = true;
        return prepare(targets, 0).thenComposeAsync(prepared -> prepared
                ? operation.apply(targets) : completed(BatchResult.Status.CANCELLED, List.of()), executor)
                .handleAsync((outcome, error) -> {
                    busy = false;
                    return error == null ? outcome : new BatchResult<>(BatchResult.Status.FAILED, List.of());
                }, executor);
    }

    private CompletionStage<Boolean> prepare(List<EditorDocument<K>> targets, int index) {
        if (index == targets.size()) {
            return CompletableFuture.completedFuture(true);
        }
        return CompletableFuture.completedFuture(true).thenComposeAsync(ignored ->
                targets.get(index).prepare(), executor).thenComposeAsync(prepared ->
                Boolean.TRUE.equals(prepared) ? prepare(targets, index + 1)
                        : CompletableFuture.completedFuture(false), executor);
    }

    private CompletionStage<BatchResult<K>> savePrepared(List<EditorDocument<K>> targets,
            List<BatchResult.Entry<K>> entries, int index) {
        if (index == targets.size()) {
            return completed(BatchResult.Status.COMPLETED, entries);
        }
        EditorDocument<K> document = targets.get(index);
        K key = document.key();
        if (!document.state().requiresConfirmation()) {
            entries.add(new BatchResult.Entry<>(key, new SaveResult<>(SaveResult.Status.SKIPPED, null, null)));
            return savePrepared(targets, entries, index + 1);
        }
        if (!document.canSave()) {
            entries.add(new BatchResult.Entry<>(key,
                    new SaveResult<>(SaveResult.Status.PERMISSION_DENIED, null, null)));
            return completed(BatchResult.Status.FAILED, entries);
        }
        return CompletableFuture.completedFuture(true).thenComposeAsync(ignored ->
                document.save(), executor).handleAsync((result, error) ->
                error == null && result != null ? result : SaveResult.<K>failed(
                        error == null ? "Missing save result" : error.getMessage()), executor)
                .thenComposeAsync(result -> {
                    entries.add(new BatchResult.Entry<>(key, result));
                    if (!result.permitsClose()) {
                        return completed(result.status() == SaveResult.Status.CANCELLED
                                ? BatchResult.Status.CANCELLED : BatchResult.Status.FAILED, entries);
                    }
                    return savePrepared(targets, entries, index + 1);
                }, executor);
    }

    private CompletionStage<BatchResult<K>> completed(BatchResult.Status status,
            List<BatchResult.Entry<K>> entries) {
        return CompletableFuture.completedFuture(new BatchResult<>(status, entries));
    }
}
