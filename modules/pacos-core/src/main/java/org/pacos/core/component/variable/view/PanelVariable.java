package org.pacos.core.component.variable.view;

import com.vaadin.flow.component.splitlayout.SplitLayout;
import org.pacos.base.component.tab.TabSheetStateStore;
import org.pacos.base.utils.component.SplitterUtils;
import org.pacos.base.utils.component.VerticalLayoutUtils;
import org.pacos.base.window.DesktopWindow;
import org.pacos.base.window.shortcut.ShortcutType;
import org.pacos.core.component.variable.proxy.UserVariableCollectionProxy;
import org.pacos.core.component.variable.proxy.UserVariableProxy;
import org.pacos.core.component.variable.system.user.UserVariableEvent;
import org.pacos.core.component.variable.system.user.UserVariableSystem;
import org.pacos.core.component.variable.view.config.VariableConfig;
import org.pacos.core.component.variable.view.user.CollectionMenuBar;
import org.pacos.core.component.variable.view.user.UserVariableCollectionGrid;
import org.pacos.core.component.variable.view.user.UserVariableTabSheet;
import com.vaadin.flow.component.button.Button;
import org.pacos.theme.PacosSvgIcon;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;

@Component
@Scope("prototype")
public class PanelVariable extends DesktopWindow {

    private final transient UserVariableSystem system;
    private final UserVariableTabSheet variableTabs;
    private boolean disposed;
    private boolean closePending;

    public PanelVariable(VariableConfig moduleConfig,
                         UserVariableCollectionProxy userVariableCollectionProxy,
                         UserVariableProxy userVariableProxy) {
        this(moduleConfig, userVariableCollectionProxy, userVariableProxy, null);
    }

    @Autowired
    public PanelVariable(VariableConfig moduleConfig,
                         UserVariableCollectionProxy userVariableCollectionProxy,
                         UserVariableProxy userVariableProxy,
                         TabSheetStateStore stateStore) {
        super(moduleConfig);
        setSize(800,450);
        this.system = new UserVariableSystem(this, uiSystem, userVariableCollectionProxy, userVariableProxy);

        var collections = VerticalLayoutUtils.defaults(new CollectionMenuBar(system), new UserVariableCollectionGrid(system));
        variableTabs = new UserVariableTabSheet(system, stateStore);
        add(new SplitterUtils(
                collections,
                variableTabs,
                30).orientation(SplitLayout.Orientation.HORIZONTAL));

        Button close = new Button(PacosSvgIcon.CLOSE.create(), event -> requestClose());
        close.setClassName("header-btn btn-close");
        close.setAriaLabel("Close window");
        getWindowHeader().addCloseButton(close);

        super.registerShortcut(ShortcutType.SAVE, e -> system.notify(UserVariableEvent.SAVE_SHORTCUT_EVENT));
        super.registerShortcut(ShortcutType.DELETE, e -> system.notify(UserVariableEvent.DELETE_SHORTCUT_EVENT)).setBrowserDefaultAllowed(true);
        super.registerShortcut(ShortcutType.COPY, e -> system.notify(UserVariableEvent.COPY_SHORTCUT_EVENT)).setBrowserDefaultAllowed(true);
        super.registerShortcut(ShortcutType.PASTE, e -> system.notify(UserVariableEvent.PASTE_SHORTCUT_EVENT)).setBrowserDefaultAllowed(true);
    }

    private void requestClose() {
        if (disposed || closePending) {
            return;
        }
        closePending = true;
        variableTabs.requestClose().whenComplete((result, error) -> {
            closePending = false;
            if (!disposed && error == null && result != null && result.isCommittedClose()
                    && variableTabs.isWorkspaceEmpty()) {
                shutDown();
            }
        });
    }

    @Override
    public void close() {
        disposed = true;
        variableTabs.dispose();
        super.close();
    }
}
