package org.pacos.common.view.action;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import com.vaadin.flow.shared.Registration;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ActionRegistryTest {

    @Test
    void whenRegisterActionsThenPreserveOrder() {
        ActionRegistry registry = new ActionRegistry();
        registry.register(new ComponentAction("save", "Save", () -> {}));
        registry.register(new ComponentAction("close", "Close", () -> {}));

        assertEquals("save", registry.actions().getFirst().id());
        assertEquals("close", registry.actions().getLast().id());
    }

    @Test
    void whenRegisterDuplicateThenRejectAction() {
        ActionRegistry registry = new ActionRegistry();
        ComponentAction action = new ComponentAction("save", "Save", () -> {});
        registry.register(action);

        assertThrows(IllegalArgumentException.class, () -> registry.register(action));
        assertEquals(1, registry.actions().size());
    }

    @Test
    void whenInvokeDisabledActionThenDoNotExecuteCommand() {
        ActionRegistry registry = new ActionRegistry();
        AtomicBoolean enabled = new AtomicBoolean(false);
        AtomicInteger calls = new AtomicInteger();
        registry.register(new ComponentAction("save", "Save", null, null,
                () -> true, enabled::get, calls::incrementAndGet));

        assertFalse(registry.invoke("save"));
        enabled.set(true);
        assertTrue(registry.invoke("save"));
        assertEquals(1, calls.get());
    }

    @Test
    void whenRemoveOldRegistrationThenKeepReplacement() {
        ActionRegistry registry = new ActionRegistry();
        Registration old = registry.register(new ComponentAction("save", "Save", () -> {}));
        old.remove();
        registry.register(new ComponentAction("save", "Save again", () -> {}));
        old.remove();

        assertEquals("Save again", registry.actions().getFirst().label());
    }

    @Test
    void whenRemoveChangeListenerThenStopNotifications() {
        ActionRegistry registry = new ActionRegistry();
        AtomicInteger calls = new AtomicInteger();
        Registration registration = registry.addChangeListener(calls::incrementAndGet);

        registry.refresh();
        registration.remove();
        registry.refresh();

        assertEquals(1, calls.get());
    }

    @Test
    void whenOldRegistrationRemovedAgainAfterRegisteringSameInstanceThenKeepAction() {
        var registry = new ActionRegistry();
        var action = new ComponentAction("save", "Save", () -> {});
        var old = registry.register(action);
        old.remove();
        var current = registry.register(action);

        old.remove();

        assertEquals(1, registry.actions().size());
        current.remove();
        assertTrue(registry.actions().isEmpty());
    }
}
