package org.pacos.common.view.tab.document;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

import org.pacos.base.component.tab.document.BatchResult;
import org.pacos.base.component.tab.document.CloseCommitResult;
import org.pacos.base.component.tab.document.CloseContext;
import org.pacos.base.component.tab.document.CloseDecision;
import org.pacos.base.component.tab.document.DocumentState;
import org.pacos.base.component.tab.document.EditorDocument;
import org.pacos.base.component.tab.document.SaveResult;

/** Sequential document operations. The supplied executor must serialize work on the owning UI. */
public final class EditorLifecycle<K> {

    private final Executor executor;
    private volatile boolean busy;
    private Supplier<CompletionStage<Boolean>> workspacePrepare = () -> CompletableFuture.completedFuture(true);
    private volatile long generation;
    private CompletableFuture<BatchResult<K>> active;

    public EditorLifecycle(Executor executor) {
        this.executor = Objects.requireNonNull(executor, "executor");
    }

    public void setWorkspacePrepare(Supplier<CompletionStage<Boolean>> prepare) {
        if (busy) {
            throw new IllegalStateException("Cannot configure a running lifecycle");
        }
        workspacePrepare = Objects.requireNonNull(prepare, "prepare");
    }

    public boolean isBusy() {
        return busy;
    }

    /** Saves dirty or recoverable documents in the given order, stopping on the first failure. */
    public CompletionStage<BatchResult<K>> saveAll(List<EditorDocument<K>> documents) {
        return saveAll(documents, document -> true);
    }

    public CompletionStage<BatchResult<K>> saveAll(List<EditorDocument<K>> documents,
            Predicate<EditorDocument<K>> stillOpen) {
        return saveAll(documents, stillOpen, (document, result) -> result);
    }

    public CompletionStage<BatchResult<K>> saveAll(List<EditorDocument<K>> documents,
            Predicate<EditorDocument<K>> stillOpen,
            BiFunction<EditorDocument<K>, SaveResult<K>, SaveResult<K>> reconcile) {
        long token = generation + 1;
        return run(documents, stillOpen, targets -> savePrepared(targets, new ArrayList<>(), 0,
                document -> generation == token && stillOpen.test(document), reconcile));
    }

    /** Invalidates pending work without pretending to undo already committed domain operations. */
    public synchronized void cancelPending() {
        generation++;
        busy = false;
        CompletableFuture<BatchResult<K>> pending = active;
        active = null;
        if (pending != null) {
            pending.complete(new BatchResult<>(BatchResult.Status.STALE, List.of()));
        }
    }

    /** Prepares, confirms, saves if needed, and commits a guarded close batch. */
    public CompletionStage<BatchResult<K>> close(List<EditorDocument<K>> documents,
            Function<List<EditorDocument<K>>, CompletionStage<CloseDecision>> confirm,
            Predicate<EditorDocument<K>> stillOpen,
            Function<List<EditorDocument<K>>, CompletionStage<Boolean>> commitClose) {
        return close(documents, confirm, stillOpen, commitClose, (document, result) -> result);
    }

    public CompletionStage<BatchResult<K>> close(List<EditorDocument<K>> documents,
            Function<List<EditorDocument<K>>, CompletionStage<CloseDecision>> confirm,
            Predicate<EditorDocument<K>> stillOpen,
            Function<List<EditorDocument<K>>, CompletionStage<Boolean>> commitClose,
            BiFunction<EditorDocument<K>, SaveResult<K>, SaveResult<K>> reconcile) {
        return closeWithContext(documents, confirm, stillOpen,
                context -> commitClose.apply(context.documents()), reconcile, EditorDocument::key);
    }

    /** Commits a batch with the captured decision and expected document states. */
    public CompletionStage<BatchResult<K>> closeWithContext(List<EditorDocument<K>> documents,
            Function<List<EditorDocument<K>>, CompletionStage<CloseDecision>> confirm,
            Predicate<EditorDocument<K>> stillOpen,
            Function<CloseContext<K>, CompletionStage<Boolean>> commitClose,
            BiFunction<EditorDocument<K>, SaveResult<K>, SaveResult<K>> reconcile,
            Function<EditorDocument<K>, K> keyResolver) {
        return closeWithOutcome(documents, confirm, stillOpen,
                context -> commitClose.apply(context).thenApply(committed -> Boolean.TRUE.equals(committed)
                        ? CloseCommitResult.accepted(List.of()) : CloseCommitResult.rejected()), reconcile, keyResolver);
    }

    /** Preserves warnings when a committed close cannot be fully reconciled. */
    public CompletionStage<BatchResult<K>> closeWithOutcome(List<EditorDocument<K>> documents,
            Function<List<EditorDocument<K>>, CompletionStage<CloseDecision>> confirm,
            Predicate<EditorDocument<K>> stillOpen,
            Function<CloseContext<K>, CompletionStage<CloseCommitResult>> commitClose,
            BiFunction<EditorDocument<K>, SaveResult<K>, SaveResult<K>> reconcile,
            Function<EditorDocument<K>, K> keyResolver) {
        Objects.requireNonNull(confirm, "confirm");
        Objects.requireNonNull(stillOpen, "stillOpen");
        Objects.requireNonNull(commitClose, "commitClose");
        Objects.requireNonNull(keyResolver, "keyResolver");
        long token = generation + 1;
        Predicate<EditorDocument<K>> valid = document -> generation == token && stillOpen.test(document);
        return run(documents, valid, targets -> prepareClose(targets, valid)
                .thenComposeAsync(prepared -> Boolean.TRUE.equals(prepared)
                        ? confirmAndClose(targets, confirm, valid, commitClose, reconcile, keyResolver)
                        : completed(BatchResult.Status.CANCELLED, List.of()), executor));
    }

    /**
     * Prepares the workspace once, skips protected or vetoed candidates and commits
     * up to the requested number as one clean-only close batch. Never saves or
     * requests a discard decision.
     */
    public CompletionStage<BatchResult<K>> closeCleanUpTo(List<EditorDocument<K>> candidates, int maximum,
            Predicate<EditorDocument<K>> stillOpen,
            Function<CloseContext<K>, CompletionStage<CloseCommitResult>> commitClose,
            Function<EditorDocument<K>, K> keyResolver) {
        List<EditorDocument<K>> ordered = List.copyOf(candidates);
        if (maximum < 1 || ordered.isEmpty()) {
            return completed(BatchResult.Status.COMPLETED, List.of());
        }
        long token = generation + 1;
        Predicate<EditorDocument<K>> valid = document -> generation == token
                && stillOpen.test(document) && canRetainClose(document);
        return run(List.of(), valid, ignored -> collectCleanCandidates(ordered, maximum, valid)
                .thenComposeAsync(targets -> {
                    List<EditorDocument<K>> current = targets.stream().filter(valid).toList();
                    if (current.isEmpty()) {
                        return completed(BatchResult.Status.CANCELLED, List.of());
                    }
                    return confirmAndClose(current,
                            protectedDocuments -> CompletableFuture.completedFuture(CloseDecision.CANCEL),
                            valid, commitClose, (document, result) -> result, keyResolver);
                }, executor));
    }

    private boolean canRetainClose(EditorDocument<K> document) {
        DocumentState state = document.state();
        return document.canClose() && !state.requiresConfirmation() && !state.conflict();
    }

    private CompletionStage<List<EditorDocument<K>>> collectCleanCandidates(
            List<EditorDocument<K>> candidates, int maximum, Predicate<EditorDocument<K>> valid) {
        List<EditorDocument<K>> accepted = new ArrayList<>();
        CompletionStage<Boolean> preparation = CompletableFuture.completedFuture(true);
        for (EditorDocument<K> document : candidates) {
            preparation = preparation.thenComposeAsync(ignored -> {
                if (accepted.size() >= maximum) {
                    accepted.removeIf(candidate -> !valid.test(candidate));
                }
                if (accepted.size() >= maximum || !valid.test(document)) {
                    return CompletableFuture.completedFuture(false);
                }
                return prepareCleanCandidate(document, valid).thenApplyAsync(prepared -> {
                    if (Boolean.TRUE.equals(prepared) && valid.test(document)) {
                        accepted.add(document);
                    }
                    return prepared;
                }, executor);
            }, executor);
        }
        return preparation.thenApply(ignored -> List.copyOf(accepted));
    }

    private CompletionStage<Boolean> prepareCleanCandidate(EditorDocument<K> document,
            Predicate<EditorDocument<K>> valid) {
        return CompletableFuture.completedFuture(true)
                .thenComposeAsync(ignored -> valid.test(document)
                        ? document.prepare() : CompletableFuture.completedFuture(false), executor)
                .thenComposeAsync(prepared -> Boolean.TRUE.equals(prepared) && valid.test(document)
                        ? document.preClose() : CompletableFuture.completedFuture(false), executor)
                .handleAsync((prepared, error) -> error == null && Boolean.TRUE.equals(prepared), executor);
    }

    private CompletionStage<Boolean> prepareClose(List<EditorDocument<K>> targets,
            Predicate<EditorDocument<K>> valid) {
        CompletionStage<Boolean> preparation = CompletableFuture.completedFuture(true);
        for (EditorDocument<K> document : targets) {
            preparation = preparation.thenComposeAsync(prepared ->
                    Boolean.TRUE.equals(prepared) && valid.test(document) && document.canClose()
                            ? document.preClose() : CompletableFuture.completedFuture(false), executor);
        }
        return preparation.thenApply(Boolean.TRUE::equals);
    }

    private CompletionStage<BatchResult<K>> confirmAndClose(List<EditorDocument<K>> targets,
            Function<List<EditorDocument<K>>, CompletionStage<CloseDecision>> confirm,
            Predicate<EditorDocument<K>> valid,
            Function<CloseContext<K>, CompletionStage<CloseCommitResult>> commitClose,
            BiFunction<EditorDocument<K>, SaveResult<K>, SaveResult<K>> reconcile,
            Function<EditorDocument<K>, K> keyResolver) {
        if (!targets.stream().allMatch(valid)) {
            return completed(BatchResult.Status.STALE, List.of());
        }
        if (!targets.stream().allMatch(EditorDocument::canClose)) {
            return completed(BatchResult.Status.CANCELLED, List.of());
        }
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
            if (!unchanged(targets, baseline, valid) || !targets.stream().allMatch(EditorDocument::canClose)) {
                return completed(BatchResult.Status.STALE, List.of());
            }
            CompletionStage<BatchResult<K>> saved = choice == CloseDecision.SAVE
                    ? savePrepared(targets, new ArrayList<>(), 0,
                            document -> valid.test(document) && document.canClose()
                                    && revisionUnchanged(document, targets, baseline), reconcile)
                    : completed(BatchResult.Status.COMPLETED, List.of());
            return saved.thenComposeAsync(result -> finishClose(targets, baseline, valid, commitClose,
                    keyResolver, new CloseSelection(choice, !protectedTargets.isEmpty()), result), executor);
        }, executor);
    }

    private record CloseSelection(CloseDecision choice, boolean confirmationRequired) {
    }

    private CompletionStage<BatchResult<K>> finishClose(List<EditorDocument<K>> targets,
            List<DocumentState> baseline, Predicate<EditorDocument<K>> valid,
            Function<CloseContext<K>, CompletionStage<CloseCommitResult>> commitClose,
            Function<EditorDocument<K>, K> keyResolver, CloseSelection selection, BatchResult<K> result) {
        if (result.status() != BatchResult.Status.COMPLETED) {
            return CompletableFuture.completedFuture(result);
        }
        if (!canCommitClose(targets, baseline, valid, selection.choice())) {
            return completed(BatchResult.Status.STALE, result.entries());
        }
        List<DocumentState> commitBaseline = targets.stream().map(EditorDocument::state).toList();
        return CompletableFuture.completedFuture(true)
                .thenComposeAsync(ignored -> unchanged(targets, commitBaseline, valid)
                        && targets.stream().allMatch(EditorDocument::canClose)
                        ? commitClose.apply(new CloseContext<>(targets.stream()
                                .map(document -> new CloseContext.Target<>(keyResolver.apply(document),
                                        document, document.state())).toList(), selection.choice(), selection.confirmationRequired()))
                        : CompletableFuture.completedFuture(CloseCommitResult.rejected()), executor)
                .handleAsync((committed, error) -> closeOutcome(committed, error, result), executor);
    }

    private boolean canCommitClose(List<EditorDocument<K>> targets, List<DocumentState> baseline,
            Predicate<EditorDocument<K>> valid, CloseDecision choice) {
        if (!targets.stream().allMatch(valid) || !targets.stream().allMatch(EditorDocument::canClose)) {
            return false;
        }
        if (choice == CloseDecision.SAVE) {
            return targets.stream().noneMatch(document -> document.state().requiresConfirmation()
                    || !revisionUnchanged(document, targets, baseline));
        }
        return choice != CloseDecision.DISCARD || unchanged(targets, baseline, valid);
    }

    private BatchResult<K> closeOutcome(CloseCommitResult committed, Throwable error, BatchResult<K> saved) {
        if (error != null || committed == null || !committed.committed()) {
            return new BatchResult<>(BatchResult.Status.FAILED, saved.entries());
        }
        return new BatchResult<>(committed.warnings().isEmpty() ? BatchResult.Status.COMPLETED
                : BatchResult.Status.COMMITTED_WITH_WARNING, saved.entries(), committed.warnings());
    }

    private boolean revisionUnchanged(EditorDocument<K> document, List<EditorDocument<K>> targets,
            List<DocumentState> baseline) {
        for (int index = 0; index < targets.size(); index++) {
            if (targets.get(index) == document) {
                return document.state().revision() == baseline.get(index).revision();
            }
        }
        return false;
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

    private synchronized CompletionStage<BatchResult<K>> run(List<EditorDocument<K>> documents,
            Predicate<EditorDocument<K>> stillOpen,
            Function<List<EditorDocument<K>>, CompletionStage<BatchResult<K>>> operation) {
        List<EditorDocument<K>> targets = List.copyOf(documents);
        if (busy) {
            return completed(BatchResult.Status.BUSY, List.of());
        }
        busy = true;
        long token = ++generation;
        CompletableFuture<BatchResult<K>> result = new CompletableFuture<>();
        active = result;
        CompletableFuture.completedFuture(true)
                .thenComposeAsync(ignored -> token == generation ? workspacePrepare.get()
                        : CompletableFuture.completedFuture(false), executor)
                .thenComposeAsync(prepared -> Boolean.TRUE.equals(prepared)
                        ? prepare(targets, 0, token, stillOpen) : CompletableFuture.completedFuture(false), executor)
                .thenComposeAsync(prepared -> executePrepared(targets, stillOpen, operation, token, prepared), executor)
                .whenCompleteAsync((outcome, error) -> finish(token, result, outcome, error), executor)
                .exceptionally(error -> {
                    finish(token, result, null, error);
                    return null;
                });
        return result;
    }

    private synchronized void finish(long token, CompletableFuture<BatchResult<K>> result,
                                     BatchResult<K> outcome, Throwable error) {
        if (token != generation || active != result) {
            return;
        }
        active = null;
        busy = false;
        result.complete(error == null ? outcome : new BatchResult<>(BatchResult.Status.FAILED, List.of()));
    }

    private CompletionStage<BatchResult<K>> executePrepared(List<EditorDocument<K>> targets,
            Predicate<EditorDocument<K>> stillOpen,
            Function<List<EditorDocument<K>>, CompletionStage<BatchResult<K>>> operation,
            long token, Boolean prepared) {
        if (token != generation || !targets.stream().allMatch(stillOpen)) {
            return completed(BatchResult.Status.STALE, List.of());
        }
        if (!Boolean.TRUE.equals(prepared)) {
            return completed(BatchResult.Status.CANCELLED, List.of());
        }
        return operation.apply(targets);
    }

    private CompletionStage<Boolean> prepare(List<EditorDocument<K>> targets, int index, long token,
            Predicate<EditorDocument<K>> stillOpen) {
        if (token != generation) {
            return CompletableFuture.completedFuture(false);
        }
        if (index == targets.size()) {
            return CompletableFuture.completedFuture(true);
        }
        return CompletableFuture.completedFuture(true).thenComposeAsync(ignored ->
                token == generation && stillOpen.test(targets.get(index)) ? targets.get(index).prepare()
                        : CompletableFuture.completedFuture(false), executor).thenComposeAsync(prepared ->
                Boolean.TRUE.equals(prepared) ? prepare(targets, index + 1, token, stillOpen)
                        : CompletableFuture.completedFuture(false), executor);
    }

    private CompletionStage<BatchResult<K>> savePrepared(List<EditorDocument<K>> targets,
            List<BatchResult.Entry<K>> entries, int index, Predicate<EditorDocument<K>> stillOpen,
            BiFunction<EditorDocument<K>, SaveResult<K>, SaveResult<K>> reconcile) {
        if (index == targets.size()) {
            return completed(BatchResult.Status.COMPLETED, entries);
        }
        EditorDocument<K> document = targets.get(index);
        if (!stillOpen.test(document)) {
            return completed(BatchResult.Status.STALE, entries);
        }
        K key = document.key();
        if (!document.state().requiresConfirmation()) {
            entries.add(new BatchResult.Entry<>(key, new SaveResult<>(SaveResult.Status.SKIPPED, null, null)));
            return savePrepared(targets, entries, index + 1, stillOpen, reconcile);
        }
        if (!document.canSave()) {
            entries.add(new BatchResult.Entry<>(key,
                    new SaveResult<>(SaveResult.Status.PERMISSION_DENIED, null, null)));
            return completed(BatchResult.Status.FAILED, entries);
        }
        return DocumentSavePipeline.execute(document, stillOpen, EditorDocument::canSave,
                EditorDocument::save, result -> reconcile.apply(document, result), executor)
                .thenComposeAsync(result -> {
                    if (!stillOpen.test(document)) {
                        entries.add(new BatchResult.Entry<>(key, result));
                        return completed(BatchResult.Status.STALE, entries);
                    }
                    entries.add(new BatchResult.Entry<>(key, result));
                    if (!result.permitsClose()) {
                        return completed(result.status() == SaveResult.Status.CANCELLED
                                ? BatchResult.Status.CANCELLED : BatchResult.Status.FAILED, entries);
                    }
                    return savePrepared(targets, entries, index + 1, stillOpen, reconcile);
                }, executor);
    }

    private CompletionStage<BatchResult<K>> completed(BatchResult.Status status,
            List<BatchResult.Entry<K>> entries) {
        return CompletableFuture.completedFuture(new BatchResult<>(status, entries));
    }
}
