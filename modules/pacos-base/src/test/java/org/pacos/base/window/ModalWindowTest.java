package org.pacos.base.window;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.icon.SvgIcon;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.pacos.base.component.Theme;
import org.pacos.base.mock.VaadinMock;
import org.pacos.base.window.config.impl.ConfirmationWindowConfig;
import org.pacos.base.window.config.impl.ModalWindowConfig;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModalWindowTest {

    @BeforeEach
    void init() {
        VaadinMock.mockSystem();
    }

    @Test
    void whenCreateWindowThenContentIsTakenFromConfiguration() {
        ModalWindowConfig windowConfig = new ModalWindowConfig();
        windowConfig.setWarning(false);
        windowConfig.setContent(new VerticalLayout());
        //when
        ModalWindow modalWindow = new ModalWindow(windowConfig);
        //then
        assertEquals(windowConfig.getContent(), modalWindow.getContent().getChildren().findFirst().get());
    }

    @Test
    void whenCreateRegularModalThenDefaultWindowThemeIsRetained() {
        ModalWindow modalWindow = new ModalWindow(new ModalWindowConfig());

        assertTrue(modalWindow.getThemeNames().contains("app-dialog"));
        assertFalse(modalWindow.getThemeNames().contains(Theme.BLACK_WINDOW.getName()));
    }

    @Test
    void whenConfirmationHasOnlyPositiveWidthThenApplyWidth() {
        ConfirmationWindowConfig config = new ConfirmationWindowConfig(() -> true);
        config.getWindowState().withWidth(600).withHeight(0);

        ModalWindow window = new ModalWindow(config);

        assertEquals("600.0px", window.getWidth());
    }

    @Test
    void whenConfirmationHasOnlyPositiveHeightThenApplyHeight() {
        ConfirmationWindowConfig config = new ConfirmationWindowConfig(() -> true);
        config.getWindowState().withWidth(0).withHeight(300);

        ModalWindow window = new ModalWindow(config);

        assertEquals("300.0px", window.getHeight());
    }

    @Test
    void whenCreateWarningWindowThenThemIsAdded() {
        ModalWindowConfig windowConfig = new ModalWindowConfig();
        windowConfig.setContent(new VerticalLayout());
        windowConfig.setWarning(true);
        //when
        ModalWindow modalWindow = new ModalWindow(windowConfig);
        //then
        assertTrue(modalWindow.getThemeName().contains(Theme.BLACK_WINDOW.getName()));
        assertFalse(modalWindow.getThemeNames().contains("app-dialog"));
    }

    @Test
    void whenCreateWarningWindowThenSvgIconIsDisplayed() {
        ModalWindowConfig windowConfig = new ModalWindowConfig();
        windowConfig.setWarning(true);
        ModalWindow modalWindow = new ModalWindow(windowConfig);

        assertTrue(modalWindow.getContent().getChildren()
                .flatMap(Component::getChildren)
                .anyMatch(SvgIcon.class::isInstance));
    }
}
