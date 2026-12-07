package org.pacos.base.component.tab.document;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.shared.Registration;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReadOnlyDocumentTest {

    private final ReadOnlyDocument<String> document = new ReadOnlyDocument<>() {
        @Override
        public String key() {
            return "viewer";
        }

        @Override
        public Component title() {
            return new Span("Viewer");
        }

        @Override
        public String displayName() {
            return "Viewer";
        }

        @Override
        public Component content() {
            return null;
        }

        @Override
        public Registration addChangeListener(Runnable listener) {
            return () -> {};
        }
    };

    @Test
    void whenReadOnlyDocumentCreatedThenNeverRequireSaveConfirmation() {
        assertTrue(document.state().readOnly());
        assertFalse(document.state().requiresConfirmation());
        assertFalse(document.supportsSave());
        assertFalse(document.canSave());
    }

    @Test
    void whenSaveReadOnlyDocumentThenSkipPersistence() {
        assertEquals(SaveResult.Status.SKIPPED, document.save().toCompletableFuture().join().status());
    }

    @Test
    void whenOptionalCommandsRequestedThenRejectUnsupportedOperations() {
        assertFalse(document.canSaveAs());
        assertFalse(document.canRename());
        assertEquals(SaveResult.Status.PERMISSION_DENIED, document.saveAs().toCompletableFuture().join().status());
        assertEquals(SaveResult.Status.PERMISSION_DENIED, document.rename().toCompletableFuture().join().status());
    }

    @Test
    void whenReadOnlyDocumentLifecycleInvokedThenAllowPreparationAndClose() {
        assertTrue(document.preOpen().toCompletableFuture().join());
        assertTrue(document.prepare().toCompletableFuture().join());
        assertTrue(document.preClose().toCompletableFuture().join());
        assertTrue(document.canClose());
    }
}
