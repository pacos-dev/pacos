package org.pacos.theme;

import com.vaadin.flow.component.AttachEvent;
import com.vaadin.flow.component.ClickEvent;
import com.vaadin.flow.component.ComponentUtil;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.internal.PendingJavaScriptInvocation;
import com.vaadin.flow.server.VaadinSession;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.List;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

class AppearanceSelectorTest {

    @Test
    void whenReattachSelectorThenRestoreAndChangeAppearanceOnNewUi() {
        UI originalUi = createUi();
        UI refreshedUi = createUi();
        AppearanceSelector selector = new AppearanceSelector(originalUi);
        originalUi.add(selector);
        pendingInvocations(originalUi);

        originalUi.remove(selector);
        selector.getElement().getNode().removeFromTree();
        refreshedUi.add(selector);

        assertPreference(pendingInvocations(refreshedUi), "");
        assertTrue(pendingInvocations(originalUi).isEmpty());

        for (String preference : List.of("light", "dark", "system", "light")) {
            button(selector, preference).click();

            assertPreference(pendingInvocations(refreshedUi), preference);
            assertTrue(pendingInvocations(originalUi).isEmpty());
        }
    }

    @Test
    void whenSelectAppearanceOnLocalTargetThenKeepLocalTarget() {
        UI ui = createUi();
        Div target = new Div();
        AppearanceSelector selector = new AppearanceSelector(target);
        target.add(selector);
        ui.add(target);
        pendingInvocations(ui);

        button(selector, "light").click();

        List<PendingJavaScriptInvocation> invocations = pendingInvocations(ui);
        assertPreference(invocations, "light");
        assertEquals(target.getElement(), invocations.getFirst().getInvocation().getParameters().getLast());
    }

    @Test
    void whenCreateSelectorForUiThenDoNotCaptureOriginalUiInListeners() throws Exception {
        UI originalUi = createUi();
        AppearanceSelector selector = new AppearanceSelector(originalUi);
        for (var listener : ComponentUtil.getListeners(selector, AttachEvent.class)) {
            assertDoesNotCaptureUi(listener, originalUi);
        }
        for (String preference : List.of("light", "dark", "system")) {
            for (var listener : ComponentUtil.getListeners(button(selector, preference), ClickEvent.class)) {
                assertDoesNotCaptureUi(listener, originalUi);
            }
        }
    }

    private static void assertDoesNotCaptureUi(Object listener, UI ui) throws IllegalAccessException {
        for (Field field : listener.getClass().getDeclaredFields()) {
            if (!Modifier.isStatic(field.getModifiers())) {
                field.setAccessible(true);
                assertNotSame(ui, field.get(listener));
            }
        }
    }

    private static Button button(AppearanceSelector selector, String preference) {
        return selector.getChildren().filter(Button.class::isInstance)
                .map(Button.class::cast)
                .filter(button -> preference.equals(button.getElement().getAttribute("data-login-theme")))
                .findFirst().orElseThrow();
    }

    private static UI createUi() {
        UI ui = new UI();
        ui.getInternals().setSession(mock(VaadinSession.class));
        return ui;
    }

    private static List<PendingJavaScriptInvocation> pendingInvocations(UI ui) {
        ui.getInternals().getStateTree().runExecutionsBeforeClientResponse();
        return ui.getInternals().dumpPendingJavaScriptInvocations();
    }

    private static void assertPreference(List<PendingJavaScriptInvocation> invocations, String preference) {
        assertEquals(1, invocations.size());
        assertEquals(preference, invocations.getFirst().getInvocation().getParameters().get(1));
    }
}
