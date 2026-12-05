package org.pacos.theme;

import com.vaadin.flow.component.icon.VaadinIcon;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PacosThemeContractTest {

    @Test
    void whenButtonVariantsRequestedThenReturnCssNames() {
        assertEquals("menu-btn", PacosButtonVariant.MENU_BTN.getVariantName());
        assertEquals("grid-action", PacosButtonVariant.GRID_ACTION.getVariantName());
        assertEquals("grid-button", PacosButtonVariant.GRID_BUTTON.getVariantName());
        assertEquals("danger", PacosButtonVariant.DANGER.getVariantName());
        assertEquals("neutral", PacosButtonVariant.NEUTRAL.getVariantName());
    }

    @Test
    void whenDropdownPlusRequestedThenProvidePackagedIcon() {
        assertNotNull(PacosSvgIcon.class.getClassLoader().getResource("META-INF/resources/icons/plus-dropdown.svg"));
        assertEquals("/icons/plus-dropdown.svg", PacosSvgIcon.PLUS_DROPDOWN.createImage("Create").getSrc());
    }

    @Test
    void whenLayoutVariantsRequestedThenReturnCssNames() {
        assertEquals("surface", PacosLayoutVariant.SURFACE.getVariantName());
        assertEquals("inline-form", PacosLayoutVariant.INLINE_FORM.getVariantName());
    }

    @Test
    void whenIconVariantAppliedThenAddThemeName() {
        var icon = VaadinIcon.INFO_CIRCLE.create();
        assertEquals("red-circle", PacosIconVariant.RED_CIRCLE.getVariantName());
        PacosIconVariant.RED_CIRCLE.applyTo(icon);
        assertTrue(icon.getElement().getThemeList().contains("red-circle"));
    }

    @Test
    void whenMenuVariantsRequestedThenReturnCssNames() {
        assertEquals("menu-compact", PacosMenuBarVariant.COMPACT.getVariantName());
        assertEquals("menu-action", PacosMenuItemVariant.ACTION.getVariantName());
        assertEquals("menu-destructive", PacosMenuItemVariant.DESTRUCTIVE.getVariantName());
    }

    @Test
    void whenOtherVariantsRequestedThenReturnCssNames() {
        assertEquals("dock", PacosPopoverVariant.DOCK.getVariantName());
        assertEquals("neutral", PacosTabsVariant.NEUTRAL.getVariantName());
        assertEquals("brand-progress", ProgressBarTheme.BRAND_PROGRESS.getVariantName());
    }

    @Test
    void whenStylesRequestedThenReturnCssClasses() {
        assertEquals("background", PacosStyle.BACKGROUND.getStyle());
        assertEquals("menu-system", PacosStyle.MENU_SYSTEM.getStyle());
        assertEquals("menu-actions", PacosStyle.MENU_ACTIONS.getStyle());
        assertEquals("settings-background-grid", PacosStyle.SETTINGS_BACKGROUND_GRID.getStyle());
    }

    @Test
    void whenTopMenuClassesRequestedThenReturnCssClasses() {
        assertEquals("board", TopMenuClass.BOARD.getName());
        assertEquals("app_icon", TopMenuClass.ICON_TILE.getName());
        assertEquals("appicon", TopMenuClass.ICON_IMAGE.getName());
        assertEquals("title", TopMenuClass.TITLE.getName());
        assertEquals("blink-image", TopMenuClass.BLINK_IMAGE.getName());
    }
}
