package org.pacos.testsupport.architecture;

import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.vaadin.flow.component.UI;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class UiOwnershipRulesTest {

    @Test
    void whenClassStoresUiThenReject() {
        assertNull(new Captured().owner());
        var classes = new ClassFileImporter().importClasses(Captured.class);
        Set<String> exceptions = Set.of();
        assertThrows(AssertionError.class, () -> UiOwnershipRules.verify(classes, exceptions));
    }

    @Test
    void whenClassResolvesUiDynamicallyThenAccept() {
        var classes = new ClassFileImporter().importClasses(Dynamic.class);
        Set<String> exceptions = Set.of();
        assertDoesNotThrow(() -> UiOwnershipRules.verify(classes, exceptions));
    }

    @Test
    void whenFieldHasExplicitLifecycleExceptionThenAccept() {
        assertNull(new Captured().owner());
        var classes = new ClassFileImporter().importClasses(Captured.class);
        Set<String> exceptions = Set.of(Captured.class.getName() + ".ui");
        assertDoesNotThrow(() -> UiOwnershipRules.verify(classes, exceptions));
    }

    @Test
    void whenClassStoresUiInContainerThenReject() {
        assertNull(new Container().owner());
        var classes = new ClassFileImporter().importClasses(Container.class);
        Set<String> exceptions = Set.of();
        assertThrows(AssertionError.class, () -> UiOwnershipRules.verify(classes, exceptions));
    }

    @Test
    void whenLambdaCapturesUiThenReject() {
        var classes = new ClassFileImporter().importClasses(CapturedLambda.class);
        Set<String> exceptions = Set.of();
        assertThrows(AssertionError.class, () -> UiOwnershipRules.verify(classes, exceptions));
    }

    @Test
    void whenLambdaReceivesUiAsArgumentThenAccept() {
        var classes = new ClassFileImporter().importClasses(UiArgument.class);
        Set<String> exceptions = Set.of();
        assertDoesNotThrow(() -> UiOwnershipRules.verify(classes, exceptions));
    }

    @Test
    void whenMethodReferenceCapturesUiThenReject() {
        var classes = new ClassFileImporter().importClasses(UiReference.class);
        Set<String> exceptions = Set.of();
        assertThrows(AssertionError.class, () -> UiOwnershipRules.verify(classes, exceptions));
    }

    static class UiArgument {
        Consumer<UI> create() {
            return UI::push;
        }
    }

    static class UiReference {
        Runnable create(UI ui) {
            return ui::push;
        }
    }

    static class CapturedLambda {
        Runnable create(UI ui) {
            return () -> {
                if (ui.isAttached()) {
                    ui.push();
                }
            };
        }
    }

    static class Container {
        private final AtomicReference<UI> ui = new AtomicReference<>();

        UI owner() {
            return ui.get();
        }
    }

    static class Captured {
        private UI ui;

        UI owner() {
            return ui;
        }
    }

    static class Dynamic {
        UI resolve() {
            return UI.getCurrent();
        }
    }
}
