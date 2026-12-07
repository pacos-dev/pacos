package org.pacos.common.view.tab;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.Test;
import org.pacos.base.component.tab.document.EditorDocument;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class EditorTabSelectionTest {

    @Test
    void whenSelectionRequestedThenPrepareBeforeDomainCommit() {
        EditorDocument<String> document = document();
        List<String> order = new ArrayList<>();
        when(document.prepare()).thenAnswer(invocation -> {
            order.add("document");
            return CompletableFuture.completedFuture(true);
        });

        boolean result = EditorTabSelection.execute(document, "a", "b", (previous, next) -> {
            order.add(previous + next);
            return CompletableFuture.completedFuture(true);
        }, () -> {
            order.add("workspace");
            return CompletableFuture.completedFuture(true);
        }, () -> true, Runnable::run).toCompletableFuture().join();

        assertTrue(result);
        assertEquals(List.of("workspace", "document", "ab"), order);
    }

    @Test
    void whenDomainRejectsSelectionThenReturnFalse() {
        boolean result = EditorTabSelection.execute(null, null, "b",
                (previous, next) -> CompletableFuture.completedFuture(false),
                () -> CompletableFuture.completedFuture(true), () -> true,
                Runnable::run).toCompletableFuture().join();

        assertFalse(result);
    }

    @Test
    void whenWorkspaceBecomesInvalidThenDoNotCommitSelection() {
        AtomicBoolean valid = new AtomicBoolean(true);
        AtomicBoolean committed = new AtomicBoolean();
        CompletableFuture<Boolean> pending = new CompletableFuture<>();

        var result = EditorTabSelection.execute(null, "a", "b", (previous, next) -> {
            committed.set(true);
            return CompletableFuture.completedFuture(true);
        }, () -> pending, valid::get, Runnable::run).toCompletableFuture();

        valid.set(false);
        pending.complete(true);

        assertFalse(result.join());
        assertFalse(committed.get());
    }

    @SuppressWarnings("unchecked")
    private EditorDocument<String> document() {
        return mock(EditorDocument.class);
    }
}
