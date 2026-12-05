package org.pacos.core.system.theme;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.icon.SvgIcon;
import org.pacos.theme.PacosSvgIcon;
import com.vaadin.flow.dom.Element;
import com.vaadin.flow.dom.Style;

class ThemeManagerTest {

    @Test
    void whenThemeIsDarkThenChangeToLight(){
        UI mockUi = mock(UI.class);
        UI.setCurrent(mockUi);
        when(mockUi.getElement()).thenReturn(mock(Element.class));
        Style style = mock(Style.class);
        when(mockUi.getElement().getStyle()).thenReturn(style);
        when(style.get("color-scheme")).thenReturn("dark");
        Button button = new Button(PacosSvgIcon.MOON.create());
        ThemeManager.changeTheme(button);
        assertEquals(PacosSvgIcon.SUN.create().getSrc(), ((SvgIcon) button.getIcon()).getSrc());
        verify(style).set("color-scheme","light");
    }

    @Test
    void whenThemeIsLightThenChangeToDark(){
        UI mockUi = mock(UI.class);
        UI.setCurrent(mockUi);
        when(mockUi.getElement()).thenReturn(mock(Element.class));
        Style style = mock(Style.class);
        when(mockUi.getElement().getStyle()).thenReturn(style);
        when(style.get("color-scheme")).thenReturn("light");
        Button button = new Button(PacosSvgIcon.SUN.create());
        ThemeManager.changeTheme(button);
        assertEquals(PacosSvgIcon.MOON.create().getSrc(), ((SvgIcon) button.getIcon()).getSrc());
        verify(style).set("color-scheme","dark");
    }
}