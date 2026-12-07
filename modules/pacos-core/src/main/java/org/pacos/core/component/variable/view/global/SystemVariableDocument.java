package org.pacos.core.component.variable.view.global;

import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.shared.Registration;
import org.pacos.base.component.tab.document.DocumentState;
import org.pacos.base.component.tab.document.EditorDocument;
import org.pacos.base.component.tab.document.SaveResult;
import org.pacos.base.session.UserSession;
import org.pacos.core.component.variable.VariablePermissions;
import org.pacos.core.component.variable.dto.SystemVariableDTO;
import org.pacos.core.component.variable.system.global.GlobalVariableEvent;
import org.pacos.core.component.variable.system.global.GlobalVariableSystem;

/** Adapts the system variable form to the shared editor lifecycle. */
final class SystemVariableDocument implements EditorDocument<Integer> {

    private final GlobalVariableSystem system;
    private final SystemVariableDTO variable;
    private final Integer key;
    private final VariableForm form;
    private final Span title;

    SystemVariableDocument(GlobalVariableSystem system, SystemVariableDTO variable) {
        this.system = system;
        this.variable = variable;
        key = Objects.requireNonNull(variable.getId(), "persisted variable ID");
        title = new Span(variable.getName());
        form = new VariableForm(system, variable, this::canEdit);
    }

    private boolean canEdit() {
        return UserSession.getCurrent().hasPermission(VariablePermissions.EDIT_GLOBAL_VARIABLE);
    }

    @Override
    public Integer key() {
        return key;
    }

    @Override
    public Component title() {
        return title;
    }

    @Override
    public String displayName() {
        return title.getText();
    }

    @Override
    public Component content() {
        return form;
    }

    @Override
    public DocumentState state() {
        return new DocumentState(form.revision(), form.isDirty(), !canEdit(), false, false);
    }

    @Override
    public Registration addChangeListener(Runnable listener) {
        return form.addChangeListener(listener);
    }

    @Override
    public void focusContent() {
        form.focusEditor();
    }

    @Override
    public CompletionStage<Boolean> prepare() {
        form.prepareDraft();
        return CompletableFuture.completedFuture(true);
    }

    @Override
    public CompletionStage<Boolean> preSave() {
        return CompletableFuture.completedFuture(form.isValid());
    }

    @Override
    public CompletionStage<SaveResult<Integer>> save() {
        if (!canEdit()) {
            return CompletableFuture.completedFuture(new SaveResult<>(SaveResult.Status.PERMISSION_DENIED, null, null));
        }
        SystemVariableDTO draft = form.draft();
        if (draft == null) {
            return CompletableFuture.completedFuture(new SaveResult<>(SaveResult.Status.VALIDATION_FAILED, null, null));
        }
        system.getSystemVariableProxy().save(draft);
        title.setText(draft.getName());
        form.markSaved(draft);
        return CompletableFuture.completedFuture(SaveResult.saved());
    }

    @Override
    public CompletionStage<Void> postSave(SaveResult<Integer> result) {
        system.notify(GlobalVariableEvent.REFRESH_ENTRY, variable);
        return CompletableFuture.completedFuture(null);
    }

    void refresh(SystemVariableDTO persisted) {
        title.setText(persisted.getName());
        form.refreshPersisted(persisted);
    }
}
