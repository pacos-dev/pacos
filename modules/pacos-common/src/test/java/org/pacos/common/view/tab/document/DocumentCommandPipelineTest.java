package org.pacos.common.view.tab.document;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DocumentCommandPipelineTest {

    @Test
    void whenExecuteThenPrepareWorkspaceAndDocumentBeforeCommand() {
        EditorDocument<String> document = document();
        List<String> order = new ArrayList<>();
        when(document.prepare()).thenAnswer(invocation -> {
            order.add("document");
            return CompletableFuture.completedFuture(true);
        });

        var result = DocumentCommandPipeline.execute(document, () -> {
            order.add("workspace");
            return CompletableFuture.completedFuture(true);
        }, value -> true, value -> true, value -> {
            order.add("command");
            return CompletableFuture.completedFuture(SaveResult.saved());
        }, Runnable::run).toCompletableFuture().join();

        assertEquals(SaveResult.Status.SAVED, result.status());
        assertEquals(List.of("workspace", "document", "command"), order);
    }

    @Test
    void whenWorkspaceRejectsThenSkipDocumentAndCommand() {
        EditorDocument<String> document = document();

        var result = DocumentCommandPipeline.execute(document, () -> CompletableFuture.completedFuture(false),
                value -> true, value -> true, EditorDocument::saveAs, Runnable::run).toCompletableFuture().join();

        assertEquals(SaveResult.Status.CANCELLED, result.status());
        verify(document, never()).prepare();
        verify(document, never()).saveAs();
    }

    @Test
    void whenPermissionChangesDuringPreparationThenRejectCommand() {
        EditorDocument<String> document = document();
        when(document.prepare()).thenReturn(CompletableFuture.completedFuture(true));

        var result = DocumentCommandPipeline.execute(document, () -> CompletableFuture.completedFuture(true),
                value -> true, value -> false, EditorDocument::saveAs, Runnable::run).toCompletableFuture().join();

        assertEquals(SaveResult.Status.PERMISSION_DENIED, result.status());
        verify(document, never()).saveAs();
    }

    @SuppressWarnings("unchecked")
    private EditorDocument<String> document() {
        return mock(EditorDocument.class);
    }
}
