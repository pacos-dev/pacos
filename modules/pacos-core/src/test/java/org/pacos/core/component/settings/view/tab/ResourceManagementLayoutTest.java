package org.pacos.core.component.settings.view.tab;

import java.util.ArrayList;
import java.util.List;

import com.vaadin.flow.component.textfield.IntegerField;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.pacos.base.component.setting.SettingsCloseDecision;
import org.pacos.core.component.settings.service.ResourceManagementService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ResourceManagementLayoutTest {

    private final ResourceManagementService service = mock(ResourceManagementService.class);
    private ResourceManagementLayout layout;
    private IntegerField limit;

    @BeforeEach
    void setUp() {
        when(service.maximumOpenTabs()).thenReturn(25);
        layout = new ResourceManagementLayout(service);
        limit = layout.getChildren().filter(IntegerField.class::isInstance)
                .map(IntegerField.class::cast).findFirst().orElseThrow();
    }

    @Test
    void whenLoadLayoutThenShowConfiguredLimitAndCleanState() {
        assertEquals(25, limit.getValue());
        assertFalse(layout.hasUnsavedChanges());
        assertEquals(1, limit.getMin());
        assertEquals(100, limit.getMax());
    }

    @Test
    void whenSaveValidDraftThenPersistAndClearDirtyState() {
        List<Boolean> states = new ArrayList<>();
        var registration = layout.addUnsavedChangesListener(states::add);
        limit.setValue(30);

        assertTrue(layout.requestPageClose(SettingsCloseDecision.SAVE).toCompletableFuture().join());

        verify(service).saveMaximumOpenTabs(30);
        assertFalse(layout.hasUnsavedChanges());
        assertEquals(List.of(false, true, false), states);
        registration.remove();
        limit.setValue(35);
        assertEquals(3, states.size());
    }

    @Test
    void whenDiscardDraftThenRestoreOriginalValueWithoutSaving() {
        limit.setValue(30);

        assertTrue(layout.requestPageClose(SettingsCloseDecision.DISCARD).toCompletableFuture().join());

        assertEquals(25, limit.getValue());
        assertFalse(layout.hasUnsavedChanges());
        verify(service, never()).saveMaximumOpenTabs(30);
    }

    @Test
    void whenSaveInvalidDraftThenKeepDirtyStateAndDoNotWrite() {
        limit.setValue(101);

        assertFalse(layout.canSaveChanges());
        assertFalse(layout.saveConfiguration());
        assertTrue(layout.hasUnsavedChanges());
        assertTrue(limit.isInvalid());
        verify(service, never()).saveMaximumOpenTabs(101);
    }

    @Test
    void whenPersistenceFailsThenKeepDraftAndRejectClose() {
        limit.setValue(40);
        doThrow(new IllegalStateException("failed")).when(service).saveMaximumOpenTabs(40);

        assertFalse(layout.requestPageClose(SettingsCloseDecision.SAVE).toCompletableFuture().join());

        assertTrue(layout.hasUnsavedChanges());
        assertEquals(40, limit.getValue());
    }

    @Test
    void whenDisposeThenRejectFurtherSaveAndDiscard() {
        limit.setValue(35);
        layout.dispose();

        assertFalse(layout.saveConfiguration());
        assertFalse(layout.requestPageClose(SettingsCloseDecision.DISCARD).toCompletableFuture().join());
        verify(service, never()).saveMaximumOpenTabs(35);
    }
}
