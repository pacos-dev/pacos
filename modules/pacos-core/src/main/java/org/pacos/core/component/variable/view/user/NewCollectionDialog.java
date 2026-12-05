package org.pacos.core.component.variable.view.user;

import java.util.Objects;
import java.util.function.Predicate;

import com.vaadin.flow.component.Key;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.data.value.ValueChangeMode;

/** Collects the name before creating a variable collection. */
public final class NewCollectionDialog extends Dialog {

    private final TextField name = new TextField("Collection name");
    private final Button create = new Button("Create");
    private final Button cancel = new Button("Cancel", event -> close());

    public NewCollectionDialog(Predicate<String> onCreate) {
        Objects.requireNonNull(onCreate, "onCreate");
        setHeaderTitle("New collection");
        setWidth("340px");
        setMaxWidth("calc(100vw - 32px)");
        setModal(true);
        setCloseOnOutsideClick(false);

        name.setWidthFull();
        name.setRequiredIndicatorVisible(true);
        name.setMaxLength(255);
        name.setValueChangeMode(ValueChangeMode.EAGER);
        name.setErrorMessage("Enter 3 to 255 characters");
        create.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        create.setEnabled(false);
        name.addValueChangeListener(event -> {
            boolean valid = isValidName(event.getValue());
            name.setInvalid(!event.getValue().isEmpty() && !valid);
            create.setEnabled(valid);
        });
        create.addClickListener(event -> {
            if (isValidName(name.getValue()) && onCreate.test(name.getValue().strip())) {
                close();
            }
        });
        name.addKeyPressListener(Key.ENTER, event -> {
            if (create.isEnabled()) {
                create.click();
            }
        });
        add(name);
        getFooter().add(cancel, create);
        addOpenedChangeListener(event -> {
            if (event.isOpened()) {
                name.focus();
            }
        });
    }

    Button getCreateButton() {
        return create;
    }

    Button getCancelButton() {
        return cancel;
    }

    static boolean isValidName(String value) {
        if (value == null) {
            return false;
        }
        int length = value.strip().length();
        return length >= 3 && length <= 255;
    }
}
