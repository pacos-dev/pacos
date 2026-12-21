package org.pacos.core.system.view;

import com.vaadin.flow.component.HasComponents;
import com.vaadin.flow.dom.Element;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.pacos.theme.PacosStyle;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BackgroundTest {

    @ParameterizedTest
    @CsvSource({
            "img/wallpaper/3.jpeg, img/wallpaper/3.jpeg, false",
            "img/wallpaper/signature.svg, img/wallpaper/9.jpeg, false",
            "img/wallpaper/signature.jpeg, img/wallpaper/9.jpeg, false",
            "wikimedia:picture-of-the-day, img/wallpaper/9.jpeg, true",
            "https://bing.biturl.top/?resolution=1920x1080&format=image&index=0, img/wallpaper/9.jpeg, true"
    })
    void whenConfiguringWallpaperThenSetInitialImageAndDailyMode(
            String location, String expectedImage, boolean daily) {
        HasComponents component = mock(HasComponents.class);
        Element element = spy(new Element("div"));
        when(component.getElement()).thenReturn(element);

        Background.configure(component, location);

        assertEquals("url(" + expectedImage + ")", element.getStyle().get("background-image"));
        assertTrue(element.getClassList().contains(PacosStyle.BACKGROUND.getStyle()));
        verify(element).executeJs(anyString(), eq(daily));
    }
}
