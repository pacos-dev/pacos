package org.pacos.core.component.variable.view.global;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Image;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;

import org.pacos.base.component.NoContent;
import org.pacos.base.component.tab.EditorTabEvent;
import org.pacos.base.component.tab.document.BatchResult;
import org.pacos.base.component.tab.document.CloseDecision;
import org.pacos.base.event.Notifier;
import org.pacos.base.window.DesktopWindow;
import org.pacos.common.view.tab.EditorCloseConfirmation;
import org.pacos.common.view.tab.PacosEditorTabSheet;
import org.pacos.common.view.tab.document.EditorBatchNotification;
import org.pacos.core.component.variable.dto.SystemVariableDTO;
import org.pacos.core.component.variable.system.global.GlobalVariableEvent;
import org.pacos.core.component.variable.system.global.GlobalVariableSystem;
import org.pacos.theme.PacosSvgIcon;

public class SystemVariableTabSheet extends Div {

    private final transient GlobalVariableSystem system;
    private final PacosEditorTabSheet<Integer> tabs;
    private final transient Notifier openListener = value -> openTab((SystemVariableDTO) value);
    private final transient Notifier removeListener = value -> removeTab((SystemVariableDTO) value);
    private final transient Notifier refreshListener = value -> refreshTab((SystemVariableDTO) value);
    private DesktopWindow owner;
    private boolean disposed;

    public SystemVariableTabSheet(GlobalVariableSystem system) {
        this.system = system;
        Executor executor = command -> {
            if (owner != null) {
                owner.executeOnOwnerUi(command);
                return;
            }
            UI ui = getUI().orElseGet(UI::getCurrent);
            if (UI.getCurrent() == ui) {
                command.run();
            } else {
                ui.access(command::run);
            }
        };
        tabs = new PacosEditorTabSheet<>(executor, documents -> owner == null
                ? CompletableFuture.completedFuture(CloseDecision.CANCEL)
                : new EditorCloseConfirmation<Integer>(owner).apply(documents));
        tabs.setEmptyContent(createEmptyState());
        tabs.addEditorListener(this::onEditorEvent);
        setSizeFull();
        add(tabs);

        system.subscribe(GlobalVariableEvent.OPEN_GLOBAL_VARIABLE_TAB, openListener);
        system.subscribe(GlobalVariableEvent.REMOVED_ENTRY, removeListener);
        system.subscribe(GlobalVariableEvent.REFRESH_ENTRY, refreshListener);
    }

    void setOwner(DesktopWindow owner) {
        this.owner = Objects.requireNonNull(owner, "owner");
    }

    private NoContent createEmptyState() {
        Image illustration = PacosSvgIcon.VARIABLE_EMPTY_STATE.createImage("");
        illustration.setWidth("120px");
        illustration.setHeight("120px");
        return new NoContent(illustration, "No variable selected",
                "Select a variable from the list to open its editor, or create a new one.");
    }

    private void openTab(SystemVariableDTO variable) {
        if (disposed || variable.getId() == null) {
            return;
        }
        CompletionStage<Boolean> selection;
        if (tabs.find(variable.getId()).isPresent()) {
            selection = tabs.select(variable.getId());
        } else if (!tabs.isBusy()) {
            selection = tabs.openOrSelect(new SystemVariableDocument(system, variable));
        } else {
            synchronizeSelection();
            return;
        }
        selection.whenComplete((accepted, error) -> {
            if (!disposed && (error != null || !Boolean.TRUE.equals(accepted))) {
                synchronizeSelection();
            }
        });
    }

    private void onEditorEvent(EditorTabEvent<Integer> event) {
        if (event.kind() == EditorTabEvent.Kind.SELECTION_CHANGED) {
            synchronizeSelection();
        } else if (event.kind() == EditorTabEvent.Kind.BATCH_COMPLETED && event.outcome() != null) {
            EditorBatchNotification.show(event.outcome());
        }
    }

    private void synchronizeSelection() {
        SystemVariableGrid grid = system.getVariableGrid();
        if (grid != null) {
            grid.selectVariable(tabs.selectedKey());
        }
    }

    private void removeTab(SystemVariableDTO variable) {
        tabs.removeCommittedDocument(variable.getId());
    }

    private void refreshTab(SystemVariableDTO variable) {
        tabs.find(variable.getId()).map(SystemVariableDocument.class::cast)
                .ifPresent(document -> document.refresh(variable));
    }

    public void save() {
        tabs.save(tabs.selectedKey(), EditorTabEvent.Origin.SHORTCUT);
    }

    CompletionStage<BatchResult<Integer>> requestClose() {
        return tabs.requestWorkspaceClose();
    }

    void dispose() {
        if (disposed) {
            return;
        }
        disposed = true;
        system.unsubscribe(GlobalVariableEvent.OPEN_GLOBAL_VARIABLE_TAB, openListener);
        system.unsubscribe(GlobalVariableEvent.REMOVED_ENTRY, removeListener);
        system.unsubscribe(GlobalVariableEvent.REFRESH_ENTRY, refreshListener);
        tabs.dispose();
        owner = null;
    }

    PacosEditorTabSheet<Integer> getTabSheet() {
        return tabs;
    }
}
