package org.pacos.common.view.action;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.html.Span;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ActionBarTest {

    private final ActionRegistry registry = new ActionRegistry();

    @Test
    void whenNoActionsThenHideBar() {
        var bar = new ActionBar(registry, ActionBar.Position.PREFIX);

        assertFalse(bar.isVisible());
        assertEquals(0, bar.getChildren().count());
    }

    @Test
    void whenSingleActionClickedThenInvokeRegisteredCommand() {
        var calls = new AtomicInteger();
        registry.register(new ComponentAction("save", "Save", calls::incrementAndGet));
        var bar = new ActionBar(registry, ActionBar.Position.SUFFIX);

        var button = buttons(bar).getFirst();
        assertEquals("Save", button.getText());
        button.click();

        assertEquals(1, calls.get());
    }

    @Test
    void whenMultiplePrefixActionsThenShowPrimaryAndOverflow() {
        registerTwo();
        var bar = new ActionBar(registry, ActionBar.Position.PREFIX);

        var buttons = buttons(bar);
        assertEquals(2, buttons.size());
        assertEquals("Save", buttons.getFirst().getText());
        assertTrue(buttons.getLast().hasClassName("pacos-action-overflow"));
    }

    @Test
    void whenMultipleSuffixActionsThenShowOnlyOverflow() {
        registerTwo();
        var bar = new ActionBar(registry, ActionBar.Position.SUFFIX);

        assertEquals(1, buttons(bar).size());
        assertTrue(buttons(bar).getFirst().hasClassName("pacos-action-overflow"));
    }

    @Test
    void whenPolicyChangesThenRefreshVisibilityAndEnabledState() {
        var visible = new AtomicBoolean(true);
        var enabled = new AtomicBoolean(false);
        registry.register(new ComponentAction("save", "Save", null, () -> new Span("icon"),
                visible::get, enabled::get, () -> {}));
        var bar = new ActionBar(registry, ActionBar.Position.PREFIX);

        assertFalse(buttons(bar).getFirst().isEnabled());
        assertNotNull(buttons(bar).getFirst().getIcon());
        enabled.set(true);
        bar.refresh();
        assertTrue(buttons(bar).getFirst().isEnabled());
        visible.set(false);
        bar.refresh();
        assertFalse(bar.isVisible());
        assertTrue(buttons(bar).isEmpty());
    }

    @Test
    void whenOverflowActionsRemovedThenReplaceMenuWithSingleButton() {
        registry.register(new ComponentAction("save", "Save", () -> {}));
        var registration = registry.register(new ComponentAction("close", "Close", () -> {}));
        var bar = new ActionBar(registry, ActionBar.Position.SUFFIX);
        registration.remove();

        bar.refresh();

        assertEquals(1, buttons(bar).size());
        assertEquals("Save", buttons(bar).getFirst().getText());
        assertFalse(buttons(bar).getFirst().hasClassName("pacos-action-overflow"));
    }

    @Test
    void whenPrefixActionIsIconOnlyThenHideTextAndRetainAccessibleLabel() {
        var calls = new AtomicInteger();
        registry.register(new ComponentAction("new", "New tab", "Open new directory tab",
                () -> new Span("+"), () -> true, () -> true, calls::incrementAndGet).asIconOnly());
        var bar = new ActionBar(registry, ActionBar.Position.PREFIX);

        var button = buttons(bar).getFirst();
        assertEquals("", button.getText());
        assertEquals("New tab", button.getElement().getAttribute("aria-label"));
        assertNotNull(button.getIcon());
        assertTrue(button.hasClassName("pacos-action-icon-only"));
        button.click();
        assertEquals(1, calls.get());
    }

    @Test
    void whenActionHasIconAndDefaultPresentationThenKeepLabelVisible() {
        registry.register(new ComponentAction("new", "New tab", null,
                () -> new Span("+"), () -> true, () -> true, () -> {}));
        var button = buttons(new ActionBar(registry, ActionBar.Position.PREFIX)).getFirst();

        assertEquals("New tab", button.getText());
        assertNotNull(button.getIcon());
        assertFalse(button.hasClassName("pacos-action-icon-only"));
    }

    @Test
    void whenIconOnlyActionHasNoIconThenRejectConfiguration() {
        var action = new ComponentAction("new", "New tab", () -> {});
        assertThrows(IllegalArgumentException.class, action::asIconOnly);
    }

    private void registerTwo() {
        registry.register(new ComponentAction("save", "Save", () -> {}));
        registry.register(new ComponentAction("close", "Close", () -> {}));
    }

    private List<Button> buttons(ActionBar bar) {
        return bar.getChildren().filter(Button.class::isInstance).map(Button.class::cast).toList();
    }
}
