package org.pacos.testsupport.architecture;

import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.dialog.Dialog;

import org.junit.jupiter.api.Test;
import org.pacos.base.window.OwnedDialogs;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class DialogLifecycleRulesTest {

    @Test
    void whenDirectOpenThenReject() {
        assertThrows(AssertionError.class, () -> verify(DirectOpen.class));
    }

    @Test
    void whenMethodReferenceThenReject() {
        assertThrows(AssertionError.class, () -> verify(MethodReference.class));
    }

    @Test
    void whenSetOpenedThenReject() {
        assertThrows(AssertionError.class, () -> verify(SetOpened.class));
    }

    @Test
    void whenManagedOpenThenAccept() {
        assertDoesNotThrow(() -> verify(ManagedOpen.class));
    }

    private static void verify(Class<?> type) {
        DialogLifecycleRules.verify(new ClassFileImporter().importClasses(type));
    }

    static class DirectOpen {
        void show(Dialog dialog) {
            dialog.open();
        }
    }

    static class MethodReference {
        Runnable show(Dialog dialog) {
            return dialog::open;
        }
    }

    static class SetOpened {
        void show(Dialog dialog) {
            dialog.setOpened(true);
        }
    }

    static class ManagedOpen {
        void show(Component owner, Dialog dialog) {
            OwnedDialogs.open(owner, dialog);
        }
    }
}
