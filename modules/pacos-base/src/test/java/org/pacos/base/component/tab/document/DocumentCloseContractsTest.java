package org.pacos.base.component.tab.document;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.pacos.base.component.tab.EditorTabEvent.Origin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DocumentCloseContractsTest {

    @ParameterizedTest
    @EnumSource(BatchResult.Status.class)
    void whenCheckBatchStatusThenOnlyCommittedStatusesPermitClose(BatchResult.Status status) {
        var result = new BatchResult<String>(status, List.of());

        assertEquals(status == BatchResult.Status.COMPLETED
                || status == BatchResult.Status.COMMITTED_WITH_WARNING, result.isCommittedClose());
        assertTrue(result.warnings().isEmpty());
    }

    @Test
    void whenCreateBatchResultThenCaptureOrderedEntriesAndWarnings() {
        var entry = new BatchResult.Entry<>("a", SaveResult.<String>saved());
        var entries = new ArrayList<>(List.of(entry));
        var warnings = new ArrayList<>(List.of("reconciliation"));
        var result = new BatchResult<>(BatchResult.Status.COMMITTED_WITH_WARNING, entries, warnings);

        entries.clear();
        warnings.clear();

        assertEquals(List.of(entry), result.entries());
        assertEquals(List.of("reconciliation"), result.warnings());
        assertThrows(UnsupportedOperationException.class, () -> result.entries().clear());
        assertThrows(UnsupportedOperationException.class, () -> result.warnings().clear());
    }

    @Test
    void whenAcceptOrRejectCloseThenPreserveCommitOutcomeAndWarnings() {
        var warnings = new ArrayList<>(List.of("cleanup"));
        var accepted = CloseCommitResult.accepted(warnings);

        warnings.clear();

        assertTrue(accepted.committed());
        assertEquals(List.of("cleanup"), accepted.warnings());
        assertThrows(UnsupportedOperationException.class, () -> accepted.warnings().clear());
        assertFalse(CloseCommitResult.rejected().committed());
        assertTrue(CloseCommitResult.rejected().warnings().isEmpty());
    }

    @Test
    void whenCreateContextThenCaptureTargetsAndSelectionWithoutMutatingOriginal() {
        var state = new DocumentState(1, true, false, false, false);
        var document = document();
        var target = new CloseContext.Target<>("a", document, state);
        var targets = new ArrayList<>(List.of(target));
        var context = new CloseContext<>(targets, CloseDecision.DISCARD, true);

        targets.clear();
        var selected = context.withSelection("a", "b", Origin.TAB_HEADER);

        assertEquals(List.of(target), context.targets());
        assertEquals(List.of(document), context.documents());
        assertEquals(Origin.PROGRAMMATIC, context.origin());
        assertEquals(new CloseContext<>(List.of(target), CloseDecision.DISCARD, true,
                "a", "b", Origin.TAB_HEADER), selected);
        assertTrue(selected.discardsChanges());
        assertThrows(UnsupportedOperationException.class, () -> context.targets().clear());
    }

    @Test
    void whenDocumentStateOrPermissionChangesThenContextBecomesStale() {
        var state = new DocumentState(1, true, false, false, false);
        var document = document();
        when(document.state()).thenReturn(state);
        when(document.canClose()).thenReturn(true);
        var context = new CloseContext<>(List.of(new CloseContext.Target<>("a", document, state)),
                CloseDecision.SAVE, true);

        assertTrue(context.isCurrent());
        assertFalse(context.discardsChanges());

        when(document.canClose()).thenReturn(false);
        assertFalse(context.isCurrent());

        when(document.canClose()).thenReturn(true);
        when(document.state()).thenReturn(new DocumentState(2, true, false, false, false));
        assertFalse(context.isCurrent());
    }

    @Test
    void whenDiscardDoesNotRequireConfirmationThenDoNotMarkExplicitDiscard() {
        var context = new CloseContext<String>(List.of(), CloseDecision.DISCARD, false);

        assertFalse(context.discardsChanges());
        assertTrue(context.isCurrent());
    }

    @Test
    void whenCreateCancelledOrIncompleteContextThenRejectIt() {
        List<CloseContext.Target<String>> targets = List.of();

        assertThrows(IllegalArgumentException.class, () -> new CloseContext<>(targets, CloseDecision.CANCEL, true));
        assertThrows(NullPointerException.class, () -> new CloseContext<>(targets, null, true));
        assertThrows(NullPointerException.class,
                () -> new CloseContext<>(targets, CloseDecision.SAVE, true, null, null, null));
    }

    @Test
    void whenCreateTargetWithMissingIdentityDocumentOrStateThenRejectIt() {
        var state = new DocumentState(1, false, false, false, false);
        var document = document();

        assertThrows(NullPointerException.class, () -> new CloseContext.Target<>(null, document, state));
        assertThrows(NullPointerException.class, () -> new CloseContext.Target<>("a", null, state));
        assertThrows(NullPointerException.class, () -> new CloseContext.Target<>("a", document, null));
    }

    @SuppressWarnings("unchecked")
    private EditorDocument<String> document() {
        return mock(EditorDocument.class);
    }
}
