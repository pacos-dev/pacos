package org.pacos.core.component.variable.view.global;

import java.util.concurrent.CompletionStage;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

import com.vaadin.flow.shared.Registration;

import com.vaadin.flow.component.splitlayout.SplitLayout;
import com.vaadin.flow.component.html.Span;
import org.pacos.base.component.setting.SettingPageLayout;
import org.pacos.base.component.setting.SettingsCloseDecision;
import org.pacos.common.view.tab.document.CloseDecision;
import org.pacos.base.utils.component.InfoBox;
import org.pacos.base.utils.component.ButtonUtils;
import org.pacos.base.utils.component.SplitterUtils;
import org.pacos.base.window.shortcut.ShortcutType;
import org.pacos.base.window.DesktopWindow;
import org.pacos.common.view.tab.document.BatchResult;
import org.pacos.core.component.variable.proxy.SystemVariableProxy;
import org.pacos.core.component.variable.view.config.VariableHelpConfig;
import org.pacos.theme.PacosSvgIcon;
import org.pacos.core.component.variable.system.global.GlobalVariableSystem;

public class SystemVariableSettings extends SettingPageLayout {

    private static final String INFO = "System variables can be used in any field that supports variables. " +
            "The system variable value can be overwritten by the other module/application or by user variables. " +
            "System variables use the javascript engine and therefore enable the handling of " +
            "dynamically generated values.";

    private final SystemVariableTabSheet tabSheet;
    private final SystemVariableGrid variableGrid;
    private final Registration gridStateRegistration;

    public SystemVariableSettings(SystemVariableProxy globalVariableProxy) {
        setSizeFull();

        GlobalVariableSystem system = new GlobalVariableSystem(globalVariableProxy);

        variableGrid = new SystemVariableGrid(system);
        this.tabSheet = new SystemVariableTabSheet(system);
        gridStateRegistration = tabSheet.getTabSheet().addWorkspaceStateListener(
                state -> variableGrid.setModifiedVariables(state.unsavedKeys()));

        ButtonUtils helpButton = new ButtonUtils("Variable help", PacosSvgIcon.HELP.create(),
                e -> system.getUiSystem().getWindowManager().showWindow(VariableHelpConfig.class))
                .asNeutral();
        helpButton.getStyle().set("flex-shrink", "0").set("white-space", "nowrap");

        InfoBox infoBox = new InfoBox(new Span("System variables provide reusable static or dynamically generated values."));
        infoBox.add(helpButton);
        infoBox.getStyle().set("align-items", "center");

        SplitterUtils splitter = new SplitterUtils(variableGrid, tabSheet, 30)
                .orientation(SplitLayout.Orientation.HORIZONTAL);

        splitter.setWidthFull();
        splitter.getStyle().set("min-height", "0");

        variableGrid.setSizeFull();
        tabSheet.setSizeFull();

        add(infoBox, splitter);

        setFlexGrow(1, splitter);
        setFlexShrink(0, infoBox);

        getStyle().set("min-height", "0");
    }

    @Override
    public Registration addUnsavedChangesListener(Consumer<Boolean> listener) {
        return tabSheet.getTabSheet().addWorkspaceStateListener(
                state -> listener.accept(state.hasUnsavedChanges()));
    }

    @Override
    public boolean hasUnsavedChanges() {
        return tabSheet.getTabSheet().workspaceState().hasUnsavedChanges();
    }

    @Override
    public CompletionStage<Boolean> requestPageClose() {
        return requestWorkspaceClose().thenApply(result ->
                (result.status() == BatchResult.Status.COMPLETED
                    || result.status() == BatchResult.Status.COMMITTED_WITH_WARNING)
                    && isWorkspaceEmpty());
    }

    @Override
    public boolean supportsSharedCloseDecision() {
        return true;
    }

    @Override
    public boolean canSaveChanges() {
        var tabs = tabSheet.getTabSheet();
        return tabs.workspaceState().unsavedKeys().stream()
                .allMatch(key -> tabs.find(key).map(document -> document.canSave()).orElse(false));
    }

    @Override
    public CompletionStage<Boolean> requestPageClose(SettingsCloseDecision decision) {
        if (decision == null || decision == SettingsCloseDecision.CANCEL) {
            return CompletableFuture.completedFuture(false);
        }
        CloseDecision choice = decision == SettingsCloseDecision.SAVE ? CloseDecision.SAVE : CloseDecision.DISCARD;
        return tabSheet.getTabSheet().requestWorkspaceClose(choice).thenApply(result ->
                (result.status() == BatchResult.Status.COMPLETED
                    || result.status() == BatchResult.Status.COMMITTED_WITH_WARNING)
                    && isWorkspaceEmpty());
    }

    @Override
    public void setWindowOwner(DesktopWindow owner) {
        tabSheet.setOwner(owner);
    }

    public CompletionStage<BatchResult<Integer>> requestWorkspaceClose() {
        return tabSheet.requestClose();
    }

    public boolean isWorkspaceEmpty() {
        return tabSheet.getTabSheet().keys().isEmpty();
    }

    @Override
    public void dispose() {
        gridStateRegistration.remove();
        tabSheet.dispose();
        variableGrid.dispose();
    }

    public static String getSearchIndex() {
        return INFO;
    }

    @Override
    public void onShortCutDetected(ShortcutType shortcutType) {
        if (shortcutType.isSave()) {
            tabSheet.save();
        }
    }
}
