package org.pacos.core.component.variable.view.user;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.shared.Registration;
import org.pacos.base.component.tab.document.DocumentState;
import org.pacos.base.component.tab.document.EditorDocument;
import org.pacos.base.component.tab.document.SaveResult;
import org.pacos.core.component.variable.dto.UserVariableCollectionDTO;
import org.pacos.core.component.variable.dto.UserVariableDTO;
import org.pacos.core.component.variable.event.user.SaveUserVariableEvent;
import org.pacos.core.component.variable.system.user.UserVariableSystem;

/** Adapter between collection persistence and the shared document lifecycle. */
final class UserVariableDocument implements EditorDocument<UserVariableDocumentKey> {

    private final UserVariableSystem system;
    private final UserVariableCollectionDTO collection;
    private final UserVariableDocumentKey key;
    private final UserVariableForm form;
    private final Span title;

    UserVariableDocument(UserVariableSystem system, UserVariableCollectionDTO collection) {
        this(system, collection, system.getUserVariableProxy().loadVariables(collection.getId()));
    }

    UserVariableDocument(UserVariableSystem system, UserVariableCollectionDTO collection,
            List<UserVariableDTO> rows) {
        this.system = system;
        this.collection = collection;
        key = UserVariableDocumentKey.of(collection);
        title = new Span(collection.getName());
        form = new UserVariableForm(collection, rows);
    }

    @Override
    public UserVariableDocumentKey key() {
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
    public void focusContent() {
        form.getVariableGrid().focusRows();
    }

    @Override
    public DocumentState state() {
        return new DocumentState(form.revision(), form.isDirty(), false, false, false);
    }

    @Override
    public Registration addChangeListener(Runnable listener) {
        return form.addChangeListener(listener);
    }

    @Override
    public CompletionStage<Boolean> prepare() {
        return CompletableFuture.completedFuture(form.prepareSave());
    }

    @Override
    public CompletionStage<Boolean> preSave() {
        return CompletableFuture.completedFuture(form.isValid());
    }

    @Override
    public CompletionStage<SaveResult<UserVariableDocumentKey>> save() {
        return CompletableFuture.completedFuture(SaveUserVariableEvent.persist(system, collection, form));
    }

    @Override
    public CompletionStage<Void> postSave(SaveResult<UserVariableDocumentKey> result) {
        SaveUserVariableEvent.synchronize(system, collection);
        return CompletableFuture.completedFuture(null);
    }

    UserVariableCollectionDTO collection() {
        return collection;
    }

    UserVariableForm form() {
        return form;
    }

    void updateTitle(String name) {
        collection.setName(name);
        title.setText(name);
        form.notifyMetadataChanged();
    }
}
