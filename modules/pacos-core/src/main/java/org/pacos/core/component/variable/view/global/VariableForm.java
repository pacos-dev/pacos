package org.pacos.core.component.variable.view.global;

import com.vaadin.flow.component.formlayout.FormLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.data.binder.Binder;
import com.vaadin.flow.data.binder.ValidationResult;
import com.vaadin.flow.data.binder.ValueContext;
import com.vaadin.flow.data.validator.AbstractValidator;
import com.vaadin.flow.data.validator.RegexpValidator;
import com.vaadin.flow.data.value.ValueChangeMode;
import com.vaadin.flow.shared.Registration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.BooleanSupplier;

import org.pacos.base.component.editor.ContentMode;
import org.pacos.base.component.editor.NativeCodeMirror;
import org.pacos.base.utils.component.ButtonUtils;
import org.pacos.base.utils.component.TextFieldUtils;
import org.pacos.base.utils.notification.NotificationUtils;
import org.pacos.core.component.variable.dto.SystemVariableDTO;
import org.pacos.core.component.variable.generator.DynamicJavaScriptException;
import org.pacos.core.component.variable.generator.DynamicJavaScriptRunner;
import org.pacos.core.component.variable.system.global.GlobalVariableSystem;

public class VariableForm extends VerticalLayout {

    private final Binder<SystemVariableDTO> binder;
    private final SystemVariableDTO dto;
    private final List<Runnable> listeners = new ArrayList<>();
    private final TextFieldUtils nameField;
    private final TextFieldUtils descriptionField;
    private final NativeCodeMirror transformClass;
    private transient Values baseline;
    private transient Values current;
    private long revision;
    private boolean loading;

    public VariableForm(GlobalVariableSystem system, SystemVariableDTO dto, BooleanSupplier editable) {
        this.binder = new Binder<>(SystemVariableDTO.class);
        this.dto = dto;
        this.setHeightFull();
        nameField = new TextFieldUtils("Variable name");
        nameField.setValueChangeMode(ValueChangeMode.EAGER);
        binder.forField(nameField)
                .withValidator(new AbstractValidator<>("Variable with this name already exists") {
                    @Override
                    public ValidationResult apply(String s, ValueContext valueContext) {
                        if (system.getSystemVariableProxy().isUnique(dto.getId(), s)) {
                            return ValidationResult.ok();
                        }
                        return ValidationResult.error("This name is already in use");
                    }
                })
                .asRequired()
                .withValidator(new RegexpValidator("Name must start with $ and can't contains white " +
                        "characters", "^(\\$)\\S*"))
                .bind(SystemVariableDTO::getName, SystemVariableDTO::setName);

        descriptionField = new TextFieldUtils("Description");
        descriptionField.setValueChangeMode(ValueChangeMode.EAGER);
        binder.forField(descriptionField).bind(SystemVariableDTO::getDescription, SystemVariableDTO::setDescription);


        transformClass = new NativeCodeMirror().withLanguage(ContentMode.JAVASCRIPT);
        transformClass.getElement().getStyle()
                .set("display", "block")
                .set("min-height", "180px")
                .set("height", "calc(100% - 90px)")
                .set("min-width", "0")
                .set("flex-shrink", "0")
                .set("overflow", "hidden")
                .set("box-sizing", "border-box")
                .set("border", "1px solid var(--pacos-border-color)")
                .set("border-radius", "var(--vaadin-radius-s)");
        binder.forField(transformClass)
                .bind(SystemVariableDTO::getJs, SystemVariableDTO::setJs);

        getStyle().set("min-height", "0").set("overflow-y", "auto");
        add(new FormLayout(nameField, descriptionField));
        add(transformClass);

        TextFieldUtils generationResult = new TextFieldUtils();
        generationResult.setEnabled(false);

        ButtonUtils testBtn = new ButtonUtils("Test").asPrimary().withClickListener(e -> {
            try {
                generationResult.setValue(DynamicJavaScriptRunner.runCode(transformClass.getValue()));
            } catch (DynamicJavaScriptException error) {
                NotificationUtils.error(error.getMessage());
            }
        });
        final FormLayout testLayout = new FormLayout(generationResult, testBtn);
        add(testLayout);

        binder.readBean(dto);
        baseline = values();
        current = baseline;
        binder.addValueChangeListener(event -> updateDraftState());
        nameField.setReadOnly(!editable.getAsBoolean());
        descriptionField.setReadOnly(!editable.getAsBoolean());
        transformClass.setEnabled(editable.getAsBoolean());
    }

    void prepareDraft() {
        updateDraftState();
    }

    public boolean isValid() {
        return binder.isValid();
    }

    SystemVariableDTO draft() {
        SystemVariableDTO draft = new SystemVariableDTO();
        draft.setId(dto.getId());
        return binder.writeBeanIfValid(draft) ? draft : null;
    }

    void markSaved(SystemVariableDTO saved) {
        dto.setName(saved.getName());
        dto.setDescription(saved.getDescription());
        dto.setJs(saved.getJs());
        baseline = Values.of(saved);
        current = values();
        notifyChanged();
    }

    void refreshPersisted(SystemVariableDTO persisted) {
        Values incoming = Values.of(persisted);
        if (incoming.equals(baseline)) {
            return;
        }
        boolean dirty = isDirty();
        dto.setName(persisted.getName());
        dto.setDescription(persisted.getDescription());
        dto.setJs(persisted.getJs());
        if (!dirty) {
            loading = true;
            try {
                binder.readBean(persisted);
                current = values();
            } finally {
                loading = false;
            }
        }
        baseline = incoming;
        revision++;
        notifyChanged();
    }

    boolean isDirty() {
        return !baseline.equals(current);
    }

    long revision() {
        return revision;
    }

    Registration addChangeListener(Runnable listener) {
        listeners.add(listener);
        return () -> listeners.remove(listener);
    }

    void focusEditor() {
        if (transformClass.isEnabled()) {
            transformClass.getElement().executeJs("requestAnimationFrame(() => { if (this.isConnected && this.getClientRects().length) this.editor?.focus(); })");
        }
    }

    private void updateDraftState() {
        if (loading) {
            return;
        }
        Values next = values();
        if (!next.equals(current)) {
            current = next;
            revision++;
            notifyChanged();
        }
    }

    private void notifyChanged() {
        List.copyOf(listeners).forEach(Runnable::run);
    }

    private Values values() {
        return new Values(nameField.getValue(), descriptionField.getValue(), transformClass.getValue());
    }

    private record Values(String name, String description, String js) {
        private static Values of(SystemVariableDTO dto) {
            return new Values(Objects.requireNonNullElse(dto.getName(), ""),
                    Objects.requireNonNullElse(dto.getDescription(), ""),
                    Objects.requireNonNullElse(dto.getJs(), ""));
        }
    }
}
