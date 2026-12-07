package org.pacos.common.view.menu;

import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.SvgIcon;
import org.pacos.theme.PacosSvgIcon;
import com.vaadin.flow.component.icon.Icon;
import com.vaadin.flow.component.icon.IconFactory;
import com.vaadin.flow.component.icon.VaadinIcon;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.pacos.base.component.Color;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MenuItemBuilderTest {

    private MenuItemBuilder builder;
    private IconFactory iconFactory;
    private Icon icon;

    @BeforeEach
    void setup() {
        builder = new MenuItemBuilder();
        icon = VaadinIcon.MENU.create();
        iconFactory = () -> icon;
    }

    @Test
    @SuppressWarnings("java:S5738")
    void whenBuildWithColorThenColorSetOnIconAndTextShadow() {
        Span item = builder.withColor(Color.RED).withIconFactory(iconFactory).withLabel("Test Label").build();

        assertEquals(Color.RED.getColor(), icon.getColor());
        Span labelSpan = (Span) item.getChildren().filter(Span.class::isInstance).findFirst().orElse(null);
        assertNotNull(labelSpan);
        assertEquals("Test Label", labelSpan.getText());
        assertEquals("0px 0px 2px rgba(223, 12, 0,0.3)", labelSpan.getStyle().get("text-shadow"));
    }

    @Test
    void whenBuildWithIconFactoryThenIconAddedToSpan() {
        Span item = builder.withIconFactory(iconFactory).build();

        assertEquals(1,item.getChildren().count());
    }

    @Test
    void whenBuildWithLabelThenLabelSpanAdded() {
        Span item = builder.withLabel("Sample Label").build();

        Span labelSpan = (Span) item.getChildren().filter(Span.class::isInstance).findFirst().orElse(null);
        assertNotNull(labelSpan);
        assertEquals("Sample Label", labelSpan.getText());
    }

    @Test
    void whenBuildWithShortcutThenShortcutSpanAdded() {
        Span item = builder.withShortcut("Ctrl+S").build();

        Span shortcutSpan = (Span) item.getChildren()
                .filter(c -> c instanceof Span && ((Span) c).getText().equals("[Ctrl+S]"))
                .findFirst()
                .orElse(null);
        assertNotNull(shortcutSpan);
        assertTrue(shortcutSpan.getClassNames().contains("short_cut"));
    }

    @Test
    void whenBuildIconLabelAndShortcutThenKeepElementsInRowOrder() {
        Span item = builder.withIconFactory(iconFactory)
                .withLabel("Clone")
                .withShortcut("Ctrl+C")
                .build();

        var children = item.getChildren().toList();

        assertTrue(item.getClassNames().contains("menuitem"));
        assertEquals(3, children.size());
        assertSame(icon, children.get(0));
        assertEquals("Clone", assertInstanceOf(Span.class, children.get(1)).getText());
        Span shortcut = assertInstanceOf(Span.class, children.get(2));
        assertEquals("[Ctrl+C]", shortcut.getText());
        assertTrue(shortcut.getClassNames().contains("short_cut"));
    }

    @Test
    void whenBuildWithoutOptionalFieldsThenOnlyClassSet() {
        Span item = builder.build();

        assertTrue(item.getClassNames().contains("menuitem"));
        assertFalse(item.getChildren().findFirst().isPresent());
    }

    @Test
    void whenBuildSvgMenuItemThenPlaceIconBeforeLabel() {
        Span item = new MenuItemBuilder().withLabel("Open").withSvgIcon(PacosSvgIcon.EXTERNAL_LINK).build();
        assertEquals(2, item.getChildren().count());
        assertTrue(item.getChildren().findFirst().orElseThrow() instanceof SvgIcon);
    }
}
