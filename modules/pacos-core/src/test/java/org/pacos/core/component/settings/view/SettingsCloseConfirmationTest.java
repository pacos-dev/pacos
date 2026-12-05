package org.pacos.core.component.settings.view;

import com.vaadin.flow.component.ComponentEventListener;
import com.vaadin.flow.component.DetachEvent;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.html.Paragraph;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.pacos.base.component.setting.SettingsCloseDecision;
import org.pacos.base.window.DesktopWindow;
import org.pacos.base.window.WindowHeader;
import org.pacos.base.window.config.impl.ModalWindowConfig;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SettingsCloseConfirmationTest {

    private final DesktopWindow owner = mock(DesktopWindow.class);
    private final DesktopWindow dialog = mock(DesktopWindow.class);
    private final Dialog footerHost = new Dialog();
    private final SettingsCloseConfirmation confirmation = new SettingsCloseConfirmation(owner);
    private ModalWindowConfig config;
    private ComponentEventListener<Dialog.OpenedChangeEvent> openedListener;
    private ComponentEventListener<DetachEvent> detachListener;

    @BeforeEach
    void init() {
        var header = mock(WindowHeader.class);
        when(header.getMinimizeBtn()).thenReturn(new Button());
        when(header.getExpandBtn()).thenReturn(new Button());
        when(header.getCloseBtn()).thenReturn(new Button());
        when(dialog.getWindowHeader()).thenReturn(header);
        when(dialog.getFooter()).thenReturn(footerHost.getFooter());
        when(owner.addWindow(any(ModalWindowConfig.class))).thenAnswer(invocation -> {
            config = invocation.getArgument(0);
            config.getWindowState().apply(dialog);
            return dialog;
        });
        doAnswer(invocation -> {
            openedListener = invocation.getArgument(0);
            return null;
        }).when(dialog).addOpenedChangeListener(any());
        doAnswer(invocation -> {
            detachListener = invocation.getArgument(0);
            return null;
        }).when(dialog).addDetachListener(any());
    }

    @Test
    void whenSaveIsUnavailableThenDisableSaveButAllowDiscard() {
        confirmation.request(false);

        assertEquals("Unsaved changes", config.title());
        assertTrue(config.isWarning());
        assertEquals("There are unsaved changes in multiple settings pages. Save all changes before closing?",
                message());
        assertFalse(save().isEnabled());
        assertTrue(discard().isEnabled());
    }

    @Test
    void whenSaveClickedThenCompleteSaveEvenIfShutdownClosesDialog() {
        var result = request();
        assertTrue(save().isEnabled());
        doAnswer(invocation -> {
            notifyOpened(false);
            notifyDetached();
            return null;
        }).when(dialog).shutDown();

        save().click();

        assertEquals(SettingsCloseDecision.SAVE, result.join());
        verify(dialog).shutDown();
    }

    @Test
    void whenDiscardClickedThenCompleteDiscardOnlyOnce() {
        var result = request();

        discard().click();
        save().click();

        assertEquals(SettingsCloseDecision.DISCARD, result.join());
        verify(dialog).shutDown();
    }

    @Test
    void whenDialogOpenedThenKeepDecisionPendingUntilClosed() {
        var result = request();

        notifyOpened(true);
        assertFalse(result.isDone());
        notifyOpened(false);

        assertEquals(SettingsCloseDecision.CANCEL, result.join());
        verify(dialog, never()).shutDown();
    }

    @Test
    void whenDialogDetachedThenCancelAndIgnoreLateClick() {
        var result = request();

        notifyDetached();
        discard().click();

        assertEquals(SettingsCloseDecision.CANCEL, result.join());
        verify(dialog, never()).shutDown();
    }

    @Test
    void whenShutdownFailsThenCompleteExceptionally() {
        var result = request();
        var error = new IllegalStateException("Shutdown failed");
        doThrow(error).when(dialog).shutDown();

        discard().click();

        assertSame(error, assertThrows(CompletionException.class, result::join).getCause());
    }

    private CompletableFuture<SettingsCloseDecision> request() {
        return confirmation.request(true).toCompletableFuture();
    }

    private void notifyOpened(boolean opened) {
        var event = mock(Dialog.OpenedChangeEvent.class);
        when(event.isOpened()).thenReturn(opened);
        openedListener.onComponentEvent(event);
    }

    private void notifyDetached() {
        detachListener.onComponentEvent(mock(DetachEvent.class));
    }

    private String message() {
        return ((Paragraph) config.getContent().getComponentAt(0)).getText();
    }

    private Button save() {
        return button("Save all and close");
    }

    private Button discard() {
        return button("Discard all");
    }

    private Button button(String text) {
        return footerHost.getFooter().getElement().getChildren()
                .flatMap(element -> element.getComponent().stream())
                .filter(Button.class::isInstance)
                .map(Button.class::cast)
                .filter(button -> text.equals(button.getText()))
                .findFirst().orElseThrow();
    }
}
