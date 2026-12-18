package org.pacos.common.view.tab;

import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.tabs.TabSheet;
import com.vaadin.flow.server.VaadinSession;
import com.vaadin.flow.shared.Registration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.pacos.base.component.tab.EditorTabEvent;
import org.pacos.base.component.tab.EditorTabSnapshot;
import org.pacos.base.component.tab.EditorWorkspaceState;
import org.pacos.base.component.tab.TabSheetStateKey;
import org.pacos.base.component.tab.TabSheetStateSnapshot;
import org.pacos.base.component.tab.TabSheetStateStore;
import org.pacos.base.component.tab.document.BatchResult;
import org.pacos.base.component.tab.document.CloseContext;
import org.pacos.base.component.tab.document.CloseDecision;
import org.pacos.base.component.tab.document.DocumentState;
import org.pacos.base.component.tab.document.EditorDocument;
import org.pacos.base.component.tab.document.SaveResult;
import org.pacos.base.event.UISystem;
import org.pacos.base.session.UserDTO;
import org.pacos.base.session.UserSession;
import org.pacos.base.utils.ObjectMapperUtils;
import org.pacos.common.view.action.ComponentAction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class PacosEditorTabSheetTest {

    @Test
    void whenRestoreExecutorRejectsThenReleaseTransition() {
        PacosEditorTabSheet<String> sheet = new PacosEditorTabSheet<>(command -> {
            throw new RejectedExecutionException();
        }, documents -> CompletableFuture.completedFuture(CloseDecision.DISCARD));

        var operation = sheet.restore(new EditorTabSnapshot<>(List.of("one"), "one"),
                key -> Optional.of(document(key, false))).toCompletableFuture();

        assertTrue(operation.isCompletedExceptionally());
        assertFalse(sheet.isBusy());
        assertTrue(sheet.keys().isEmpty());
    }

    @Test
    void whenSelectionExecutorRejectsThenReleaseTransition() {
        AtomicBoolean reject = new AtomicBoolean();
        PacosEditorTabSheet<String> sheet = new PacosEditorTabSheet<>(command -> {
            if (reject.get()) {
                throw new RejectedExecutionException();
            }
            command.run();
        }, documents -> CompletableFuture.completedFuture(CloseDecision.DISCARD));
        sheet.openOrSelect(document("one", false)).toCompletableFuture().join();
        sheet.openOrSelect(document("two", false)).toCompletableFuture().join();
        reject.set(true);

        var operation = sheet.select("one").toCompletableFuture();

        assertTrue(operation.isCompletedExceptionally());
        assertFalse(sheet.isBusy());
        assertEquals("two", sheet.selectedKey());
    }

    @Test
    void whenAdmissionExecutorRejectsThenReleaseTransition() {
        PacosEditorTabSheet<String> sheet = new PacosEditorTabSheet<>(command -> {
            throw new RejectedExecutionException();
        }, documents -> CompletableFuture.completedFuture(CloseDecision.DISCARD));

        var operation = sheet.openOrSelect(document("one", false)).toCompletableFuture();

        assertFalse(operation.join());
        assertFalse(sheet.isBusy());
        assertTrue(sheet.keys().isEmpty());
    }

    @Test
    void whenOpenSameKeyThenReuseRegisteredDocument() {
        PacosEditorTabSheet<String> sheet = sheet();
        EditorDocument<String> first = document("one", false);
        EditorDocument<String> duplicate = document("one", false);

        sheet.openOrSelect(first).toCompletableFuture().join();
        sheet.openOrSelect(duplicate).toCompletableFuture().join();

        assertEquals(List.of("one"), sheet.keys());
        assertSame(first, sheet.find("one").orElseThrow());
        assertEquals("one", sheet.selectedKey());
    }

    @Test
    void whenRestoreMissingDocumentThenPreserveAvailableOrderAndSelection() {
        PacosEditorTabSheet<String> sheet = sheet();
        EditorDocument<String> first = document("one", false);
        EditorDocument<String> last = document("three", false);

        sheet.restore(new EditorTabSnapshot<>(List.of("one", "missing", "three"), "one"),
                key -> switch (key) {
                    case "one" -> Optional.of(first);
                    case "three" -> Optional.of(last);
                    default -> Optional.empty();
                }).toCompletableFuture().join();

        assertEquals(List.of("one", "three"), sheet.keys());
        assertEquals("one", sheet.selectedKey());
    }

    @Test
    void whenCloseDirtyDocumentIsCancelledThenKeepTab() {
        PacosEditorTabSheet<String> sheet = sheet();
        sheet.openOrSelect(document("one", true)).toCompletableFuture().join();

        var result = sheet.closeAll().toCompletableFuture().join();

        assertEquals(BatchResult.Status.CANCELLED, result.status());
        assertEquals(List.of("one"), sheet.keys());
    }

    @Test
    void whenCloseCommitFailsThenKeepAllTabs() {
        PacosEditorTabSheet<String> sheet = sheet();
        sheet.openOrSelect(document("one", false)).toCompletableFuture().join();
        sheet.openOrSelect(document("two", false)).toCompletableFuture().join();
        sheet.setCloseCommit(documents -> CompletableFuture.completedFuture(false));

        var result = sheet.closeAll().toCompletableFuture().join();

        assertEquals(BatchResult.Status.FAILED, result.status());
        assertEquals(List.of("one", "two"), sheet.keys());
    }

    @Test
    void whenCloseLeftOfInactiveTabThenPreserveSelectedDocument() {
        PacosEditorTabSheet<String> sheet = sheet();
        sheet.openOrSelect(document("one", false)).toCompletableFuture().join();
        sheet.openOrSelect(document("two", false)).toCompletableFuture().join();
        sheet.openOrSelect(document("three", false)).toCompletableFuture().join();

        var result = sheet.closeLeft("two").toCompletableFuture().join();

        assertEquals(BatchResult.Status.COMPLETED, result.status());
        assertEquals(List.of("two", "three"), sheet.keys());
        assertEquals("three", sheet.selectedKey());
    }

    @Test
    void whenSaveFromShortcutThenPublishShortcutOrigin() {
        PacosEditorTabSheet<String> sheet = sheet();
        List<EditorTabEvent<String>> events = new ArrayList<>();
        sheet.addEditorListener(events::add);
        sheet.openOrSelect(document("one", false)).toCompletableFuture().join();

        sheet.save("one", EditorTabEvent.Origin.SHORTCUT).toCompletableFuture().join();

        assertEquals(EditorTabEvent.Kind.BATCH_COMPLETED, events.getLast().kind());
        assertEquals(EditorTabEvent.Origin.SHORTCUT, events.getLast().origin());
    }

    @Test
    void whenDisposeThenReleaseDocumentAndRejectNewOpen() {
        PacosEditorTabSheet<String> sheet = sheet();
        EditorDocument<String> first = document("one", false);
        sheet.openOrSelect(first).toCompletableFuture().join();

        sheet.dispose();

        verify(first).dispose();
        assertTrue(sheet.keys().isEmpty());
        assertFalse(sheet.openOrSelect(document("two", false)).toCompletableFuture().join());
    }

    @Test
    void whenViewerIsSelectedThenHideSaveActions() {
        PacosEditorTabSheet<String> sheet = sheet();
        EditorDocument<String> viewer = document("viewer", false);
        when(viewer.supportsSave()).thenReturn(false);
        when(viewer.canSave()).thenReturn(false);
        sheet.openOrSelect(viewer).toCompletableFuture().join();

        assertFalse(sheet.suffixActions().actions().stream()
                .filter(action -> action.id().startsWith("save"))
                .anyMatch(action -> action.visible().getAsBoolean()));
    }

    @Test
    void whenLastTabClosesThenOpenConfiguredDefault() {
        PacosEditorTabSheet<String> sheet = sheet();
        sheet.openOrSelect(document("one", false)).toCompletableFuture().join();
        sheet.setEmptyDocumentFactory(() -> document("root", false));

        sheet.closeAll().toCompletableFuture().join();

        assertEquals(List.of("root"), sheet.keys());
        assertEquals("root", sheet.selectedKey());
    }

    @Test
    void whenWorkspaceClosesThenDoNotReopenDefaultDocument() {
        PacosEditorTabSheet<String> sheet = sheet();
        sheet.openOrSelect(document("one", false)).toCompletableFuture().join();
        sheet.setEmptyDocumentFactory(() -> document("root", false));

        var result = sheet.requestWorkspaceClose().toCompletableFuture().join();

        assertEquals(BatchResult.Status.COMPLETED, result.status());
        assertTrue(sheet.keys().isEmpty());
    }

    @Test
    void whenSaveAndCloseHasReplacementCollisionThenKeepBothTabs() {
        PacosEditorTabSheet<String> sheet = new PacosEditorTabSheet<>(Runnable::run,
                documents -> CompletableFuture.completedFuture(CloseDecision.SAVE));
        EditorDocument<String> first = document("one", true);
        when(first.save()).thenReturn(CompletableFuture.completedFuture(
                new SaveResult<>(SaveResult.Status.SAVED, null, "two")));
        sheet.openOrSelect(first).toCompletableFuture().join();
        sheet.openOrSelect(document("two", false)).toCompletableFuture().join();

        var result = sheet.closeAll().toCompletableFuture().join();

        assertEquals(BatchResult.Status.FAILED, result.status());
        assertEquals(SaveResult.Status.COMMITTED_WITH_WARNING, result.entries().getFirst().result().status());
        assertEquals(List.of("one", "two"), sheet.keys());
    }

    @Test
    void whenPreOpenRejectsThenDoNotRegisterDocument() {
        PacosEditorTabSheet<String> sheet = sheet();
        EditorDocument<String> document = document("one", false);
        when(document.preOpen()).thenReturn(CompletableFuture.completedFuture(false));

        assertFalse(sheet.openOrSelect(document).toCompletableFuture().join());
        assertTrue(sheet.keys().isEmpty());
        verify(document).dispose();
    }

    @Test
    void whenOpenAndCloseThenInvokeLifecycleHooks() {
        PacosEditorTabSheet<String> sheet = sheet();
        EditorDocument<String> document = document("one", false);

        sheet.openOrSelect(document).toCompletableFuture().join();
        sheet.close("one").toCompletableFuture().join();

        var order = inOrder(document);
        order.verify(document).preOpen();
        order.verify(document).postOpen();
        order.verify(document).preClose();
        order.verify(document).postClose();
        order.verify(document).dispose();
    }

    @Test
    void whenPostCloseFailsThenReportCommittedWarningAndDispose() {
        PacosEditorTabSheet<String> sheet = sheet();
        EditorDocument<String> document = document("one", false);
        doThrow(new IllegalStateException("Cleanup failed")).when(document).postClose();
        sheet.openOrSelect(document).toCompletableFuture().join();

        var result = sheet.close("one").toCompletableFuture().join();

        assertEquals(BatchResult.Status.COMMITTED_WITH_WARNING, result.status());
        assertEquals(List.of("Cleanup failed"), result.warnings());
        assertTrue(sheet.keys().isEmpty());
        verify(document).dispose();
    }

    @Test
    void whenRevisionChangesDuringCloseCommitThenKeepDocumentAndReportWarning() {
        PacosEditorTabSheet<String> sheet = sheet();
        EditorDocument<String> document = document("one", false);
        CompletableFuture<Boolean> pending = new CompletableFuture<>();
        sheet.openOrSelect(document).toCompletableFuture().join();
        sheet.setCloseContextCommit(context -> pending);

        var operation = sheet.close("one");
        when(document.state()).thenReturn(new DocumentState(1, true, false, false, false));
        pending.complete(true);

        assertEquals(BatchResult.Status.COMMITTED_WITH_WARNING, operation.toCompletableFuture().join().status());
        assertEquals(List.of("one"), sheet.keys());
    }

    @Test
    void whenProgrammaticallyOpeningOrSelectingThenPreserveFocus() {
        var sheet = sheet();
        var first = document("one", false);
        var second = document("two", false);
        sheet.openOrSelect(first).toCompletableFuture().join();
        sheet.openOrSelect(second).toCompletableFuture().join();

        sheet.select("one").toCompletableFuture().join();
        sheet.save("one").toCompletableFuture().join();

        verify(first, never()).focusContent();
        verify(second, never()).focusContent();
    }

    @Test
    void whenHeaderSelectionCommitsThenFocusSelectedDocument() {
        var sheet = sheet();
        var first = document("one", false);
        var second = document("two", false);
        sheet.openOrSelect(first).toCompletableFuture().join();
        sheet.openOrSelect(second).toCompletableFuture().join();

        sheet.select("one", EditorTabEvent.Origin.TAB_HEADER).toCompletableFuture().join();

        verify(first).focusContent();
        verify(second, never()).focusContent();
    }

    @Test
    void whenActiveHeaderClickedThenFocusContentWithoutChangingSelection() {
        var sheet = sheet();
        var first = document("one", false);
        sheet.openOrSelect(first).toCompletableFuture().join();

        sheet.focusSelectedHeader("one");

        verify(first).focusContent();
        assertEquals("one", sheet.selectedKey());
    }

    @Test
    void whenHeaderSelectionRejectedThenPreserveFocus() {
        var sheet = sheet();
        var first = document("one", false);
        var second = document("two", false);
        sheet.openOrSelect(first).toCompletableFuture().join();
        sheet.openOrSelect(second).toCompletableFuture().join();
        sheet.setSelectionCommit((previous, next) -> CompletableFuture.completedFuture(false));

        assertFalse(sheet.select("one", EditorTabEvent.Origin.TAB_HEADER).toCompletableFuture().join());
        sheet.focusSelectedHeader("one");

        verify(first, never()).focusContent();
        verify(second, never()).focusContent();
        assertEquals("two", sheet.selectedKey());
    }

    @Test
    void whenActiveTabClosesThenDoNotStealFocus() {
        var sheet = sheet();
        var first = document("one", false);
        var second = document("two", false);
        sheet.openOrSelect(first).toCompletableFuture().join();
        sheet.openOrSelect(second).toCompletableFuture().join();

        sheet.close("two").toCompletableFuture().join();

        assertEquals("one", sheet.selectedKey());
        verify(first, never()).focusContent();
        verify(second, never()).focusContent();
    }

    @Test
    void whenFirstSelectionRejectedThenNativeSheetHasNoSelectedTab() {
        var sheet = sheet();
        sheet.setWorkspacePrepare(() -> CompletableFuture.completedFuture(false));

        assertFalse(sheet.openOrSelect(document("one", false)).toCompletableFuture().join());

        assertEquals(List.of("one"), sheet.keys());
        assertNull(sheet.selectedKey());
        assertNull(nativeSheet(sheet).getSelectedTab());
        assertEquals(-1, nativeSheet(sheet).getSelectedIndex());

        sheet.setWorkspacePrepare(() -> CompletableFuture.completedFuture(true));
        assertTrue(sheet.select("one").toCompletableFuture().join());
        assertSame(nativeSheet(sheet).getTabAt(0), nativeSheet(sheet).getSelectedTab());
    }

    @Test
    void whenFirstSelectionCommitRejectedThenNativeSheetHasNoSelectedTab() {
        var sheet = sheet();
        sheet.setSelectionCommit((previous, next) -> CompletableFuture.completedFuture(false));

        assertFalse(sheet.openOrSelect(document("one", false)).toCompletableFuture().join());

        assertNull(sheet.selectedKey());
        assertNull(nativeSheet(sheet).getSelectedTab());
    }

    @Test
    void whenCommittedRemovalArrivesDuringSelectionThenReconcileAfterCompletion() {
        var sheet = sheet();
        var first = document("one", false);
        var second = document("two", false);
        sheet.openOrSelect(first).toCompletableFuture().join();
        sheet.openOrSelect(second).toCompletableFuture().join();
        var pending = new CompletableFuture<Boolean>();
        sheet.setSelectionCommit((previous, next) -> pending);

        var selection = sheet.select("one");
        assertTrue(sheet.removeCommittedDocument("one"));
        assertTrue(sheet.find("one").isPresent());
        pending.complete(true);

        assertFalse(selection.toCompletableFuture().join());
        assertEquals(List.of("two"), sheet.keys());
        assertEquals("two", sheet.selectedKey());
        verify(first).dispose();
    }

    @Test
    void whenCommittedRemovalArrivesDuringSaveThenReconcileAfterCompletion() {
        var sheet = sheet();
        var first = document("one", true);
        var pending = new CompletableFuture<SaveResult<String>>();
        when(first.save()).thenReturn(pending);
        sheet.openOrSelect(first).toCompletableFuture().join();
        var operation = sheet.saveAll();

        assertTrue(sheet.removeCommittedDocument("one"));
        assertTrue(sheet.find("one").isPresent());
        pending.complete(SaveResult.saved());
        operation.toCompletableFuture().join();

        assertTrue(sheet.keys().isEmpty());
        assertNull(sheet.selectedKey());
        assertNull(nativeSheet(sheet).getSelectedTab());
        verify(first).dispose();
    }

    @Test
    void whenCommittedRemovalArrivesDuringCancelledCloseThenRemoveOnlyDeletedDocument() {
        var confirmation = new CompletableFuture<CloseDecision>();
        var sheet = new PacosEditorTabSheet<String>(Runnable::run, documents -> confirmation);
        var first = document("one", true);
        var second = document("two", false);
        sheet.openOrSelect(first).toCompletableFuture().join();
        sheet.openOrSelect(second).toCompletableFuture().join();
        var operation = sheet.closeAll();

        assertTrue(sheet.removeCommittedDocument("one"));
        assertTrue(sheet.removeCommittedDocument("one"));
        confirmation.complete(CloseDecision.CANCEL);
        operation.toCompletableFuture().join();

        assertEquals(List.of("two"), sheet.keys());
        assertEquals("two", sheet.selectedKey());
        verify(first).dispose();
        verify(second, never()).dispose();
    }

    @Test
    void whenNeighborDeletedDuringCloseThenDomainAndViewSelectSurvivingDocument() {
        var confirmation = new CompletableFuture<CloseDecision>();
        var sheet = new PacosEditorTabSheet<String>(Runnable::run, documents -> confirmation);
        var first = document("one", true);
        sheet.openOrSelect(first).toCompletableFuture().join();
        sheet.openOrSelect(document("two", false)).toCompletableFuture().join();
        sheet.openOrSelect(document("three", false)).toCompletableFuture().join();
        sheet.select("one").toCompletableFuture().join();
        var context = new AtomicReference<CloseContext<String>>();
        var selections = new ArrayList<String>();
        sheet.addEditorListener(event -> {
            if (event.kind() == EditorTabEvent.Kind.SELECTION_CHANGED) {
                selections.add(event.key());
            }
        });
        sheet.setCloseContextCommit(request -> {
            context.set(request);
            return CompletableFuture.completedFuture(true);
        });

        var operation = sheet.close("one");
        assertTrue(sheet.removeCommittedDocument("two"));
        confirmation.complete(CloseDecision.DISCARD);

        assertEquals(BatchResult.Status.COMPLETED, operation.toCompletableFuture().join().status());
        assertEquals("one", context.get().previousSelection());
        assertEquals("three", context.get().nextSelection());
        assertEquals("three", sheet.selectedKey());
        assertEquals(List.of("three"), selections);
        assertEquals(List.of("three"), sheet.keys());
    }

    @Test
    void whenAllFallbackDocumentsDeletedDuringCloseThenDomainAndViewHaveNoSelection() {
        var confirmation = new CompletableFuture<CloseDecision>();
        var sheet = new PacosEditorTabSheet<String>(Runnable::run, documents -> confirmation);
        sheet.openOrSelect(document("one", true)).toCompletableFuture().join();
        sheet.openOrSelect(document("two", false)).toCompletableFuture().join();
        sheet.select("one").toCompletableFuture().join();
        var context = new AtomicReference<CloseContext<String>>();
        sheet.setCloseContextCommit(request -> {
            context.set(request);
            return CompletableFuture.completedFuture(true);
        });

        var operation = sheet.close("one");
        assertTrue(sheet.removeCommittedDocument("two"));
        confirmation.complete(CloseDecision.DISCARD);

        assertEquals(BatchResult.Status.COMPLETED, operation.toCompletableFuture().join().status());
        assertNull(context.get().nextSelection());
        assertNull(sheet.selectedKey());
        assertNull(nativeSheet(sheet).getSelectedTab());
        assertTrue(sheet.keys().isEmpty());
    }

    @Test
    void whenFallbackDeletedDuringCloseCommitThenReportCommittedSelectionWarning() {
        var sheet = sheet();
        var first = document("one", false);
        var second = document("two", false);
        sheet.openOrSelect(first).toCompletableFuture().join();
        sheet.openOrSelect(second).toCompletableFuture().join();
        sheet.openOrSelect(document("three", false)).toCompletableFuture().join();
        sheet.select("one").toCompletableFuture().join();
        var pending = new CompletableFuture<Boolean>();
        var requests = new ArrayList<CloseContext<String>>();
        var outcomes = new ArrayList<BatchResult<String>>();
        sheet.setCloseContextCommit(request -> {
            requests.add(request);
            return pending;
        });
        sheet.addEditorListener(event -> {
            if (event.kind() == EditorTabEvent.Kind.BATCH_COMPLETED) {
                outcomes.add(event.outcome());
            }
        });

        var operation = sheet.close("one");
        assertEquals("two", requests.getFirst().nextSelection());
        assertTrue(sheet.removeCommittedDocument("two"));
        pending.complete(true);

        var result = operation.toCompletableFuture().join();
        assertEquals(BatchResult.Status.COMMITTED_WITH_WARNING, result.status());
        assertEquals(List.of("Selection changed during close commit; domain selection reconciliation required"),
                result.warnings());
        assertEquals(List.of(result), outcomes);
        assertEquals(1, requests.size());
        assertEquals("three", sheet.selectedKey());
        assertEquals(List.of("three"), sheet.keys());
        verify(first).dispose();
        verify(second).dispose();
    }

    @Test
    void whenLastFallbackDeletedDuringCloseCommitThenReportCommittedSelectionWarning() {
        var sheet = sheet();
        sheet.openOrSelect(document("one", false)).toCompletableFuture().join();
        sheet.openOrSelect(document("two", false)).toCompletableFuture().join();
        sheet.select("one").toCompletableFuture().join();
        var pending = new CompletableFuture<Boolean>();
        sheet.setCloseContextCommit(context -> pending);

        var operation = sheet.close("one");
        assertTrue(sheet.removeCommittedDocument("two"));
        pending.complete(true);

        assertEquals(BatchResult.Status.COMMITTED_WITH_WARNING, operation.toCompletableFuture().join().status());
        assertNull(sheet.selectedKey());
        assertTrue(sheet.keys().isEmpty());
    }

    @Test
    void whenUnrelatedDocumentDeletedDuringCloseCommitThenCompleteWithoutSelectionWarning() {
        var sheet = sheet();
        sheet.openOrSelect(document("one", false)).toCompletableFuture().join();
        sheet.openOrSelect(document("two", false)).toCompletableFuture().join();
        sheet.openOrSelect(document("three", false)).toCompletableFuture().join();
        sheet.select("one").toCompletableFuture().join();
        var pending = new CompletableFuture<Boolean>();
        sheet.setCloseContextCommit(context -> pending);

        var operation = sheet.close("one");
        assertTrue(sheet.removeCommittedDocument("three"));
        pending.complete(true);

        var result = operation.toCompletableFuture().join();
        assertEquals(BatchResult.Status.COMPLETED, result.status());
        assertTrue(result.warnings().isEmpty());
        assertEquals("two", sheet.selectedKey());
        assertEquals(List.of("two"), sheet.keys());
    }

    @Test
    void whenWorkspaceDocumentsChangeThenPublishDistinctAggregateSnapshots() {
        var sheet = sheet();
        var snapshots = new ArrayList<EditorWorkspaceState<String>>();
        var registration = sheet.addWorkspaceStateListener(snapshots::add);
        sheet.openOrSelect(document("one", true)).toCompletableFuture().join();
        sheet.openOrSelect(document("two", true)).toCompletableFuture().join();
        sheet.select("one").toCompletableFuture().join();
        sheet.removeCommittedDocument("one");
        sheet.removeCommittedDocument("two");

        assertEquals(List.of(
                new EditorWorkspaceState<String>(List.of()),
                new EditorWorkspaceState<>(List.of("one")),
                new EditorWorkspaceState<>(List.of("one", "two")),
                new EditorWorkspaceState<>(List.of("two")),
                new EditorWorkspaceState<String>(List.of())), snapshots);
        registration.remove();
        sheet.openOrSelect(document("three", true)).toCompletableFuture().join();
        assertEquals(5, snapshots.size());
        assertTrue(sheet.workspaceState().hasUnsavedChanges());
    }

    @Test
    void whenOwnerDiscardsWorkspaceThenSkipLocalConfirmationAndDefaultReopen() {
        var sheet = sheet();
        var document = document("one", true);
        sheet.openOrSelect(document).toCompletableFuture().join();
        sheet.setEmptyDocumentFactory(() -> document("default", false));

        var result = sheet.requestWorkspaceClose(CloseDecision.DISCARD).toCompletableFuture().join();

        assertEquals(BatchResult.Status.COMPLETED, result.status());
        assertTrue(sheet.keys().isEmpty());
        verify(document, never()).save();
        verify(document).dispose();
    }

    @Test
    void whenOwnerCancelsWorkspaceCloseThenPreserveDocuments() {
        var sheet = sheet();
        var document = document("one", true);
        sheet.openOrSelect(document).toCompletableFuture().join();

        var result = sheet.requestWorkspaceClose(CloseDecision.CANCEL).toCompletableFuture().join();

        assertEquals(BatchResult.Status.CANCELLED, result.status());
        assertEquals(List.of("one"), sheet.keys());
        verify(document, never()).save();
        verify(document, never()).dispose();
    }

    @Test
    void whenOwnerSaveFailsThenKeepWorkspaceOpen() {
        var sheet = sheet();
        var document = document("one", true);
        when(document.save()).thenReturn(CompletableFuture.completedFuture(
                new SaveResult<>(SaveResult.Status.FAILED, null, null)));
        sheet.openOrSelect(document).toCompletableFuture().join();

        var result = sheet.requestWorkspaceClose(CloseDecision.SAVE).toCompletableFuture().join();

        assertEquals(BatchResult.Status.FAILED, result.status());
        assertEquals(List.of("one"), sheet.keys());
        verify(document).save();
        verify(document, never()).dispose();
    }

    @Test
    void whenContextMenuFactoryFailsThenReleaseDocumentAndRegistration() {
        var sheet = sheet();
        var document = document("one", false);
        var registration = mock(Registration.class);
        when(document.addChangeListener(any())).thenReturn(registration);
        sheet.setContextActions(ignored -> {
            throw new IllegalStateException("Menu failed");
        });

        assertFalse(sheet.openOrSelect(document).toCompletableFuture().join());

        assertTrue(sheet.keys().isEmpty());
        assertFalse(sheet.isBusy());
        verify(registration).remove();
        verify(document).dispose();
        verify(document, never()).postOpen();
    }

    @Test
    void whenRestoreResolverFailsThenSelectAlreadyRestoredDocument() {
        var sheet = sheet();
        var document = document("one", false);

        var restored = sheet.restore(new EditorTabSnapshot<>(List.of("one", "two"), "two"),
                key -> {
                    if ("one".equals(key)) {
                        return Optional.of(document);
                    }
                    throw new IllegalStateException("Resolver failed");
                }).toCompletableFuture().join();

        assertFalse(restored);
        assertEquals(List.of("one"), sheet.keys());
        assertEquals("one", sheet.selectedKey());
        assertFalse(sheet.isBusy());
    }

    @Test
    void whenRestoreResolverReturnsWrongIdentityThenDisposeUnregisteredDocument() {
        var sheet = sheet();
        var document = document("other", false);

        assertTrue(sheet.restore(new EditorTabSnapshot<>(List.of("one"), "one"),
                key -> Optional.of(document)).toCompletableFuture().join());

        assertTrue(sheet.keys().isEmpty());
        verify(document).dispose();
    }

    @Test
    void whenDisposeDuringRestoreThenDoNotResolveRemainingDocuments() {
        var sheet = sheet();
        var document = document("one", false);
        var pending = new CompletableFuture<Boolean>();
        when(document.preOpen()).thenReturn(pending);
        var resolved = new ArrayList<String>();

        var restored = sheet.restore(new EditorTabSnapshot<>(List.of("one", "two"), "one"), key -> {
            resolved.add(key);
            return Optional.of(document);
        });
        sheet.dispose();
        pending.complete(true);

        assertFalse(restored.toCompletableFuture().join());
        assertEquals(List.of("one"), resolved);
        verify(document).dispose();
    }

    @Test
    void whenReplaceDirtyDocumentKeyThenPublishNewWorkspaceIdentity() {
        var sheet = sheet();
        sheet.openOrSelect(document("one", true)).toCompletableFuture().join();
        var snapshots = new ArrayList<EditorWorkspaceState<String>>();
        sheet.addWorkspaceStateListener(snapshots::add);

        assertTrue(sheet.replaceKey("one", "two"));

        assertEquals(List.of(new EditorWorkspaceState<>(List.of("one")),
                new EditorWorkspaceState<>(List.of("two"))), snapshots);
    }

    @Test
    void whenReorderAcceptedThenPreserveDocumentsAndSelection() {
        var sheet = sheet();
        var first = document("one", false);
        var second = document("two", false);
        sheet.openOrSelect(first).toCompletableFuture().join();
        sheet.openOrSelect(second).toCompletableFuture().join();
        var order = new AtomicReference<List<String>>();
        sheet.setOrderCommit(keys -> {
            order.set(keys);
            return CompletableFuture.completedFuture(true);
        });

        assertTrue(sheet.reorder("one", "two").toCompletableFuture().join());
        assertEquals(List.of("two", "one"), order.get());
        assertEquals(order.get(), sheet.keys());
        assertEquals("two", sheet.selectedKey());
        assertSame(first, sheet.find("one").orElseThrow());
    }

    @Test
    void whenReorderRejectedThenPreserveOriginalOrder() {
        var sheet = sheet();
        sheet.openOrSelect(document("one", false)).toCompletableFuture().join();
        sheet.openOrSelect(document("two", false)).toCompletableFuture().join();
        sheet.setOrderCommit(keys -> CompletableFuture.completedFuture(false));

        assertFalse(sheet.reorder("one", "two").toCompletableFuture().join());
        assertEquals(List.of("one", "two"), sheet.keys());
        assertFalse(sheet.isBusy());
    }

    @Test
    void whenReorderFailsThenReleaseBusyState() {
        var sheet = sheet();
        sheet.openOrSelect(document("one", false)).toCompletableFuture().join();
        sheet.openOrSelect(document("two", false)).toCompletableFuture().join();
        sheet.setOrderCommit(keys -> CompletableFuture.failedFuture(new IllegalStateException()));

        assertFalse(sheet.reorder("one", "two").toCompletableFuture().join());
        assertEquals(List.of("one", "two"), sheet.keys());
        assertFalse(sheet.isBusy());
    }

    @Test
    void whenReorderHasMissingOrIdenticalKeysThenReject() {
        var sheet = sheet();
        sheet.openOrSelect(document("one", false)).toCompletableFuture().join();

        assertFalse(sheet.reorder("one", "one").toCompletableFuture().join());
        assertFalse(sheet.reorder("missing", "one").toCompletableFuture().join());
        assertFalse(sheet.reorder("one", "missing").toCompletableFuture().join());
    }

    @Test
    void whenDocumentActionsTargetMissingDocumentThenCancel() {
        var sheet = sheet();
        assertEquals(SaveResult.Status.CANCELLED, sheet.rename("missing").toCompletableFuture().join().status());
        assertEquals(SaveResult.Status.CANCELLED, sheet.saveAs("missing").toCompletableFuture().join().status());
    }

    @Test
    void whenDocumentActionsDeniedThenDoNotInvokeCommands() {
        var sheet = sheet();
        var document = document("one", false);
        sheet.openOrSelect(document).toCompletableFuture().join();

        assertEquals(SaveResult.Status.PERMISSION_DENIED, sheet.rename("one").toCompletableFuture().join().status());
        assertEquals(SaveResult.Status.PERMISSION_DENIED, sheet.saveAs("one").toCompletableFuture().join().status());
        verify(document, never()).rename();
        verify(document, never()).saveAs();
    }

    @Test
    void whenRenameReturnsNewIdentityThenRetainDocumentUnderNewKey() {
        var sheet = sheet();
        var document = document("one", false);
        when(document.canRename()).thenReturn(true);
        when(document.rename()).thenReturn(CompletableFuture.completedFuture(
                new SaveResult<>(SaveResult.Status.SAVED, null, "two")));
        sheet.openOrSelect(document).toCompletableFuture().join();

        assertTrue(sheet.rename("one").toCompletableFuture().join().committed());
        assertEquals(List.of("two"), sheet.keys());
        assertSame(document, sheet.find("two").orElseThrow());
    }

    @Test
    void whenReplaceIdentityCollidesThenPreserveBothDocuments() {
        var sheet = sheet();
        sheet.openOrSelect(document("one", false)).toCompletableFuture().join();
        sheet.openOrSelect(document("two", false)).toCompletableFuture().join();

        assertFalse(sheet.replaceKey("one", "two"));
        assertTrue(sheet.replaceKey("one", "one"));
        assertFalse(sheet.replaceKey("missing", "missing"));
        assertEquals(List.of("one", "two"), sheet.keys());
    }

    @Test
    void whenSelectUnknownOrNullKeyInNonemptyWorkspaceThenReject() {
        var sheet = sheet();
        sheet.openOrSelect(document("one", false)).toCompletableFuture().join();

        assertFalse(sheet.select("missing").toCompletableFuture().join());
        assertFalse(sheet.select(null).toCompletableFuture().join());
        assertEquals("one", sheet.selectedKey());
    }

    @Test
    void whenRestoreIntoNonemptyWorkspaceThenRejectWithoutResolving() {
        var sheet = sheet();
        sheet.openOrSelect(document("one", false)).toCompletableFuture().join();

        assertFalse(sheet.restore(new EditorTabSnapshot<>(List.of("two"), "two"),
                key -> { throw new AssertionError("Unexpected resolution"); }).toCompletableFuture().join());
        assertEquals(List.of("one"), sheet.keys());
    }

    @Test
    void whenWorkspaceContainsOnlyViewersThenHideCloseUnmodifiedAndKeepTabs() {
        var sheet = sheet();
        var viewer = document("viewer", false);
        when(viewer.supportsModification()).thenReturn(false);
        when(viewer.supportsSave()).thenReturn(false);
        sheet.openOrSelect(viewer).toCompletableFuture().join();
        var action = sheet.suffixActions().actions().stream()
                .filter(item -> item.id().equals("close-clean")).findFirst().orElseThrow();
        assertFalse(action.visible().getAsBoolean());
        assertFalse(action.invoke());
        sheet.closeUnmodified().toCompletableFuture().join();
        assertEquals(List.of("viewer"), sheet.keys());
    }

    @Test
    void whenWorkspaceContainsEditorsAndViewersThenCloseOnlyCleanEditors() {
        var sheet = sheet();
        var viewer = document("viewer", false);
        when(viewer.supportsModification()).thenReturn(false);
        sheet.openOrSelect(viewer).toCompletableFuture().join();
        sheet.openOrSelect(document("clean", false)).toCompletableFuture().join();
        sheet.openOrSelect(document("dirty", true)).toCompletableFuture().join();
        var action = sheet.suffixActions().actions().stream()
                .filter(item -> item.id().equals("close-clean")).findFirst().orElseThrow();
        assertTrue(action.visible().getAsBoolean());
        assertTrue(action.invoke());
        assertEquals(List.of("viewer", "dirty"), sheet.keys());
    }

    @Test
    void whenStandardActionsAreCompactThenCloseAllUsesIconWithoutChangingCommand() {
        var sheet = new PacosEditorTabSheet<String>(Runnable::run,
                documents -> CompletableFuture.completedFuture(CloseDecision.CANCEL),
                PacosEditorTabSheet.StandardActionPresentation.ICON_ONLY);
        var viewer = document("viewer", false);
        when(viewer.supportsModification()).thenReturn(false);
        when(viewer.supportsSave()).thenReturn(false);
        sheet.openOrSelect(viewer).toCompletableFuture().join();

        var action = sheet.suffixActions().actions().stream()
                .filter(item -> item.id().equals("close-all")).findFirst().orElseThrow();

        assertTrue(action.iconOnly());
        assertNotNull(action.icon());
        assertEquals("Close all tabs", action.label());
        assertTrue(action.invoke());
        assertTrue(sheet.keys().isEmpty());
    }

    @Test
    void whenStandardActionPresentationIsDefaultThenKeepExistingLabels() {
        var sheet = sheet();
        assertTrue(sheet.suffixActions().actions().stream().noneMatch(ComponentAction::iconOnly));
    }

    @Test
    void whenStandardActionsAreHiddenThenKeepCustomActionsAndCloseOperationsAvailable() {
        var sheet = new PacosEditorTabSheet<String>(Runnable::run,
                documents -> CompletableFuture.completedFuture(CloseDecision.CANCEL),
                PacosEditorTabSheet.StandardActionPresentation.HIDDEN);
        sheet.openOrSelect(document("one", false)).toCompletableFuture().join();
        assertTrue(sheet.suffixActions().actions().isEmpty());

        sheet.suffixActions().register(new ComponentAction("custom", "Custom", () -> {}));
        assertEquals(1, sheet.suffixActions().actions().size());
        sheet.closeAll().toCompletableFuture().join();
        assertTrue(sheet.keys().isEmpty());
    }

    @Test
    void whenWorkspaceClosesThenPersistTabsBeforeRegistryIsCleared() {
        var sheet = sheet();
        var store = mock(TabSheetStateStore.class);
        var key = new TabSheetStateKey("test", "editor");
        when(store.load(key)).thenReturn(Optional.empty());
        when(store.save(eq(key), eq(1), anyString(), isNull())).thenReturn("revision");
        sheet.enablePersistence(store, key, 1, String.class, (current, doc) -> Optional.of(current),
                (id, value) -> Optional.of(document(value, false))).toCompletableFuture().join();
        sheet.openOrSelect(document("one", false)).toCompletableFuture().join();
        sheet.openOrSelect(document("two", false)).toCompletableFuture().join();
        sheet.select("one").toCompletableFuture().join();

        sheet.requestWorkspaceClose().toCompletableFuture().join();
        sheet.dispose();

        var json = ArgumentCaptor.forClass(String.class);
        verify(store).save(eq(key), eq(1), json.capture(), isNull());
        var state = ObjectMapperUtils.getMapper(PacosEditorTabSheetTest.class).readTree(json.getValue());
        assertEquals(2, state.get("tabs").size());
        assertEquals("one", state.get("tabs").get(0).get("data").stringValue());
        assertEquals(state.get("tabs").get(0).get("tabId"), state.get("selectedTabId"));
        assertTrue(sheet.keys().isEmpty());
    }

    @Test
    void whenCloseAllThenCheckpointEmptyState() {
        var sheet = sheet();
        var store = mock(TabSheetStateStore.class);
        var key = new TabSheetStateKey("test", "editor");
        when(store.load(key)).thenReturn(Optional.empty());
        sheet.enablePersistence(store, key, 1, String.class, (current, doc) -> Optional.of(current),
                (id, value) -> Optional.of(document(value, false))).toCompletableFuture().join();
        sheet.openOrSelect(document("one", false)).toCompletableFuture().join();

        sheet.closeAll().toCompletableFuture().join();
        sheet.checkpointState();

        var json = ArgumentCaptor.forClass(String.class);
        verify(store).save(eq(key), eq(1), json.capture(), isNull());
        var state = ObjectMapperUtils.getMapper(PacosEditorTabSheetTest.class).readTree(json.getValue());
        assertTrue(state.get("tabs").isEmpty());
        assertTrue(state.get("selectedTabId").isNull());
    }

    @Test
    void whenRestoreDuplicateResourcesThenKeepIndependentTabIdsAndSelectedTab() {
        var sheet = sheet();
        var store = mock(TabSheetStateStore.class);
        var key = new TabSheetStateKey("test", "editor");
        String json = """
                {"tabs":[{"tabId":"one","data":"/logs"},{"tabId":"two","data":"/logs"}],"selectedTabId":"two"}
                """;
        when(store.load(key)).thenReturn(Optional.of(new TabSheetStateSnapshot("revision", 1, json)));

        assertTrue(sheet.enablePersistence(store, key, 1, String.class, (current, doc) -> Optional.of("/logs"),
                (id, value) -> Optional.of(document(id, false))).toCompletableFuture().join());
        sheet.checkpointState();

        assertEquals(List.of("one", "two"), sheet.keys());
        assertEquals("two", sheet.selectedKey());
        verify(store, never()).save(any(), eq(1), anyString(), any());
    }

    @Test
    void whenStoredVersionIsUnsupportedThenDoNotOverwrite() {
        var sheet = sheet();
        var store = mock(TabSheetStateStore.class);
        var key = new TabSheetStateKey("test", "editor");
        when(store.load(key)).thenReturn(Optional.of(new TabSheetStateSnapshot("revision", 2, "{}")));

        assertFalse(sheet.enablePersistence(store, key, 1, String.class, (current, doc) -> Optional.of(current),
                (id, value) -> Optional.of(document(value, false))).toCompletableFuture().join());
        sheet.openOrSelect(document("one", false)).toCompletableFuture().join();
        sheet.dispose();

        verify(store, never()).save(any(), eq(1), anyString(), any());
    }

    @Test
    void whenPersistedDocumentFailsPreOpenThenDoNotOverwriteStoredState() {
        var sheet = sheet();
        var store = mock(TabSheetStateStore.class);
        var key = new TabSheetStateKey("test", "editor");
        String json = """
                {"tabs":[{"tabId":"one","data":"one"}],"selectedTabId":"one"}
                """;
        when(store.load(key)).thenReturn(Optional.of(new TabSheetStateSnapshot("revision", 1, json)));
        var failing = document("one", false);
        when(failing.preOpen()).thenReturn(CompletableFuture.failedFuture(new IllegalStateException("unavailable")));

        assertFalse(sheet.enablePersistence(store, key, 1, String.class, (current, doc) -> Optional.of(current),
                (id, value) -> Optional.of(failing)).toCompletableFuture().join());
        sheet.dispose();

        verify(failing).dispose();
        verify(store, never()).save(any(), eq(1), anyString(), any());
    }

    @Test
    void whenRegistryKeyChangesThenCaptureCommittedKeyInsteadOfOriginalDocumentKey() {
        var sheet = sheet();
        var store = mock(TabSheetStateStore.class);
        var key = new TabSheetStateKey("test", "editor");
        when(store.load(key)).thenReturn(Optional.empty());
        sheet.enablePersistence(store, key, 1, String.class, ignored -> {},
                (current, doc) -> Optional.of(current),
                (id, value) -> Optional.of(document(value, false))).toCompletableFuture().join();
        sheet.openOrSelect(document("old", false)).toCompletableFuture().join();
        assertTrue(sheet.replaceKey("old", "new"));
        sheet.checkpointState();

        var json = ArgumentCaptor.forClass(String.class);
        verify(store).save(eq(key), eq(1), json.capture(), isNull());
        assertEquals("new", ObjectMapperUtils.getMapper(PacosEditorTabSheetTest.class).readTree(json.getValue())
                .get("tabs").get(0).get("data").stringValue());
    }

    @Test
    void whenGuestEnablesPersistenceThenUseOnlyInMemoryTabs() {
        var session = mock(VaadinSession.class);
        when(session.getAttribute(UserSession.class)).thenReturn(new UserSession(new UserDTO("guest")));
        try (var sessions = mockStatic(VaadinSession.class)) {
            sessions.when(VaadinSession::getCurrent).thenReturn(session);
            var sheet = sheet();
            var store = mock(TabSheetStateStore.class);
            var key = new TabSheetStateKey("test", "editor");

            assertTrue(sheet.enablePersistence(store, key, 1, String.class, (current, doc) -> Optional.of(current),
                    (id, value) -> Optional.of(document(value, false))).toCompletableFuture().join());
            sheet.openOrSelect(document("one", false)).toCompletableFuture().join();
            assertEquals(List.of("one"), sheet.keys());
            sheet.checkpointState();
            sheet.dispose();

            verifyNoInteractions(store);
        }
    }

    @Test
    void whenOwnerSessionChangesThenOldWorkspaceCannotWriteForNewOwner() {
        var session = mock(VaadinSession.class);
        when(session.getAttribute(UserSession.class)).thenReturn(new UserSession(new UserDTO(5, "first", null)));
        try (var sessions = mockStatic(VaadinSession.class)) {
            sessions.when(VaadinSession::getCurrent).thenReturn(session);
            var sheet = sheet();
            var store = mock(TabSheetStateStore.class);
            var key = new TabSheetStateKey("test", "editor");
            when(store.load(key)).thenReturn(Optional.empty());
            sheet.enablePersistence(store, key, 1, String.class, (current, doc) -> Optional.of(current),
                    (id, value) -> Optional.of(document(value, false))).toCompletableFuture().join();
            sheet.openOrSelect(document("one", false)).toCompletableFuture().join();

            when(session.getAttribute(UserSession.class)).thenReturn(new UserSession(new UserDTO(6, "second", null)));
            sheet.dispose();

            verify(store, never()).save(any(), eq(1), anyString(), any());
        }
    }

    @Test
    void whenOpenNewDocumentAtLimitThenEvictLeastRecentlySelectedCleanTab() {
        var sheet = limitedSheet(new AtomicInteger(3));
        var one = document("one", false);
        var two = document("two", false);
        var three = document("three", false);
        sheet.openOrSelect(one).toCompletableFuture().join();
        sheet.openOrSelect(two).toCompletableFuture().join();
        sheet.openOrSelect(three).toCompletableFuture().join();
        sheet.select("one").toCompletableFuture().join();
        sheet.reorder("two", "three").toCompletableFuture().join();

        assertTrue(sheet.openOrSelect(document("four", false)).toCompletableFuture().join());

        assertEquals(List.of("one", "three", "four"), sheet.keys());
        verify(two).preClose();
        verify(two).postClose();
        verify(two).dispose();
        verify(two, never()).save();
        verify(one, never()).dispose();
    }

    @Test
    void whenRestoreHundredTabsThenKeepAllUntilOpeningNewDocument() {
        var sheet = limitedSheet(new AtomicInteger(25));
        List<String> keys = IntStream.range(0, 100).mapToObj(Integer::toString).toList();
        var store = mock(TabSheetStateStore.class);
        var key = new TabSheetStateKey("test", "editor");
        String entries = keys.stream().map(id -> "{\"tabId\":\"" + id
                + "\",\"data\":\"" + id + "\"}").collect(Collectors.joining(","));
        String json = "{\"tabs\":[" + entries + "],\"selectedTabId\":\"0\"}";
        when(store.load(key)).thenReturn(Optional.of(new TabSheetStateSnapshot("revision", 1, json)));
        assertTrue(sheet.enablePersistence(store, key, 1, String.class, (current, doc) -> Optional.of(current),
                (id, value) -> Optional.of(document(value, false))).toCompletableFuture().join());

        assertEquals(100, sheet.keys().size());
        assertEquals("0", sheet.selectedKey());
        sheet.select("99").toCompletableFuture().join();
        assertEquals(100, sheet.keys().size());
        var preparations = new AtomicInteger();
        var committed = new AtomicInteger();
        sheet.setWorkspacePrepare(() -> {
            preparations.incrementAndGet();
            return CompletableFuture.completedFuture(true);
        });
        sheet.setCloseContextCommit(context -> {
            committed.incrementAndGet();
            assertEquals(76, context.targets().size());
            assertFalse(context.discardsChanges());
            return CompletableFuture.completedFuture(true);
        });

        assertTrue(sheet.openOrSelect(document("new", false)).toCompletableFuture().join());
        assertEquals(2, preparations.get());
        assertEquals(1, committed.get());
        assertEquals(25, sheet.keys().size());
        assertTrue(sheet.keys().containsAll(List.of("0", "99", "new")));
        assertFalse(sheet.keys().contains("1"));
        assertFalse(sheet.keys().contains("76"));
        assertTrue(sheet.keys().contains("77"));
    }

    @Test
    void whenLimitIsLoweredThenCloseOnlyCleanTabsAndRejectNewDocumentIfStillOverLimit() {
        var limit = new AtomicInteger(4);
        var sheet = limitedSheet(limit);
        var dirtyOne = document("dirty1", true);
        var dirtyTwo = document("dirty2", true);
        var clean = document("clean", false);
        var conflict = document("conflict", false);
        when(conflict.state()).thenReturn(new DocumentState(0, false, false, true, false));
        sheet.openOrSelect(dirtyOne).toCompletableFuture().join();
        sheet.openOrSelect(dirtyTwo).toCompletableFuture().join();
        sheet.openOrSelect(clean).toCompletableFuture().join();
        sheet.openOrSelect(conflict).toCompletableFuture().join();
        limit.set(2);
        var rejected = document("new", false);

        assertEquals(4, sheet.keys().size());
        assertFalse(sheet.openOrSelect(rejected).toCompletableFuture().join());

        assertEquals(List.of("dirty1", "dirty2", "conflict"), sheet.keys());
        verify(clean).dispose();
        verify(dirtyOne, never()).dispose();
        verify(dirtyTwo, never()).dispose();
        verify(conflict, never()).dispose();
        verify(rejected).dispose();
        verify(rejected, never()).preOpen();
        assertFalse(sheet.isBusy());
    }

    @Test
    void whenAllRestoredTabsAreDirtyThenRejectNewDocumentWithoutClosingAny() {
        var sheet = limitedSheet(new AtomicInteger(25));
        List<String> keys = IntStream.range(0, 30).mapToObj(Integer::toString).toList();
        assertTrue(sheet.restore(new EditorTabSnapshot<>(keys, "0"),
                key -> Optional.of(document(key, true))).toCompletableFuture().join());
        var rejected = document("new", false);

        assertFalse(sheet.openOrSelect(rejected).toCompletableFuture().join());

        assertEquals(keys, sheet.keys());
        verify(rejected).dispose();
        assertTrue(sheet.select("29").toCompletableFuture().join());
        assertEquals(30, sheet.keys().size());
    }

    @Test
    void whenCandidateVetoesCloseThenContinueWithNextCleanCandidate() {
        var sheet = limitedSheet(new AtomicInteger(3));
        var veto = document("veto", false);
        var clean = document("clean", false);
        var dirty = document("dirty", true);
        when(veto.preClose()).thenReturn(CompletableFuture.completedFuture(false));
        sheet.openOrSelect(veto).toCompletableFuture().join();
        sheet.openOrSelect(clean).toCompletableFuture().join();
        sheet.openOrSelect(dirty).toCompletableFuture().join();

        assertTrue(sheet.openOrSelect(document("new", false)).toCompletableFuture().join());
        assertEquals(List.of("veto", "dirty", "new"), sheet.keys());
        verify(veto, never()).dispose();
        verify(clean).dispose();
    }

    @Test
    void whenCandidateBecomesDirtyDuringPreparationThenKeepItWithoutConfirmation() {
        var sheet = limitedSheet(new AtomicInteger(2));
        var edited = document("edited", false);
        var clean = document("clean", false);
        sheet.openOrSelect(edited).toCompletableFuture().join();
        sheet.openOrSelect(clean).toCompletableFuture().join();
        when(edited.prepare()).thenAnswer(invocation -> {
            when(edited.state()).thenReturn(new DocumentState(1, true, false, false, false));
            return CompletableFuture.completedFuture(true);
        });

        assertTrue(sheet.openOrSelect(document("new", false)).toCompletableFuture().join());
        assertEquals(List.of("edited", "new"), sheet.keys());
        verify(edited, never()).preClose();
        verify(edited, never()).save();
        verify(edited, never()).dispose();
    }

    @Test
    void whenRetentionIsPendingThenRejectConcurrentAdmission() {
        var sheet = limitedSheet(new AtomicInteger(1));
        var existing = document("existing", false);
        sheet.openOrSelect(existing).toCompletableFuture().join();
        var pendingClose = new CompletableFuture<Boolean>();
        when(existing.preClose()).thenReturn(pendingClose);
        var first = sheet.openOrSelect(document("first", false)).toCompletableFuture();

        assertTrue(sheet.isBusy());
        assertFalse(first.isDone());
        assertFalse(sheet.openOrSelect(document("second", false)).toCompletableFuture().join());
        pendingClose.complete(true);

        assertTrue(first.join());
        assertEquals(List.of("first"), sheet.keys());
        assertFalse(sheet.isBusy());
    }

    @Test
    void whenRetentionCommitIsRejectedThenKeepExistingAndDisposeRejectedDocument() {
        var sheet = limitedSheet(new AtomicInteger(1));
        var existing = document("existing", false);
        sheet.openOrSelect(existing).toCompletableFuture().join();
        sheet.setCloseContextCommit(context -> CompletableFuture.completedFuture(false));
        var rejected = document("new", false);

        assertFalse(sheet.openOrSelect(rejected).toCompletableFuture().join());
        assertEquals(List.of("existing"), sheet.keys());
        verify(existing, never()).dispose();
        verify(rejected).dispose();
    }

    @Test
    void whenRestoreAccessOrderThenUseItInsteadOfVisualOrderForRetention() {
        var sheet = limitedSheet(new AtomicInteger(3));
        var store = mock(TabSheetStateStore.class);
        var key = new TabSheetStateKey("test", "editor");
        String json = """
                {"tabs":[{"tabId":"one","data":"one"},{"tabId":"two","data":"two"},{"tabId":"three","data":"three"}],
                "selectedTabId":"three","accessOrder":["two","one","three"]}
                """;
        when(store.load(key)).thenReturn(Optional.of(new TabSheetStateSnapshot("revision", 1, json)));
        assertTrue(sheet.enablePersistence(store, key, 1, String.class, (current, doc) -> Optional.of(current),
                (id, value) -> Optional.of(document(value, false))).toCompletableFuture().join());

        assertTrue(sheet.openOrSelect(document("new", false)).toCompletableFuture().join());
        assertEquals(List.of("one", "three", "new"), sheet.keys());
        sheet.checkpointState();
        var captured = ArgumentCaptor.forClass(String.class);
        verify(store).save(eq(key), eq(1), captured.capture(), eq("revision"));
        var persisted = ObjectMapperUtils.getMapper(PacosEditorTabSheetTest.class).readTree(captured.getValue());
        assertEquals("one", persisted.get("accessOrder").get(0).stringValue());
        assertEquals(persisted.get("selectedTabId"), persisted.get("accessOrder").get(2));
    }

    @Test
    void whenSystemLimitChangesThenExistingWorkspaceUsesNewLimitOnNextOpen() {
        var session = mock(VaadinSession.class);
        var user = mock(UserSession.class);
        var limit = new AtomicInteger(3);
        var system = new UISystem(null, null, null, null, null, null, limit::get);
        when(session.getAttribute(UserSession.class)).thenReturn(user);
        when(user.getUISystem()).thenReturn(system);
        try (var sessions = mockStatic(VaadinSession.class)) {
            sessions.when(VaadinSession::getCurrent).thenReturn(session);
            var sheet = sheet();
            sheet.openOrSelect(document("one", false)).toCompletableFuture().join();
            sheet.openOrSelect(document("two", false)).toCompletableFuture().join();
            limit.set(1);
            assertEquals(2, sheet.keys().size());

            assertTrue(sheet.openOrSelect(document("three", false)).toCompletableFuture().join());
            assertEquals(List.of("three"), sheet.keys());
        }
    }

    @Test
    void whenOpenNewIsRefusedThenNeverInvokeFactory() {
        var sheet = limitedSheet(new AtomicInteger(1));
        sheet.openOrSelect(document("dirty", true)).toCompletableFuture().join();
        var invoked = new AtomicInteger();

        assertFalse(sheet.openNew(() -> {
            invoked.incrementAndGet();
            return document("new", false);
        }).toCompletableFuture().join());

        assertEquals(0, invoked.get());
        assertEquals(List.of("dirty"), sheet.keys());
    }

    @Test
    void whenRetentionIsAsynchronousThenReserveAdmissionUntilFactoryExecutes() {
        var sheet = limitedSheet(new AtomicInteger(1));
        var existing = document("old", false);
        sheet.openOrSelect(existing).toCompletableFuture().join();
        var pending = new CompletableFuture<Boolean>();
        when(existing.preClose()).thenReturn(pending);
        var invoked = new AtomicInteger();
        var result = sheet.openNew(() -> {
            assertTrue(sheet.isBusy());
            assertTrue(sheet.keys().isEmpty());
            invoked.incrementAndGet();
            return document("new", false);
        }).toCompletableFuture();

        assertFalse(result.isDone());
        assertEquals(0, invoked.get());
        assertFalse(sheet.openNew(() -> {
            invoked.incrementAndGet();
            return document("other", false);
        }).toCompletableFuture().join());
        pending.complete(true);

        assertTrue(result.join());
        assertEquals(1, invoked.get());
        assertEquals(List.of("new"), sheet.keys());
        assertFalse(sheet.isBusy());
    }

    @Test
    void whenOpenNewFactoryThrowsThenReleaseWorkspaceReservation() {
        var sheet = limitedSheet(new AtomicInteger(1));
        var result = sheet.openNew(() -> {
            throw new IllegalStateException("creation failed");
        }).toCompletableFuture();

        assertTrue(result.isCompletedExceptionally());
        assertFalse(sheet.isBusy());
        assertTrue(sheet.openNew(() -> document("next", false)).toCompletableFuture().join());
    }

    @Test
    void whenDisposeDuringRetentionThenDoNotInvokeNewDocumentFactory() {
        var sheet = limitedSheet(new AtomicInteger(1));
        var existing = document("old", false);
        sheet.openOrSelect(existing).toCompletableFuture().join();
        var pending = new CompletableFuture<Boolean>();
        when(existing.preClose()).thenReturn(pending);
        var invoked = new AtomicInteger();
        var result = sheet.openNew(() -> {
            invoked.incrementAndGet();
            return document("new", false);
        }).toCompletableFuture();

        sheet.dispose();
        pending.complete(true);

        assertFalse(result.join());
        assertEquals(0, invoked.get());
        assertTrue(sheet.keys().isEmpty());
    }

    @Test
    void whenDomainProtectsCleanTabThenSkipRetentionButAllowManualClose() {
        var sheet = limitedSheet(new AtomicInteger(1));
        var connected = document("connected", false);
        sheet.openOrSelect(connected).toCompletableFuture().join();
        sheet.setRetentionProtection("connected"::equals);
        var invoked = new AtomicInteger();

        assertFalse(sheet.openNew(() -> {
            invoked.incrementAndGet();
            return document("new", false);
        }).toCompletableFuture().join());

        assertEquals(0, invoked.get());
        assertEquals(List.of("connected"), sheet.keys());
        verify(connected, never()).preClose();
        verify(connected, never()).dispose();
        assertEquals(BatchResult.Status.COMPLETED, sheet.close("connected").toCompletableFuture().join().status());
        verify(connected).preClose();
        verify(connected).dispose();
        assertTrue(sheet.openNew(() -> document("new", false)).toCompletableFuture().join());
    }

    private PacosEditorTabSheet<String> limitedSheet(AtomicInteger limit) {
        return new PacosEditorTabSheet<>(Runnable::run,
                documents -> CompletableFuture.completedFuture(CloseDecision.CANCEL),
                PacosEditorTabSheet.StandardActionPresentation.HIDDEN, limit::get);
    }

    @Test
    void whenHeaderSelectionPendingThenKeepCommittedDocumentVisible() {
        var sheet = sheet();
        var first = document("one", false);
        var second = document("two", false);
        sheet.openOrSelect(first).toCompletableFuture().join();
        sheet.openOrSelect(second).toCompletableFuture().join();
        var decision = new CompletableFuture<Boolean>();
        sheet.setSelectionCommit((previous, next) -> decision);
        var firstPanel = first.content().getParent().orElseThrow();
        var secondPanel = second.content().getParent().orElseThrow();

        nativeSheet(sheet).setSelectedIndex(0);

        assertEquals("none", firstPanel.getElement().getStyle().get("display"));
        assertEquals("flex", secondPanel.getElement().getStyle().get("display"));
        decision.complete(true);
        assertEquals("flex", firstPanel.getElement().getStyle().get("display"));
        assertEquals("none", secondPanel.getElement().getStyle().get("display"));
    }

    @Test
    void whenNativeSelectionRejectedThenRestoreCommittedHeaderAndPanel() {
        PacosEditorTabSheet<String> sheet = sheet();
        EditorDocument<String> first = document("one", false);
        EditorDocument<String> second = document("two", false);
        sheet.openOrSelect(first).toCompletableFuture().join();
        sheet.openOrSelect(second).toCompletableFuture().join();
        sheet.setSelectionCommit((previous, next) -> CompletableFuture.completedFuture(false));

        nativeSheet(sheet).setSelectedIndex(0);

        assertEquals("two", sheet.selectedKey());
        assertEquals(1, nativeSheet(sheet).getSelectedIndex());
        assertEquals("none", first.content().getParent().orElseThrow().getElement().getStyle().get("display"));
        assertEquals("flex", second.content().getParent().orElseThrow().getElement().getStyle().get("display"));
    }

    @Test
    void whenNativeSelectionChangesDuringPendingCommitThenKeepCommittedContent() {
        PacosEditorTabSheet<String> sheet = sheet();
        EditorDocument<String> first = document("one", false);
        EditorDocument<String> second = document("two", false);
        sheet.openOrSelect(first).toCompletableFuture().join();
        sheet.openOrSelect(second).toCompletableFuture().join();
        CompletableFuture<Boolean> pending = new CompletableFuture<>();
        sheet.setSelectionCommit((previous, next) -> pending);
        nativeSheet(sheet).setSelectedIndex(0);
        nativeSheet(sheet).setSelectedIndex(1);
        assertEquals("two", sheet.selectedKey());
        pending.complete(true);
        assertEquals("one", sheet.selectedKey());
        assertEquals(0, nativeSheet(sheet).getSelectedIndex());
    }

    @Test
    void whenOpenDocumentWithoutContentThenCloseEmptyPanel() {
        PacosEditorTabSheet<String> sheet = sheet();
        EditorDocument<String> document = document("empty", false);
        when(document.content()).thenReturn(null);
        assertTrue(sheet.openOrSelect(document).toCompletableFuture().join());
        assertEquals("empty", sheet.selectedKey());
        sheet.close("empty").toCompletableFuture().join();
        assertTrue(sheet.keys().isEmpty());
        verify(document).dispose();
    }

    private TabSheet nativeSheet(PacosEditorTabSheet<String> sheet) {
        return sheet.getChildren().filter(TabSheet.class::isInstance)
                .map(TabSheet.class::cast).findFirst().orElseThrow();
    }

    private PacosEditorTabSheet<String> sheet() {
        return new PacosEditorTabSheet<>(Runnable::run,
                documents -> CompletableFuture.completedFuture(CloseDecision.CANCEL));
    }

    @SuppressWarnings("unchecked")
    private EditorDocument<String> document(String key, boolean dirty) {
        EditorDocument<String> document = mock(EditorDocument.class);
        when(document.canClose()).thenReturn(true);
        when(document.preOpen()).thenReturn(CompletableFuture.completedFuture(true));
        when(document.preClose()).thenReturn(CompletableFuture.completedFuture(true));
        when(document.key()).thenReturn(key);
        when(document.title()).thenReturn(new Span(key));
        when(document.displayName()).thenReturn(key);
        when(document.content()).thenReturn(new Div());
        when(document.state()).thenReturn(new DocumentState(0, dirty, false, false, false));
        when(document.supportsModification()).thenReturn(true);
        when(document.supportsSave()).thenReturn(true);
        when(document.canSave()).thenReturn(true);
        when(document.prepare()).thenReturn(CompletableFuture.completedFuture(true));
        when(document.preSave()).thenReturn(CompletableFuture.completedFuture(true));
        when(document.postSave(any())).thenReturn(CompletableFuture.completedFuture(null));
        when(document.save()).thenReturn(CompletableFuture.completedFuture(SaveResult.saved()));
        when(document.addChangeListener(any())).thenReturn(() -> {});
        return document;
    }
}
