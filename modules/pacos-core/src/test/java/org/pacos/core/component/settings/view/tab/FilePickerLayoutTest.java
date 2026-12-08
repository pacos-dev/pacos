package org.pacos.core.component.settings.view.tab;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.pacos.base.component.filepicker.FilePickerAccess;
import org.pacos.base.component.filepicker.FilePickerRoot;
import org.pacos.base.component.setting.SettingsCloseDecision;
import org.pacos.common.view.grid.PacosEditableGrid;
import org.pacos.core.component.filepicker.service.FilePickerPolicyService;
import org.pacos.core.component.security.service.RoleService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.clearInvocations;

class FilePickerLayoutTest {

    private FilePickerPolicyService policyService;
    private FilePickerLayout layout;
    private PacosEditableGrid<?, ?> grid;

    @BeforeEach
    void setUp() {
        policyService = mock(FilePickerPolicyService.class);
        RoleService roleService = mock(RoleService.class);
        when(policyService.currentRoots()).thenReturn(List.of(
                new FilePickerRoot(".", FilePickerAccess.PERMIT_ALL)));
        when(roleService.loadAllRoles()).thenReturn(List.of());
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

    private static <R, K> void removeFirstRow(PacosEditableGrid<R, K> grid) {
        grid.select(grid.rows().getFirst());
        assertTrue(grid.deleteSelectedRows(true));
    }
}
