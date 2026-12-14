package org.pacos.core.component.menu;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Map;

import org.config.PluginManagerMock;
import org.config.VaadinMock;
import org.config.util.TestWindowConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.pacos.base.event.UISystem;
import org.pacos.base.window.DesktopWindow;
import org.pacos.core.component.plugin.manager.PluginState;

import com.vaadin.flow.component.Key;
import com.vaadin.flow.component.KeyDownEvent;
import com.vaadin.flow.component.html.Div;

class ApplicationsModalTest {

    private ApplicationsModal modal;

    @BeforeEach
    void init() {
        VaadinMock.mockSystem();
        PluginManagerMock.mockPluginResources(Map.of("testWindow", new TestWindowConfig()));
        this.modal = new ApplicationsModal(new PluginState());
        this.modal.open();
    }

    @Test
    void whenOpenApplicationModalThenResetFilters() {
        this.modal.searchField.setValue("test");
        this.modal.open();
        assertEquals("", this.modal.searchField.getValue());
    }

    @Test
    void whenOpenApplicationModalThenMoveToFront() {
        this.modal.searchField.setValue("test");
        assertDoesNotThrow(()->this.modal.open());
    }

    @Test
    void whenUserTypeEnterKeyAndFilterNotMatchAnyConfigThenDoNotRunAnyApplication() {
        KeyDownEvent event = mock(KeyDownEvent.class);
        when(event.getKey()).thenReturn(Key.ENTER);
        this.modal.searchField.setValue("glogg");
        this.modal.onKeyDownEvent(event);
        verifyNoInteractions(UISystem.getCurrent().getWindowManager());
    }

    @Test
    void whenUserTypeEnterKeyThenRunFirstApplicationOnTheList() {
        KeyDownEvent event = mock(KeyDownEvent.class);
        when(event.getKey()).thenReturn(Key.ENTER);
        DesktopWindow window = mock(DesktopWindow.class);
        when(UISystem.getCurrent().getWindowManager().showWindow(TestWindowConfig.class)).thenReturn(window);
        this.modal.onKeyDownEvent(event);
        verify(window).open();
        verify(window).moveToFront();
    }

    @Test
    void whenCloseApplicationModalThenReleaseTilesAndRejectStaleKeyboardAction() {
        var event = mock(KeyDownEvent.class);
        when(event.getKey()).thenReturn(Key.ENTER);

        modal.close();
        modal.searchField.setValue("test");
        modal.onKeyDownEvent(event);

        assertEquals(0, modal.getChildren()
                .filter(component -> component instanceof Div)
                .flatMap(component -> component.getChildren()).count());
        verifyNoInteractions(UISystem.getCurrent().getWindowManager());
    }
}
