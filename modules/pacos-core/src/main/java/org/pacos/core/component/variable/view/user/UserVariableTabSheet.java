package org.pacos.core.component.variable.view.user;

import java.util.Optional;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Image;
import com.vaadin.flow.shared.Registration;
import org.pacos.base.component.NoContent;
import org.pacos.base.component.tab.EditorTabEvent;
import org.pacos.base.component.tab.TabSheetStateKey;
import org.pacos.base.component.tab.TabSheetStateStore;
import org.pacos.base.component.tab.document.BatchResult;
import org.pacos.base.event.Notifier;
import org.pacos.base.utils.notification.NotificationUtils;
import org.pacos.common.view.tab.EditorCloseConfirmation;
import org.pacos.common.view.tab.PacosEditorTabSheet;
import org.pacos.common.view.tab.document.EditorBatchNotification;
import org.pacos.core.component.variable.dto.UserVariableCollectionDTO;
import org.pacos.core.component.variable.dto.UserVariableDTO;
import org.pacos.core.component.variable.system.user.UserVariableEvent;
import org.pacos.core.component.variable.system.user.UserVariableSystem;
import org.pacos.theme.PacosSvgIcon;

public class UserVariableTabSheet extends Div {

    private final transient UserVariableSystem system;
    private final PacosEditorTabSheet<UserVariableDocumentKey> tabs;
    private final transient VariableMenuBar menu;
    private final transient Notifier refreshListener = value -> refreshVariables((UserVariableDTO) value);
    private final Registration selectionRegistration;
    private final Registration collectionStateRegistration;
    private boolean synchronizingCollectionSelection;
    private boolean disposed;

    public UserVariableTabSheet(UserVariableSystem system) {
        this(system, null);
    }

    public UserVariableTabSheet(UserVariableSystem system, TabSheetStateStore stateStore) {
        this.system = system;
        UI ui = UI.getCurrent();
        Executor executor = command -> {
            if (UI.getCurrent() == ui) {
                command.run();
            } else {
                ui.access(command::run);
            }
        };
        tabs = new PacosEditorTabSheet<>(executor, new EditorCloseConfirmation<>(system.getPanel()));
        tabs.setEmptyContent(createEmptyState());
        menu = new VariableMenuBar(() -> copyVariables(true), () -> pasteVariables(true));
        system.setVariableGrid(this);
        setSizeFull();
        addClassName("pacos-variable-tabs");
        tabs.setHeight(null);
        add(menu, tabs);
        menu.setVisible(false);
        tabs.addEditorListener(this::onEditorEvent);

        UserVariableCollectionGrid grid = system.getCollectionGrid();
        collectionStateRegistration = grid == null ? () -> {} : tabs.addWorkspaceStateListener(
                state -> grid.setModifiedCollections(state.unsavedKeys()));
        selectionRegistration = grid == null ? () -> {} : grid.addSelectionListener(event -> {
            if (!disposed && !synchronizingCollectionSelection) {
                event.getFirstSelectedItem().map(UserVariableDocumentKey::of)
                        .filter(key -> tabs.find(key).isPresent())
                        .ifPresent(key -> reconcileSelection(tabs.select(key)));
            }
        });

        system.subscribe(UserVariableEvent.OPEN_COLLECTION_VARIABLE_TAB, value -> openTab((UserVariableCollectionDTO) value));
        system.subscribe(UserVariableEvent.CLOSE_ALL_TABS, value -> closeAll());
        system.subscribe(UserVariableEvent.CLOSE_TAB, value -> closeDeletedCollection((UserVariableCollectionDTO) value));
        system.subscribe(UserVariableEvent.REFRESH_COLLECTION_NAME, value -> refreshTabName((UserVariableCollectionDTO) value));
        system.subscribe(UserVariableEvent.SAVE_SHORTCUT_EVENT, value -> tabs.save(tabs.selectedKey(), EditorTabEvent.Origin.SHORTCUT));
        system.subscribe(UserVariableEvent.COPY_SHORTCUT_EVENT, value -> copyVariables(false));
        system.subscribe(UserVariableEvent.DELETE_SHORTCUT_EVENT, value -> deleteVariables());
        system.subscribe(UserVariableEvent.PASTE_SHORTCUT_EVENT, value -> pasteVariables(false));
        system.getUiSystem().subscribe(UserVariableEvent.REFRESH_VARIABLE, refreshListener);
        if (stateStore != null && grid != null) {
            UserVariableTabRestorer restorer = new UserVariableTabRestorer(system, grid);
            tabs.enablePersistence(stateStore, new TabSheetStateKey("pacos-core", "user-variables"),
                    1, UserVariableDocumentKey.class, restorer::prepare,
                    (key, document) -> Optional.of(key), (tabId, key) -> restorer.resolve(key))
                    .whenComplete((restored, error) -> restorer.clear());
        }
    }

    private NoContent createEmptyState() {
        Image illustration = PacosSvgIcon.VARIABLE_EMPTY_STATE.createImage("");
        illustration.setWidth("120px");
        illustration.setHeight("120px");
        return new NoContent(illustration, "No collection selected",
                "Select a collection from the list to open its variables, or create a new collection.");
    }

    private void onEditorEvent(EditorTabEvent<UserVariableDocumentKey> event) {
        if (event.kind() == EditorTabEvent.Kind.SELECTION_CHANGED) {
            synchronizeCollectionSelection();
        }
        if (event.kind() == EditorTabEvent.Kind.BATCH_COMPLETED && event.outcome() != null) {
            EditorBatchNotification.show(event.outcome());
        }
    }

    private void synchronizeCollectionSelection() {
        if (disposed || synchronizingCollectionSelection) {
            return;
        }
        menu.setVisible(tabs.selectedKey() != null);
        UserVariableCollectionGrid grid = system.getCollectionGrid();
        if (grid != null) {
            synchronizingCollectionSelection = true;
            try {
                selectedDocument().map(UserVariableDocument::collection)
                        .ifPresentOrElse(grid::select, grid::deselectAll);
            } finally {
                synchronizingCollectionSelection = false;
            }
        }
    }

    private void reconcileSelection(CompletionStage<Boolean> selection) {
        selection.whenComplete((accepted, error) -> {
            if (!disposed && (error != null || !Boolean.TRUE.equals(accepted))) {
                synchronizeCollectionSelection();
            }
        });
    }

    private Optional<UserVariableDocument> document(UserVariableDocumentKey key) {
        return tabs.find(key).map(UserVariableDocument.class::cast);
    }

    private Optional<UserVariableDocument> selectedDocument() {
        return document(tabs.selectedKey());
    }

    private void refreshVariables(UserVariableDTO variable) {
        tabs.keys().forEach(key -> document(key).ifPresent(value -> value.form().refreshVariableChangesFromPlugin(variable)));
    }

    private void copyVariables(boolean explicitCommand) {
        if (!tabs.isBusy()) {
            getSelectedTab().ifPresent(form -> form.getVariableGrid().copySelectedRows(explicitCommand));
        }
    }

    private void pasteVariables(boolean explicitCommand) {
        if (!tabs.isBusy()) {
            getSelectedTab().ifPresent(form -> form.getVariableGrid().pasteRows(explicitCommand)
                    .whenComplete((pasted, error) -> {
                        if (error != null) {
                            NotificationUtils.error("Could not paste variables");
                        }
                    }));
        }
    }

    private void deleteVariables() {
        if (!tabs.isBusy()) {
            getSelectedTab().ifPresent(form -> form.getVariableGrid().deleteSelectedRows(false));
        }
    }

    private void refreshTabName(UserVariableCollectionDTO collection) {
        document(UserVariableDocumentKey.of(collection)).ifPresent(value -> value.updateTitle(collection.getName()));
    }

    private void openTab(UserVariableCollectionDTO collection) {
        UserVariableDocumentKey key = UserVariableDocumentKey.of(collection);
        if (disposed) {
            return;
        }
        if (tabs.find(key).isPresent()) {
            reconcileSelection(tabs.select(key));
        } else if (!tabs.isBusy()) {
            reconcileSelection(tabs.openOrSelect(new UserVariableDocument(system, collection)));
        } else {
            synchronizeCollectionSelection();
        }
    }

    private void closeDeletedCollection(UserVariableCollectionDTO collection) {
        tabs.removeCommittedDocument(UserVariableDocumentKey.of(collection));
    }

    public void closeAll() {
        tabs.closeAll();
    }

    public CompletionStage<BatchResult<UserVariableDocumentKey>> requestClose() {
        return tabs.requestWorkspaceClose();
    }

    public boolean isWorkspaceEmpty() {
        return tabs.keys().isEmpty();
    }

    public void dispose() {
        if (disposed) {
            return;
        }
        disposed = true;
        system.getUiSystem().unsubscribe(UserVariableEvent.REFRESH_VARIABLE, refreshListener);
        selectionRegistration.remove();
        collectionStateRegistration.remove();
        tabs.dispose();
    }

    Optional<UserVariableForm> getSelectedTab() {
        return selectedDocument().map(UserVariableDocument::form);
    }

    PacosEditorTabSheet<UserVariableDocumentKey> getTabSheet() {
        return tabs;
    }
}
