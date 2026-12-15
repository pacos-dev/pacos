package org.pacos.core.system.view;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.page.Page;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.pacos.common.view.clipboard.ClipboardActions;

import java.io.Serializable;

import static org.mockito.Mockito.*;

class CouplerJSTest {

    private Page mockPage;
    private UI mockUI;

    @BeforeEach
    void setup() {
        mockUI = mock(UI.class);
        mockPage = mock(Page.class);
        when(mockUI.getPage()).thenReturn(mockPage);
    }

    @Test
    void whenInitializeScriptsThenExecuteJsForAllScripts() {
        try (MockedStatic<UI> mockedUI = Mockito.mockStatic(UI.class)) {
            //given
            mockedUI.when(UI::getCurrent).thenReturn(mockUI);
            //when
            PacosJS.initializeScripts();

            // then
            InOrder inOrder = inOrder(mockPage);

            inOrder.verify(mockPage).executeJs("window.dockDraggable()");
            inOrder.verify(mockPage).executeJs(eq("window.systemClock($0)"),any(Serializable.class));
        }
    }

    @Test
    void whenPasteToClipboardThenDelegateToSharedClipboardAction() {
        try (var clipboard = mockStatic(ClipboardActions.class)) {
            PacosJS.pasteToClipboard("Test Clipboard Value");

            clipboard.verify(() -> ClipboardActions.copy("Test Clipboard Value", "Copied to clipboard"));
        }
    }
}
