package org.pacos.core.component.settings.view.tab;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.ComponentEventListener;
import com.vaadin.flow.component.DetachEvent;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.dialog.Dialog.OpenedChangeEvent;
import com.vaadin.flow.data.provider.SortDirection;
import com.vaadin.flow.data.renderer.ComponentRenderer;
import com.vaadin.flow.server.VaadinSession;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletionException;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.pacos.base.component.filepicker.FilePickerAccess;
import org.pacos.base.component.filepicker.FilePickerField;
import org.pacos.base.component.filepicker.FilePickerRoot;
import org.pacos.base.component.setting.SettingsCloseDecision;
import org.pacos.base.window.DesktopWindow;
import org.pacos.base.window.config.impl.ModalWindowConfig;
import org.pacos.base.window.shortcut.ShortcutType;
import org.pacos.common.view.grid.PacosEditableGrid;
import org.pacos.core.component.filepicker.service.FilePickerPolicyService;
import org.pacos.core.component.security.dto.RoleDTO;
import org.pacos.core.component.security.service.RoleService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class FilePickerLayoutTest {

    private FilePickerPolicyService policyService;
    private RoleService roleService;
    private FilePickerLayout layout;
    private PacosEditableGrid<?, ?> grid;

    @BeforeEach
    void setUp() {
        policyService = mock(FilePickerPolicyService.class);
        roleService = mock(RoleService.class);
        when(policyService.currentRoots()).thenReturn(List.of(
                new FilePickerRoot(".", FilePickerAccess.PERMIT_ALL)));
        when(roleService.loadAllRoles()).thenReturn(List.of());
        createLayout();
    }

    private void createLayout() {
        layout = new FilePickerLayout(policyService, roleService);
        grid = (PacosEditableGrid<?, ?>) layout.getChildren()
                .filter(PacosEditableGrid.class::isInstance).findFirst().orElseThrow();
        clearInvocations(policyService);
    }

    @Test
    void whenCreateLayoutThenLoadPolicyAndExposeCleanState() {
        assertEquals(1, grid.rows().size());
        assertFalse(layout.hasUnsavedChanges());
        assertTrue(layout.canSaveChanges());
        assertTrue(layout.supportsSharedCloseDecision());
        assertTrue(layout.requestPageClose().toCompletableFuture().join());
        assertTrue(FilePickerLayout.getSearchIndex().contains("permission"));
    }

    @Test
    void whenRemoveRowAndDiscardThenRestoreBaselineAndNotifyListener() {
        List<Boolean> states = new ArrayList<>();
        var registration = layout.addUnsavedChangesListener(states::add);
        removeFirstRow(grid);
        assertTrue(layout.hasUnsavedChanges());
        assertFalse(layout.requestPageClose().toCompletableFuture().join());
        assertTrue(layout.requestPageClose(SettingsCloseDecision.DISCARD).toCompletableFuture().join());
        assertFalse(layout.hasUnsavedChanges());
        assertEquals(1, grid.rows().size());
        assertEquals(List.of(false, true, false), states);
        registration.remove();
        removeFirstRow(grid);
        assertEquals(List.of(false, true, false), states);
        verifyNoInteractions(policyService);
    }

    @Test
    void whenRemoveRowAndSaveThenPersistPolicyAndClearDirtyState() {
        removeFirstRow(grid);
        assertTrue(layout.requestPageClose(SettingsCloseDecision.SAVE).toCompletableFuture().join());
        verify(policyService).save(List.of());
        assertFalse(layout.hasUnsavedChanges());
    }

    @Test
    void whenCancelCloseThenKeepUnsavedChanges() {
        removeFirstRow(grid);
        assertFalse(layout.requestPageClose(SettingsCloseDecision.CANCEL).toCompletableFuture().join());
        assertTrue(layout.hasUnsavedChanges());
        verifyNoInteractions(policyService);
    }

    @Test
    void whenDisposeThenRejectSharedCloseAndSaving() {
        layout.dispose();
        assertFalse(layout.canSaveChanges());
        assertFalse(layout.requestPageClose(SettingsCloseDecision.SAVE).toCompletableFuture().join());
        assertTrue(layout.requestPageClose().toCompletableFuture().join());
    }

    @Test
    void whenDiscardClosesDialogThenCloseEventsPreserveAcceptedDecision() {
        DesktopWindow dialog = configureConfirmationDialog();
        removeFirstRow(grid);
        var decision = layout.requestPageClose().toCompletableFuture();
        assertSame(decision, layout.requestPageClose().toCompletableFuture());
        assertFalse(decision.isDone());

        var opened = openedListener(dialog);
        var detached = detachListener(dialog);
        doAnswer(invocation -> {
            opened.onComponentEvent(new OpenedChangeEvent(dialog, false));
            detached.onComponentEvent(mock(DetachEvent.class));
            return null;
        }).when(dialog).shutDown();

        footerButton(dialog, "Discard").click();

        assertTrue(decision.join());
        assertFalse(layout.hasUnsavedChanges());
        verifyNoInteractions(policyService);
    }

    @Test
    void whenSaveFailsInDialogThenRetryCanPersistAndClose() {
        DesktopWindow dialog = configureConfirmationDialog();
        removeFirstRow(grid);
        var decision = layout.requestPageClose().toCompletableFuture();
        doThrow(new IllegalStateException("Save failed")).doNothing().when(policyService).save(List.of());
        Button save = footerButton(dialog, "Save and close");

        save.click();

        assertFalse(decision.isDone());
        assertTrue(layout.hasUnsavedChanges());
        verify(dialog, never()).shutDown();

        save.click();
        save.click();

        assertTrue(decision.join());
        assertFalse(layout.hasUnsavedChanges());
        verify(dialog).shutDown();
    }

    @Test
    void whenDialogOpensAndClosesWithoutAcceptingThenKeepDraft() {
        DesktopWindow dialog = configureConfirmationDialog();
        removeFirstRow(grid);
        var decision = layout.requestPageClose().toCompletableFuture();
        var opened = openedListener(dialog);
        when(dialog.isOpened()).thenReturn(true, false);

        opened.onComponentEvent(new OpenedChangeEvent(dialog, false));
        assertFalse(decision.isDone());
        opened.onComponentEvent(new OpenedChangeEvent(dialog, false));

        assertFalse(decision.join());
        assertTrue(layout.hasUnsavedChanges());
    }

    @Test
    void whenDialogDetachesWithoutAcceptingThenRejectClose() {
        DesktopWindow dialog = configureConfirmationDialog();
        removeFirstRow(grid);
        var decision = layout.requestPageClose().toCompletableFuture();

        detachListener(dialog).onComponentEvent(mock(DetachEvent.class));

        assertFalse(decision.join());
        assertTrue(layout.hasUnsavedChanges());
    }

    @Test
    void whenDisposedWithPendingConfirmationThenRejectClose() {
        DesktopWindow dialog = configureConfirmationDialog();
        removeFirstRow(grid);
        var decision = layout.requestPageClose().toCompletableFuture();

        layout.dispose();
        footerButton(dialog, "Save and close").click();

        assertFalse(decision.join());
        verifyNoInteractions(policyService);
    }

    @Test
    void whenOpeningDialogFailsThenCompleteExceptionally() {
        DesktopWindow owner = mock(DesktopWindow.class);
        IllegalStateException failure = new IllegalStateException("Open failed");
        when(owner.addWindow(any(ModalWindowConfig.class))).thenThrow(failure);
        layout.setWindowOwner(owner);
        removeFirstRow(grid);

        var decision = layout.requestPageClose().toCompletableFuture();

        assertSame(failure, assertThrows(CompletionException.class, decision::join).getCause());
    }

    @Test
    void whenDialogShutdownFailsThenCompleteExceptionally() {
        DesktopWindow dialog = configureConfirmationDialog();
        IllegalStateException failure = new IllegalStateException("Close failed");
        doThrow(failure).when(dialog).shutDown();
        removeFirstRow(grid);
        var decision = layout.requestPageClose().toCompletableFuture();

        footerButton(dialog, "Discard").click();

        assertSame(failure, assertThrows(CompletionException.class, decision::join).getCause());
    }

    @Test
    void whenInvalidDirectoryIsEditedThenRejectCloseUntilCorrected() {
        UI ui = new UI();
        ui.getInternals().setSession(mock(VaadinSession.class));
        ui.add(layout);
        editFirstRow(grid);
        ui.getInternals().getStateTree().runExecutionsBeforeClientResponse();
        FilePickerField directory = (FilePickerField) grid.getColumns().getFirst().getEditorComponent();
        for (String invalid : List.of(" ", "invalid\0path")) {
            directory.setValue(invalid);
            assertFalse(layout.requestPageClose(SettingsCloseDecision.SAVE).toCompletableFuture().join());
        }
        verifyNoInteractions(policyService);

        directory.setValue("./");

        assertTrue(layout.requestPageClose(SettingsCloseDecision.SAVE).toCompletableFuture().join());
        verify(policyService).save(List.of(new FilePickerRoot("./", FilePickerAccess.PERMIT_ALL)));
    }

    @Test
    void whenSaveShortcutIsPressedThenPersistPolicy() {
        removeFirstRow(grid);
        layout.onShortCutDetected(ShortcutType.DELETE);
        verifyNoInteractions(policyService);

        layout.onShortCutDetected(ShortcutType.SAVE);

        verify(policyService).save(List.of());
        assertFalse(layout.hasUnsavedChanges());
    }

    @Test
    void whenCloseDecisionIsNullOrPageIsCleanThenDoNotSave() {
        assertFalse(layout.requestPageClose(null).toCompletableFuture().join());
        assertTrue(layout.requestPageClose(SettingsCloseDecision.SAVE).toCompletableFuture().join());
        verifyNoInteractions(policyService);
    }

    @Test
    void whenSortingRoleColumnThenUseRoleNamesAndPermitAllLabel() {
        when(roleService.loadAllRoles()).thenReturn(List.of(role(1, "Zebra"), role(2, "Alpha")));
        when(policyService.currentRoots()).thenReturn(List.of(
                new FilePickerRoot(".", Set.of(1, 2)),
                new FilePickerRoot("./", FilePickerAccess.PERMIT_ALL)));
        createLayout();

        assertRoleRestrictedRowSortsFirst(grid);
    }

    @Test
    void whenDeleteRowButtonAndSaveAreClickedThenPersistRemoval() {
        deleteButtonForFirstRow(grid).click();
        assertTrue(layout.hasUnsavedChanges());

        layout.getChildren().flatMap(Component::getChildren)
                .filter(Button.class::isInstance)
                .map(Button.class::cast)
                .filter(button -> "Save".equals(button.getText()))
                .findFirst().orElseThrow().click();

        verify(policyService).save(List.of());
        assertFalse(layout.hasUnsavedChanges());
    }

    private static RoleDTO role(int id, String label) {
        RoleDTO role = new RoleDTO();
        role.setId(id);
        role.setLabel(label);
        return role;
    }

    private static <R, K> void assertRoleRestrictedRowSortsFirst(PacosEditableGrid<R, K> grid) {
        List<R> rows = grid.rows();
        var comparator = grid.getColumns().get(1).getComparator(SortDirection.ASCENDING);
        assertTrue(comparator.compare(rows.getFirst(), rows.getLast()) < 0);
    }

    private static <R, K> Button deleteButtonForFirstRow(PacosEditableGrid<R, K> grid) {
        var renderer = (ComponentRenderer<?, R>) grid.getColumns().get(2).getRenderer();
        return (Button) renderer.createComponent(grid.rows().getFirst());
    }

    private DesktopWindow configureConfirmationDialog() {
        DesktopWindow owner = mock(DesktopWindow.class);
        DesktopWindow dialog = mock(DesktopWindow.class, RETURNS_DEEP_STUBS);
        when(dialog.getFooter()).thenReturn(new Dialog().getFooter());
        when(owner.addWindow(any(ModalWindowConfig.class))).thenAnswer(invocation -> {
            ModalWindowConfig config = invocation.getArgument(0);
            config.getWindowState().apply(dialog);
            return dialog;
        });
        layout.setWindowOwner(owner);
        return dialog;
    }

    private static Button footerButton(DesktopWindow dialog, String label) {
        return dialog.getFooter().getElement().getChildren()
                .flatMap(element -> element.getComponent().stream())
                .filter(Button.class::isInstance)
                .map(Button.class::cast)
                .filter(button -> label.equals(button.getText()))
                .findFirst().orElseThrow();
    }

    private static ComponentEventListener<OpenedChangeEvent> openedListener(DesktopWindow dialog) {
        ArgumentCaptor<ComponentEventListener<OpenedChangeEvent>> listener = ArgumentCaptor.captor();
        verify(dialog).addOpenedChangeListener(listener.capture());
        return listener.getValue();
    }

    private static ComponentEventListener<DetachEvent> detachListener(DesktopWindow dialog) {
        ArgumentCaptor<ComponentEventListener<DetachEvent>> listener = ArgumentCaptor.captor();
        verify(dialog).addDetachListener(listener.capture());
        return listener.getValue();
    }

    private static <R, K> void editFirstRow(PacosEditableGrid<R, K> grid) {
        grid.getEditor().editItem(grid.rows().getFirst());
    }

    private static <R, K> void removeFirstRow(PacosEditableGrid<R, K> grid) {
        grid.select(grid.rows().getFirst());
        assertTrue(grid.deleteSelectedRows(true));
    }
}
