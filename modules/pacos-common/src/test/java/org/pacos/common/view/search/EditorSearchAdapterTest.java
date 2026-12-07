package org.pacos.common.view.search;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.Test;
import org.pacos.base.component.search.FieldMatch;
import org.pacos.base.component.search.SearchField;
import org.pacos.base.component.search.SearchMatch;
import org.pacos.base.component.search.SearchTarget;
import org.pacos.base.component.tab.document.EditorDocument;
import org.pacos.common.view.tab.PacosEditorTabSheet;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class EditorSearchAdapterTest {

    @SuppressWarnings("unchecked")
    private final PacosEditorTabSheet<Integer> sheet = mock(PacosEditorTabSheet.class);
    @SuppressWarnings("unchecked")
    private final EditorDocument<Integer> document = mock(EditorDocument.class);
    private final CompletableFuture<Boolean> selection = new CompletableFuture<>();
    private final AtomicBoolean current = new AtomicBoolean(true);
    private final AtomicBoolean revealed = new AtomicBoolean();
    private final FieldMatch occurrence = new FieldMatch("body", "Body",
            SearchField.Kind.CONTENT, "editor", 0, 4);
    private final SearchMatch<String, Integer> match = new SearchMatch<>(1, "row", List.of(occurrence));
    private final SearchTarget<String, Integer> row = (result, field, query, guard) ->
            CompletableFuture.completedFuture(true);
    private final EditorSearchAdapter<String, Integer, Integer> adapter = new EditorSearchAdapter<>(
            row, sheet, (result, field) -> result.key(), key -> document,
            (doc, field, query, guard) -> {
                revealed.set(guard.getAsBoolean());
                return CompletableFuture.completedFuture(revealed.get());
            }, () -> { }, Runnable::run);

    @Test
    void whenExistingDocumentThenWaitForAcceptedSelectionBeforeReveal() {
        when(sheet.find(1)).thenReturn(Optional.of(document));
        when(sheet.select(1)).thenReturn(selection);
        when(sheet.selectedKey()).thenReturn(1);

        var result = adapter.reveal(match, occurrence, "user", current::get);
        assertFalse(revealed.get());
        selection.complete(true);

        assertTrue(result.toCompletableFuture().join());
        assertTrue(revealed.get());
        verify(sheet, never()).openOrSelect(document);
    }

    @Test
    void whenSelectionRejectedThenDoNotRevealContent() {
        when(sheet.find(1)).thenReturn(Optional.of(document));
        when(sheet.select(1)).thenReturn(selection);

        var result = adapter.reveal(match, occurrence, "user", current::get);
        selection.complete(false);

        assertFalse(result.toCompletableFuture().join());
        assertFalse(revealed.get());
    }

    @Test
    void whenQueryChangesDuringSelectionThenRejectLateReveal() {
        when(sheet.find(1)).thenReturn(Optional.of(document));
        when(sheet.select(1)).thenReturn(selection);
        when(sheet.selectedKey()).thenReturn(1);

        var result = adapter.reveal(match, occurrence, "user", current::get);
        current.set(false);
        selection.complete(true);

        assertFalse(result.toCompletableFuture().join());
        assertFalse(revealed.get());
    }

    @Test
    void whenDocumentNotOpenThenCreateAndActivateIt() {
        when(sheet.find(1)).thenReturn(Optional.empty(), Optional.of(document));
        when(document.key()).thenReturn(1);
        when(sheet.openOrSelect(document)).thenReturn(selection);
        when(sheet.selectedKey()).thenReturn(1);

        var result = adapter.reveal(match, null, "user", current::get);
        selection.complete(true);

        assertTrue(result.toCompletableFuture().join());
        verify(sheet).openOrSelect(document);
    }

    @Test
    void whenOccurrencesBelongToDifferentDocumentsThenResolveSelectedDocument() {
        var second = new FieldMatch("other", "Other", SearchField.Kind.CONTENT, "2", 0, 4);
        var multi = new SearchMatch<>(1, "row", List.of(occurrence, second));
        when(sheet.find(2)).thenReturn(Optional.of(document));
        when(sheet.select(2)).thenReturn(CompletableFuture.completedFuture(true));
        when(sheet.selectedKey()).thenReturn(2);
        var multiAdapter = new EditorSearchAdapter<>(row, sheet,
                (result, field) -> field == second ? 2 : 1, key -> document,
                (doc, field, query, guard) -> CompletableFuture.completedFuture(guard.getAsBoolean()),
                () -> { }, Runnable::run);

        assertTrue(multiAdapter.reveal(multi, second, "user", current::get).toCompletableFuture().join());
        verify(sheet).select(2);
        verify(sheet, never()).select(1);
    }

    @Test
    void whenSheetBusyThenRejectWithoutOpeningDocument() {
        when(sheet.isBusy()).thenReturn(true);

        assertFalse(adapter.reveal(match, occurrence, "user", current::get).toCompletableFuture().join());
        verify(sheet, never()).openOrSelect(document);
    }
    @Test
    void whenRequestAlreadyStaleThenRejectWithoutOpeningDocument() {
        current.set(false);

        assertFalse(adapter.reveal(match, occurrence, "user", current::get).toCompletableFuture().join());
        verify(sheet, never()).openOrSelect(document);
    }

    @Test
    void whenRowOnlyOccurrenceThenDoNotActivateEditor() {
        var rowOccurrence = new FieldMatch("name", "Name", SearchField.Kind.ROW, null, 0, 4);

        assertTrue(adapter.reveal(match, rowOccurrence, "user", current::get).toCompletableFuture().join());
        assertFalse(revealed.get());
        verify(sheet, never()).openOrSelect(document);
    }

    @Test
    void whenCreatedDocumentHasWrongIdentityThenDisposeIt() {
        when(sheet.find(1)).thenReturn(Optional.empty());
        when(document.key()).thenReturn(2);

        assertFalse(adapter.reveal(match, occurrence, "user", current::get).toCompletableFuture().join());
        verify(document).dispose();
        verify(sheet, never()).openOrSelect(document);
    }

    @Test
    void whenSelectedDocumentDiffersThenRejectContentReveal() {
        when(sheet.find(1)).thenReturn(Optional.of(document));
        when(sheet.select(1)).thenReturn(CompletableFuture.completedFuture(true));
        when(sheet.selectedKey()).thenReturn(2);

        assertFalse(adapter.reveal(match, occurrence, "user", current::get).toCompletableFuture().join());
        assertFalse(revealed.get());
    }

}
