package org.pacos.testsupport.architecture;

import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.vaadin.flow.component.UI;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class UiOwnershipRulesTest {

    @Test
    void whenClassStoresUiThenReject() {
        var classes = new ClassFileImporter().importClasses(Captured.class);
        assertThrows(AssertionError.class, () -> UiOwnershipRules.verify(classes, Set.of()));
    }

    @Test
    void whenClassResolvesUiDynamicallyThenAccept() {
        var classes = new ClassFileImporter().importClasses(Dynamic.class);
        assertDoesNotThrow(() -> UiOwnershipRules.verify(classes, Set.of()));
    }

    @Test
    void whenFieldHasExplicitLifecycleExceptionThenAccept() {
        var classes = new ClassFileImporter().importClasses(Captured.class);
        assertDoesNotThrow(() -> UiOwnershipRules.verify(classes, Set.of(Captured.class.getName() + ".ui")));
    }

    @Test
    void whenClassStoresUiInContainerThenReject() {
        var classes = new ClassFileImporter().importClasses(Container.class);
        assertThrows(AssertionError.class, () -> UiOwnershipRules.verify(classes, Set.of()));
    }

    @Test
    void whenLambdaCapturesUiThenReject() {
        var classes = new ClassFileImporter().importClasses(CapturedLambda.class);
        assertThrows(AssertionError.class, () -> UiOwnershipRules.verify(classes, Set.of()));
    }

    @Test
    void whenLambdaReceivesUiAsArgumentThenAccept() {
        var classes = new ClassFileImporter().importClasses(UiArgument.class);
        assertDoesNotThrow(() -> UiOwnershipRules.verify(classes, Set.of()));
    }

    @Test
    void whenMethodReferenceCapturesUiThenReject() {
        var classes = new ClassFileImporter().importClasses(UiReference.class);
        assertThrows(AssertionError.class, () -> UiOwnershipRules.verify(classes, Set.of()));
    }

    static class UiArgument {
        Consumer<UI> create() {
            return ui -> ui.push();
        }
    }

    static class UiReference {
        Runnable create(UI ui) {
            return ui::push;
        }
    }

    static class CapturedLambda {
        Runnable create(UI ui) {
            return () -> ui.push();
        }
    }

    static class Container {
        private final AtomicReference<UI> ui = new AtomicReference<>();
    }

    static class Captured {
        private UI ui;
    }

    static class Dynamic {
        UI resolve() {
            return UI.getCurrent();
        }
    }
}
