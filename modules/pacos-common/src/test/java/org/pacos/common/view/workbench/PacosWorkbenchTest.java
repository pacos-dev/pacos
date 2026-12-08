package org.pacos.common.view.workbench;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Span;
import org.junit.jupiter.api.Test;

import org.pacos.base.component.workbench.WorkbenchDefinition;
import org.pacos.base.component.workbench.WorkbenchEvent;
import org.pacos.base.component.workbench.WorkbenchKey;
import org.pacos.base.component.workbench.WorkbenchSplitter;
import org.pacos.base.component.workbench.WorkbenchTopology;
import org.pacos.base.component.workbench.WorkbenchView;
import org.pacos.base.component.workbench.WorkbenchViewDefinition;
import org.pacos.base.window.DesktopWindow;
import org.pacos.base.session.UserSession;
import org.pacos.base.session.UserDTO;
import org.pacos.base.component.workbench.WorkbenchStateStore;
import com.vaadin.flow.shared.Registration;
import com.vaadin.flow.server.VaadinSession;
import org.mockito.ArgumentCaptor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.any;
import static org.pacos.base.component.workbench.WorkbenchPosition.LEFT_BOTTOM;
import static org.pacos.base.component.workbench.WorkbenchPosition.LEFT_CENTER;
import static org.pacos.base.component.workbench.WorkbenchPosition.LEFT_TOP;
import static org.pacos.base.component.workbench.WorkbenchPosition.RIGHT_CENTER;
import static org.pacos.base.component.workbench.WorkbenchPosition.RIGHT_TOP;

class PacosWorkbenchTest {

    private final WorkbenchDefinition standard = new WorkbenchDefinition(
            new WorkbenchKey("database", "main"), WorkbenchTopology.STANDARD, List.of(
                    new WorkbenchViewDefinition("explorer", LEFT_TOP, Set.of(LEFT_TOP, LEFT_BOTTOM), true),
                    new WorkbenchViewDefinition("editor", RIGHT_TOP, Set.of(RIGHT_TOP), true)));
    private final Div explorer = new Div();
    private final Div editor = new Div();

    @Test
    void whenGuestCreatesPersistedWorkbenchThenKeepStateOnlyInMemory() {
        var vaadin = mock(VaadinSession.class);
        var store = mock(WorkbenchStateStore.class);
        when(vaadin.getAttribute(UserSession.class)).thenReturn(new UserSession(new UserDTO("guest")));
        try (var sessions = mockStatic(VaadinSession.class)) {
            sessions.when(VaadinSession::getCurrent).thenReturn(vaadin);
            var workbench = PacosWorkbench.<Void>persisted(standard,
                    List.of(WorkbenchView.workspace("explorer", "Explorer", Span::new, () -> explorer),
                            WorkbenchView.workspace("editor", "Editor", Span::new, () -> editor)),
                    store, null, null);

            workbench.hideView("explorer");
            assertTrue(explorer.getParent().isEmpty());
            workbench.activateView("explorer");
            assertTrue(explorer.getParent().isPresent());
            workbench.resetLayout();
            workbench.dispose();

            verifyNoMoreInteractions(store);
        }
    }

    @Test
    void whenViewHiddenAndOpenedThenReuseComponent() {
        AtomicInteger created = new AtomicInteger();
        var workbench = new PacosWorkbench<Void>(standard, List.of(
                WorkbenchView.workspace("explorer", "Explorer", Span::new, () -> {
                    created.incrementAndGet();
                    return explorer;
                }),
                WorkbenchView.workspace("editor", "Editor", Span::new, () -> editor)));

        workbench.hideView("explorer");
        assertTrue(explorer.getParent().isEmpty());

        workbench.activateView("explorer");

        assertEquals(1, created.get());
        assertTrue(explorer.getParent().isPresent());
        assertEquals("explorer", workbench.state().activeViews().get(LEFT_TOP));
    }

    @Test
    void whenMoveActiveViewThenPreserveOtherVisibleComponent() {
        var workbench = standardWorkbench();
        var editorParent = editor.getParent().orElseThrow();

        workbench.moveView("explorer", LEFT_BOTTOM, 0);

        assertEquals("explorer", workbench.state().activeViews().get(LEFT_BOTTOM));
        assertFalse(workbench.state().activeViews().containsKey(LEFT_TOP));
        assertTrue(explorer.getParent().isPresent());
        assertSame(editorParent, editor.getParent().orElseThrow());
    }

    @Test
    void whenApplyLayoutChangesThenEmitOneEventPerEffectiveOperation() {
        var workbench = standardWorkbench();
        List<WorkbenchEvent> events = new ArrayList<>();
        var registration = workbench.addWorkbenchListener(events::add);

        workbench.activateView("explorer");
        workbench.hideView("explorer");
        workbench.hideView("explorer");
        workbench.resize(WorkbenchSplitter.MAIN_HORIZONTAL, 40.0);
        workbench.resetLayout();
        registration.remove();
        workbench.hideView("editor");

        assertEquals(List.of(WorkbenchEvent.Kind.HIDDEN, WorkbenchEvent.Kind.RESIZED,
                WorkbenchEvent.Kind.RESET), events.stream().map(WorkbenchEvent::kind).toList());
        assertEquals("explorer", events.getFirst().viewId());
        assertEquals(WorkbenchSplitter.MAIN_HORIZONTAL, events.get(1).splitter());
    }

    @Test
    void whenAllDockedViewsAreHiddenThenKeepExtendedCenter() {
        var definition = new WorkbenchDefinition(new WorkbenchKey("automata", "main"),
                WorkbenchTopology.EXTENDED, List.of(
                        new WorkbenchViewDefinition("blocks", LEFT_CENTER, Set.of(LEFT_CENTER), true)));
        var center = new Div();
        var workbench = new PacosWorkbench<Void>(definition, List.of(
                WorkbenchView.workspace("blocks", "Blocks", Span::new, Div::new)),
                null, center, null);
        var parent = center.getParent().orElseThrow();

        workbench.hideView("blocks");

        assertTrue(workbench.state().activeViews().isEmpty());
        assertSame(parent, center.getParent().orElseThrow());

        workbench.dispose();

        assertTrue(center.getParent().isEmpty());
    }

    @Test
    void whenContextChangesThenRefreshContextualViewOnly() {
        var definition = new WorkbenchDefinition(new WorkbenchKey("automata", "main"),
                WorkbenchTopology.EXTENDED, List.of(
                        new WorkbenchViewDefinition("project", LEFT_TOP, Set.of(LEFT_TOP), true),
                        new WorkbenchViewDefinition("form", RIGHT_CENTER, Set.of(RIGHT_CENTER), true)));
        var firstForm = new Div();
        var secondForm = new Div();
        var workbench = new PacosWorkbench<String>(definition, List.of(
                WorkbenchView.workspace("project", "Project", Span::new, () -> explorer),
                WorkbenchView.contextual("form", "Form", Span::new,
                        context -> "first".equals(context) ? firstForm : secondForm)),
                null, editor, "first");
        var projectParent = explorer.getParent().orElseThrow();
        var previous = workbench.state();

        workbench.setContext("second");

        assertTrue(firstForm.getParent().isEmpty());
        assertTrue(secondForm.getParent().isPresent());
        assertSame(projectParent, explorer.getParent().orElseThrow());
        assertSame(previous, workbench.state());
    }

    @Test
    void whenDisposeThenDetachContentAndRejectFurtherOperations() {
        var workbench = standardWorkbench();

        workbench.dispose();
        workbench.dispose();

        assertTrue(explorer.getParent().isEmpty());
        assertTrue(editor.getParent().isEmpty());
        assertThrows(IllegalStateException.class, () -> workbench.activateView("editor"));
    }

    @Test
    void whenMissingViewRegistrationThenRejectWorkbench() {
        List<WorkbenchView<Void>> views = List.of(
                WorkbenchView.workspace("explorer", "Explorer", Span::new, () -> explorer));

        assertThrows(IllegalArgumentException.class, () -> new PacosWorkbench<>(standard, views));
    }

    @Test
    void whenContextFactoryFailsThenPreserveVisibleState() {
        var definition = new WorkbenchDefinition(new WorkbenchKey("automata", "main"),
                WorkbenchTopology.EXTENDED, List.of(
                        new WorkbenchViewDefinition("form", RIGHT_CENTER, Set.of(RIGHT_CENTER), true)));
        var workbench = new PacosWorkbench<String>(definition, List.of(
                WorkbenchView.contextual("form", "Form", Span::new, context -> {
                    if ("invalid".equals(context)) {
                        throw new IllegalStateException("Unavailable");
                    }
                    return explorer;
                })), null, editor, "initial");

        assertThrows(IllegalStateException.class, () -> workbench.setContext("invalid"));
        assertTrue(explorer.getParent().isPresent());
    }

    @Test
    void whenFixedActionsAreRegisteredThenKeepThemIndependentOfViewOrder() {
        var workbench = standardWorkbench();
        var first = new Button("Import");
        var second = new Button("Settings");
        var originalState = workbench.state();
        List<WorkbenchEvent> events = new ArrayList<>();
        workbench.addWorkbenchListener(events::add);

        var registration = workbench.addRailAction(LEFT_TOP, first);
        workbench.addRailAction(LEFT_TOP, second);
        var parent = first.getParent().orElseThrow();

        assertSame(originalState, workbench.state());
        assertTrue(events.isEmpty());
        assertEquals(List.of(first, second), parent.getChildren().toList());

        workbench.moveView("explorer", LEFT_BOTTOM, 0);
        workbench.hideView("editor");
        workbench.resetLayout();

        assertSame(parent, first.getParent().orElseThrow());
        assertEquals(List.of(first, second), parent.getChildren().toList());
        registration.remove();
        registration.remove();
        assertTrue(first.getParent().isEmpty());
        assertSame(parent, second.getParent().orElseThrow());

        workbench.dispose();

        assertTrue(second.getParent().isEmpty());
    }

    @Test
    void whenFixedActionUsesUnsupportedPositionThenRejectRegistration() {
        var workbench = standardWorkbench();
        var action = new Button("Import");

        assertThrows(IllegalArgumentException.class, () -> workbench.addRailAction(LEFT_CENTER, action));
        assertTrue(action.getParent().isEmpty());
    }

    @Test
    void whenFixedActionAlreadyHasParentThenDoNotStealComponent() {
        var workbench = standardWorkbench();
        var action = new Button("Import");
        var parent = new Div(action);

        assertThrows(IllegalArgumentException.class, () -> workbench.addRailAction(LEFT_TOP, action));
        assertSame(parent, action.getParent().orElseThrow());
    }

    @Test
    void whenHiddenComponentIsRegisteredAsRailActionThenRejectWithoutReparenting() {
        var workbench = standardWorkbench();
        workbench.hideView("explorer");

        assertThrows(IllegalArgumentException.class, () -> workbench.addRailAction(LEFT_TOP, explorer));
        assertTrue(explorer.getParent().isEmpty());

        workbench.activateView("explorer");
        assertTrue(explorer.getParent().isPresent());
    }

    @Test
    void whenFactoryReturnsComponentOwnedByAnotherParentThenDoNotStealIt() {
        var parent = new Div(editor);
        var views = List.of(
                WorkbenchView.<Void>workspace("explorer", "Explorer", Span::new, () -> explorer),
                WorkbenchView.<Void>workspace("editor", "Editor", Span::new, () -> editor));

        assertThrows(IllegalArgumentException.class, () -> new PacosWorkbench<>(standard, views));
        assertSame(parent, editor.getParent().orElseThrow());
        assertTrue(explorer.getParent().isEmpty());
    }

    @Test
    void whenTwoViewsShareInstanceThenRejectEvenIfOnlyOneWouldBeVisible() {
        var definition = new WorkbenchDefinition(new WorkbenchKey("database", "main"),
                WorkbenchTopology.STANDARD, List.of(
                        new WorkbenchViewDefinition("first", LEFT_TOP, Set.of(LEFT_TOP), true),
                        new WorkbenchViewDefinition("second", LEFT_TOP, Set.of(LEFT_TOP), false)));
        var workbench = new PacosWorkbench<Void>(definition, List.of(
                WorkbenchView.workspace("first", "First", Span::new, () -> explorer),
                WorkbenchView.workspace("second", "Second", Span::new, () -> explorer)));
        var before = workbench.state();
        var parent = explorer.getParent().orElseThrow();

        assertThrows(IllegalArgumentException.class, () -> workbench.activateView("second"));

        assertSame(before, workbench.state());
        assertSame(parent, explorer.getParent().orElseThrow());
    }

    @Test
    void whenFactoryFailsThenPreservePreviousStateAndAllowNextTransition() {
        var definition = new WorkbenchDefinition(new WorkbenchKey("database", "main"),
                WorkbenchTopology.STANDARD, List.of(
                        new WorkbenchViewDefinition("first", LEFT_TOP, Set.of(LEFT_TOP), true),
                        new WorkbenchViewDefinition("second", LEFT_TOP, Set.of(LEFT_TOP), false)));
        var calls = new AtomicInteger();
        var workbench = new PacosWorkbench<Void>(definition, List.of(
                WorkbenchView.workspace("first", "First", Span::new, () -> explorer),
                WorkbenchView.workspace("second", "Second", Span::new, () -> {
                    if (calls.getAndIncrement() == 0) {
                        throw new IllegalStateException("Factory failed");
                    }
                    return editor;
                })));
        var before = workbench.state();

        assertThrows(IllegalStateException.class, () -> workbench.activateView("second"));
        assertSame(before, workbench.state());
        assertTrue(explorer.getParent().isPresent());

        workbench.activateView("second");
        assertTrue(editor.getParent().isPresent());
        assertTrue(explorer.getParent().isEmpty());
    }

    @Test
    void whenViewFactoryAttemptsNestedLayoutMutationThenRejectDuringTransition() {
        var definition = new WorkbenchDefinition(new WorkbenchKey("database", "main"),
                WorkbenchTopology.STANDARD, List.of(
                        new WorkbenchViewDefinition("first", LEFT_TOP, Set.of(LEFT_TOP), true),
                        new WorkbenchViewDefinition("second", RIGHT_TOP, Set.of(RIGHT_TOP), false)));
        var reference = new AtomicReference<PacosWorkbench<Void>>();
        var workbench = new PacosWorkbench<Void>(definition, List.of(
                WorkbenchView.workspace("first", "First", Span::new, () -> explorer),
                WorkbenchView.workspace("second", "Second", Span::new, () -> {
                    reference.get().hideView("first");
                    return editor;
                })));
        reference.set(workbench);

        assertThrows(IllegalStateException.class, () -> workbench.activateView("second"));

        assertEquals("first", workbench.state().activeViews().get(LEFT_TOP));
        assertTrue(explorer.getParent().isPresent());
        assertTrue(editor.getParent().isEmpty());
    }

    private PacosWorkbench<Void> standardWorkbench() {
        return new PacosWorkbench<>(standard, List.of(
                WorkbenchView.workspace("explorer", "Explorer", Span::new, () -> explorer),
                WorkbenchView.workspace("editor", "Editor", Span::new, () -> editor)));
    }

    @Test
    void whenOwningWindowClosesThenDisposeWorkbenchAndRemoveOwnerRegistration() {
        var workbench = standardWorkbench();
        DesktopWindow owner = mock(DesktopWindow.class);
        Registration registration = mock(Registration.class);
        when(owner.addCloseAction(any())).thenReturn(registration);

        workbench.bindToWindow(owner);
        ArgumentCaptor<Runnable> action = ArgumentCaptor.forClass(Runnable.class);
        verify(owner).addCloseAction(action.capture());

        action.getValue().run();

        assertTrue(explorer.getParent().isEmpty());
        assertTrue(editor.getParent().isEmpty());
        verify(registration).remove();
        assertThrows(IllegalStateException.class, () -> workbench.activateView("editor"));
    }

    @Test
    void whenSessionOwnerChangesThenRejectMutationsAndDisposeWithoutSaving() {
        var vaadin = mock(VaadinSession.class);
        var first = new UserSession(new UserDTO(8, "first", null));
        var second = new UserSession(new UserDTO(9, "second", null));
        var store = mock(WorkbenchStateStore.class);
        when(store.load(standard.key())).thenReturn(Optional.empty());
        when(vaadin.getAttribute(UserSession.class)).thenReturn(first);
        try (var sessions = mockStatic(VaadinSession.class)) {
            sessions.when(VaadinSession::getCurrent).thenReturn(vaadin);
            var workbench = PacosWorkbench.<Void>persisted(standard,
                    List.of(WorkbenchView.workspace("explorer", "Explorer", Span::new, () -> explorer),
                            WorkbenchView.workspace("editor", "Editor", Span::new, () -> editor)),
                    store, null, null);

            when(vaadin.getAttribute(UserSession.class)).thenReturn(second);

            assertThrows(IllegalStateException.class, () -> workbench.hideView("editor"));
            workbench.dispose();

            assertTrue(explorer.getParent().isEmpty());
            assertTrue(editor.getParent().isEmpty());
            verify(store).load(standard.key());
            verifyNoMoreInteractions(store);
        }
    }

    @Test
    void whenOwnerClosesDuringViewFactoryThenDisposeAfterTransitionWithoutPublishing() {
        var definition = new WorkbenchDefinition(new WorkbenchKey("database", "main"),
                WorkbenchTopology.STANDARD, List.of(
                        new WorkbenchViewDefinition("first", LEFT_TOP, Set.of(LEFT_TOP), true),
                        new WorkbenchViewDefinition("second", RIGHT_TOP, Set.of(RIGHT_TOP), false)));
        DesktopWindow owner = mock(DesktopWindow.class);
        Registration registration = mock(Registration.class);
        when(owner.addCloseAction(any())).thenReturn(registration);
        var closeAction = new AtomicReference<Runnable>();
        var workbench = new PacosWorkbench<Void>(definition, List.of(
                WorkbenchView.workspace("first", "First", Span::new, () -> explorer),
                WorkbenchView.workspace("second", "Second", Span::new, () -> {
                    closeAction.get().run();
                    return editor;
                })));
        workbench.bindToWindow(owner);
        ArgumentCaptor<Runnable> action = ArgumentCaptor.forClass(Runnable.class);
        verify(owner).addCloseAction(action.capture());
        closeAction.set(action.getValue());
        List<WorkbenchEvent> events = new ArrayList<>();
        workbench.addWorkbenchListener(events::add);

        workbench.activateView("second");
        workbench.dispose();

        assertTrue(explorer.getParent().isEmpty());
        assertTrue(editor.getParent().isEmpty());
        assertTrue(workbench.getChildren().findAny().isEmpty());
        assertTrue(events.isEmpty());
        verify(registration, times(1)).remove();
        assertThrows(IllegalStateException.class, () -> workbench.activateView("first"));
    }

    @Test
    void whenFactoryRequestsDisposalAndThrowsThenReleaseResourcesAndPreserveException() {
        var definition = new WorkbenchDefinition(new WorkbenchKey("database", "main"),
                WorkbenchTopology.STANDARD, List.of(
                        new WorkbenchViewDefinition("first", LEFT_TOP, Set.of(LEFT_TOP), true),
                        new WorkbenchViewDefinition("second", RIGHT_TOP, Set.of(RIGHT_TOP), false)));
        var reference = new AtomicReference<PacosWorkbench<Void>>();
        var failure = new IllegalArgumentException("Factory failed");
        var workbench = new PacosWorkbench<Void>(definition, List.of(
                WorkbenchView.workspace("first", "First", Span::new, () -> explorer),
                WorkbenchView.workspace("second", "Second", Span::new, () -> {
                    reference.get().dispose();
                    throw failure;
                })));
        reference.set(workbench);

        assertSame(failure, assertThrows(IllegalArgumentException.class,
                () -> workbench.activateView("second")));

        assertTrue(explorer.getParent().isEmpty());
        assertTrue(workbench.getChildren().findAny().isEmpty());
        assertThrows(IllegalStateException.class, () -> workbench.activateView("first"));
    }

    @Test
    void whenContextFactoryRequestsDisposalThenKeepNoContextComponents() {
        var definition = new WorkbenchDefinition(new WorkbenchKey("automata", "main"),
                WorkbenchTopology.EXTENDED, List.of(
                        new WorkbenchViewDefinition("form", RIGHT_CENTER, Set.of(RIGHT_CENTER), true)));
        var reference = new AtomicReference<PacosWorkbench<String>>();
        var nextForm = new Div();
        var workbench = new PacosWorkbench<String>(definition, List.of(
                WorkbenchView.contextual("form", "Form", Span::new, context -> {
                    if ("next".equals(context)) {
                        reference.get().dispose();
                        return nextForm;
                    }
                    return explorer;
                })), null, editor, "initial");
        reference.set(workbench);

        workbench.setContext("next");

        assertTrue(explorer.getParent().isEmpty());
        assertTrue(editor.getParent().isEmpty());
        assertTrue(nextForm.getParent().isEmpty());
        assertThrows(IllegalStateException.class, () -> workbench.setContext("initial"));
    }

    @Test
    void whenListenerDisposesWorkbenchThenStopRemainingEventDelivery() {
        var workbench = standardWorkbench();
        List<WorkbenchEvent> delivered = new ArrayList<>();
        workbench.addWorkbenchListener(event -> workbench.dispose());
        workbench.addWorkbenchListener(delivered::add);

        workbench.hideView("explorer");

        assertTrue(delivered.isEmpty());
        assertTrue(editor.getParent().isEmpty());
        assertThrows(IllegalStateException.class, () -> workbench.activateView("explorer"));
    }
}
