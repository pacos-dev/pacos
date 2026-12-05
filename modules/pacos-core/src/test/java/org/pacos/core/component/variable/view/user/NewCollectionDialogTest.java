package org.pacos.core.component.variable.view.user;

import java.util.function.Predicate;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.textfield.TextField;
import org.config.VaadinMock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class NewCollectionDialogTest {

    @BeforeEach
    void setUp() {
        VaadinMock.mockSystem();
    }

    @Test
    void whenNameHasMinimumLengthThenAccept() {
        assertTrue(NewCollectionDialog.isValidName("abc"));
    }

    @Test
    void whenNameHasMaximumLengthThenAccept() {
        assertTrue(NewCollectionDialog.isValidName("a".repeat(255)));
    }

    @Test
    void whenNameIsTooShortOrBlankThenReject() {
        assertFalse(NewCollectionDialog.isValidName("  ab  "));
        assertFalse(NewCollectionDialog.isValidName("   "));
        assertFalse(NewCollectionDialog.isValidName(null));
    }

    @Test
    void whenNameExceedsMaximumLengthThenReject() {
        assertFalse(NewCollectionDialog.isValidName("a".repeat(256)));
    }

    @Test
    void whenNameChangesThenUpdateCreateButtonAndValidation() {
        var dialog = new NewCollectionDialog(value -> true);
        var name = name(dialog);
        var create = button(dialog, "Create");

        assertFalse(create.isEnabled());
        name.setValue("ab");
        assertTrue(name.isInvalid());
        assertFalse(create.isEnabled());
        name.setValue("Valid name");
        assertFalse(name.isInvalid());
        assertTrue(create.isEnabled());
        name.clear();
        assertFalse(name.isInvalid());
        assertFalse(create.isEnabled());
    }

    @Test
    void whenCreateAcceptsNormalizedNameThenCloseDialog() {
        Predicate<String> callback = callback();
        when(callback.test("Collection")).thenReturn(true);
        var dialog = new NewCollectionDialog(callback);
        dialog.setOpened(true);
        name(dialog).setValue("  Collection  ");

        button(dialog, "Create").click();

        verify(callback).test("Collection");
        assertFalse(dialog.isOpened());
    }

    @Test
    void whenCreateRejectsNameThenKeepDialogOpen() {
        Predicate<String> callback = callback();
        var dialog = new NewCollectionDialog(callback);
        dialog.setOpened(true);
        name(dialog).setValue("Collection");

        button(dialog, "Create").click();

        verify(callback).test("Collection");
        assertTrue(dialog.isOpened());
    }

    @Test
    void whenCancelClickedThenCloseWithoutCreatingCollection() {
        Predicate<String> callback = callback();
        var dialog = new NewCollectionDialog(callback);
        dialog.setOpened(true);
        name(dialog).setValue("Collection");

        button(dialog, "Cancel").click();

        assertFalse(dialog.isOpened());
        verifyNoInteractions(callback);
    }

    private TextField name(NewCollectionDialog dialog) {
        return dialog.getChildren().filter(TextField.class::isInstance)
                .map(TextField.class::cast).findFirst().orElseThrow();
    }

    private Button button(NewCollectionDialog dialog, String label) {
        return dialog.getFooter().getChildren().filter(Button.class::isInstance)
                .map(Button.class::cast).filter(button -> label.equals(button.getText()))
                .findFirst().orElseThrow();
    }

    @SuppressWarnings("unchecked")
    private Predicate<String> callback() {
        return mock(Predicate.class);
    }
}
