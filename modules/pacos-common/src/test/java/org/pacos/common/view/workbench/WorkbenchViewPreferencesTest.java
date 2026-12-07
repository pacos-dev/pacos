package org.pacos.common.view.workbench;

import java.util.ConcurrentModificationException;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Span;
import org.junit.jupiter.api.Test;

import org.pacos.base.component.workbench.WorkbenchDefinition;
import org.pacos.base.component.workbench.WorkbenchKey;
import org.pacos.base.component.workbench.WorkbenchPosition;
import org.pacos.base.component.workbench.WorkbenchStateStore;
import org.pacos.base.component.workbench.WorkbenchTopology;
import org.pacos.base.component.workbench.WorkbenchView;
import org.pacos.base.component.workbench.WorkbenchViewDefinition;
import org.pacos.base.component.workbench.WorkbenchViewState;
import org.pacos.base.component.workbench.WorkbenchViewStateKey;
import org.pacos.base.component.workbench.WorkbenchViewStateSnapshot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class WorkbenchViewPreferencesTest {

    private final WorkbenchKey key = new WorkbenchKey("database", "main");
    private final WorkbenchViewStateKey viewKey = new WorkbenchViewStateKey(key, "editor", null);
    private final WorkbenchStateStore store = mock(WorkbenchStateStore.class);
    private final WorkbenchViewPreferences preferences = new WorkbenchViewPreferences(key, store);

    @Test
    void whenRestoreSavedStateThenApplyTypedPreferencesOnlyOnce() {
        var view = new StatefulView();
        when(store.loadView(viewKey)).thenReturn(Optional.of(
                new WorkbenchViewStateSnapshot("old", 1, "{\"selected\":7}")));

        preferences.restore("editor", view);
        preferences.restore("editor", view);
        preferences.save(view);

        assertEquals(7, view.selected);
        assertEquals(1, view.restorations);
        verify(store, times(1)).loadView(viewKey);
        verify(store, never()).saveView(any(), anyInt(), anyString(), any());
    }

    @Test
    void whenSaveChangedStateThenAdvanceIndependentRevision() {
        var view = new StatefulView();
        when(store.loadView(viewKey)).thenReturn(Optional.empty());
        when(store.saveView(viewKey, 1, "{\"selected\":1}", null)).thenReturn("first");
        when(store.saveView(viewKey, 1, "{\"selected\":2}", "first")).thenReturn("second");

        preferences.restore("editor", view);
        view.selected = 1;
        preferences.save(view);
        preferences.save(view);
        view.selected = 2;
        preferences.save(view);

        verify(store).saveView(viewKey, 1, "{\"selected\":1}", null);
        verify(store).saveView(viewKey, 1, "{\"selected\":2}", "first");
    }

    @Test
    void whenStateVersionDiffersThenKeepComponentDefaults() {
        var view = new StatefulView();
        when(store.loadView(viewKey)).thenReturn(Optional.of(
                new WorkbenchViewStateSnapshot("old", 2, "{\"selected\":7}")));

        preferences.restore("editor", view);

        assertEquals(0, view.selected);
        assertEquals(0, view.restorations);
        preferences.save(view);
        verify(store).saveView(viewKey, 1, "{\"selected\":0}", "old");
    }

    @Test
    void whenRestoreFailsThenPreventBlindWrite() {
        var view = new StatefulView();
        when(store.loadView(viewKey)).thenThrow(new IllegalStateException("Unavailable"));

        preferences.restore("editor", view);
        preferences.save(view);

        verify(store, never()).saveView(any(), anyInt(), anyString(), any());
    }

    @Test
    void whenSaveConflictsThenSuspendWritesForThatInstance() {
        var view = new StatefulView();
        when(store.loadView(viewKey)).thenReturn(Optional.empty());
        when(store.saveView(eq(viewKey), eq(1), anyString(), isNull()))
                .thenThrow(new ConcurrentModificationException());

        preferences.restore("editor", view);
        preferences.save(view);
        view.selected = 9;
        preferences.save(view);

        verify(store, times(1)).saveView(eq(viewKey), eq(1), anyString(), isNull());
    }

    @Test
    void whenViewDoesNotImplementContractThenDoNotAccessStorage() {
        var view = new Div();

        preferences.restore("editor", view);
        preferences.save(view);

        verify(store, never()).loadView(any());
        verify(store, never()).saveView(any(), anyInt(), anyString(), any());
    }

    @Test
    void whenWorkbenchHidesViewAndDisposesThenCaptureChangesWithoutRecreatingView() {
        var view = new StatefulView();
        var definition = new WorkbenchDefinition(key, WorkbenchTopology.STANDARD,
                List.of(new WorkbenchViewDefinition("editor", WorkbenchPosition.RIGHT_TOP,
                        Set.of(WorkbenchPosition.RIGHT_TOP), true)));
        when(store.load(key)).thenReturn(Optional.empty());
        when(store.loadView(viewKey)).thenReturn(Optional.of(
                new WorkbenchViewStateSnapshot("old", 1, "{\"selected\":7}")));
        when(store.saveView(viewKey, 1, "{\"selected\":8}", "old")).thenReturn("next");
        var workbench = PacosWorkbench.<Void>persisted(definition,
                List.of(WorkbenchView.workspace("editor", "Editor", Span::new, () -> view)),
                store, null, null);

        assertEquals(7, view.selected);
        view.selected = 8;
        workbench.hideView("editor");
        workbench.activateView("editor");
        assertEquals(1, view.restorations);
        assertTrue(view.getParent().isPresent());
        view.selected = 9;
        workbench.dispose();

        verify(store).saveView(viewKey, 1, "{\"selected\":8}", "old");
        verify(store).saveView(viewKey, 1, "{\"selected\":9}", "next");
    }


    @Test
    void whenResetCorruptedViewStateThenRestoreDefaultsWithoutRewritingDeletedRow() {
        var view = new StatefulView();
        when(store.loadView(viewKey)).thenReturn(Optional.of(
                new WorkbenchViewStateSnapshot("old", 1, "invalid-json")));

        preferences.restore("editor", view);
        assertTrue(preferences.reset(view));
        preferences.save(view);

        assertEquals(0, view.selected);
        assertEquals(1, view.restorations);
        verify(store).resetView(viewKey, "old");
        verify(store, never()).saveView(any(), anyInt(), anyString(), any());
    }

    @Test
    void whenResetConflictsThenKeepLocalStateAndPreventStaleWrite() {
        var view = new StatefulView();
        when(store.loadView(viewKey)).thenReturn(Optional.of(
                new WorkbenchViewStateSnapshot("old", 1, "{\"selected\":7}")));
        doThrow(new ConcurrentModificationException()).when(store).resetView(viewKey, "old");

        preferences.restore("editor", view);
        assertFalse(preferences.reset(view));
        preferences.save(view);

        assertEquals(7, view.selected);
        verify(store, never()).saveView(any(), anyInt(), anyString(), any());
    }

    @Test
    void whenLoadFailedThenResetDoesNotDeleteUnknownRevision() {
        var view = new StatefulView();
        when(store.loadView(viewKey)).thenThrow(new IllegalStateException("Unavailable"));

        preferences.restore("editor", view);

        assertFalse(preferences.reset(view));
        verify(store, never()).resetView(any(), any());
    }


    @Test
    void whenCaptureRequestsDisposalThenSkipFurtherCaptureAndPersistence() {
        var view = new StatefulView();
        var other = new StatefulView();
        var definition = new WorkbenchDefinition(key, WorkbenchTopology.STANDARD, List.of(
                new WorkbenchViewDefinition("editor", WorkbenchPosition.RIGHT_TOP,
                        Set.of(WorkbenchPosition.RIGHT_TOP), true),
                new WorkbenchViewDefinition("other", WorkbenchPosition.LEFT_TOP,
                        Set.of(WorkbenchPosition.LEFT_TOP), true)));
        var workbench = PacosWorkbench.<Void>persisted(definition, List.of(
                WorkbenchView.workspace("editor", "Editor", Span::new, () -> view),
                WorkbenchView.workspace("other", "Other", Span::new, () -> other)),
                store, null, null);
        view.onCapture = workbench::dispose;

        workbench.hideView("editor");

        assertEquals(1, view.captures);
        assertEquals(0, other.captures);
        assertTrue(view.getParent().isEmpty());
        assertTrue(other.getParent().isEmpty());
        verify(store, never()).saveView(any(), anyInt(), anyString(), any());
        verify(store, never()).save(any(), any(), any());
        assertThrows(IllegalStateException.class, () -> workbench.activateView("editor"));
    }

    @Test
    void whenRestoreRequestsDisposalThenDoNotAttachOrPersistTheNewView() {
        var view = new StatefulView();
        var definition = new WorkbenchDefinition(key, WorkbenchTopology.STANDARD,
                List.of(new WorkbenchViewDefinition("editor", WorkbenchPosition.RIGHT_TOP,
                        Set.of(WorkbenchPosition.RIGHT_TOP), false)));
        when(store.loadView(viewKey)).thenReturn(Optional.of(
                new WorkbenchViewStateSnapshot("old", 1, "{\"selected\":7}")));
        var workbench = PacosWorkbench.<Void>persisted(definition,
                List.of(WorkbenchView.workspace("editor", "Editor", Span::new, () -> view)),
                store, null, null);
        view.onRestore = workbench::dispose;

        workbench.activateView("editor");

        assertEquals(1, view.restorations);
        assertEquals(0, view.captures);
        assertTrue(view.getParent().isEmpty());
        verify(store, never()).saveView(any(), anyInt(), anyString(), any());
        verify(store, never()).save(any(), any(), any());
    }

    @Test
    void whenNormalTeardownCaptureCallsDisposeAgainThenCaptureExactlyOnce() {
        var view = new StatefulView();
        var definition = new WorkbenchDefinition(key, WorkbenchTopology.STANDARD,
                List.of(new WorkbenchViewDefinition("editor", WorkbenchPosition.RIGHT_TOP,
                        Set.of(WorkbenchPosition.RIGHT_TOP), true)));
        var workbench = PacosWorkbench.<Void>persisted(definition,
                List.of(WorkbenchView.workspace("editor", "Editor", Span::new, () -> view)),
                store, null, null);
        view.onCapture = workbench::dispose;

        workbench.dispose();
        workbench.dispose();

        assertEquals(1, view.captures);
        assertTrue(view.getParent().isEmpty());
        verify(store, times(1)).saveView(eq(viewKey), eq(1), anyString(), isNull());
    }

    public record Selection(int selected) {
    }

    private static final class StatefulView extends Div implements WorkbenchViewState<Selection> {

        private int selected;
        private int restorations;
        private int captures;
        private transient Runnable onCapture = () -> { };
        private transient Runnable onRestore = () -> { };

        @Override
        public Class<Selection> stateType() {
            return Selection.class;
        }

        @Override
        public Selection defaultState() {
            return new Selection(0);
        }

        @Override
        public Selection captureState() {
            captures++;
            onCapture.run();
            return new Selection(selected);
        }

        @Override
        public void restoreState(Selection state) {
            selected = state.selected();
            restorations++;
            onRestore.run();
        }
    }
}
