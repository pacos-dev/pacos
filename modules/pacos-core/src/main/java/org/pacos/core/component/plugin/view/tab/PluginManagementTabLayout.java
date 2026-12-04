package org.pacos.core.component.plugin.view.tab;

import org.pacos.base.component.setting.SettingPageLayout;
import org.pacos.base.event.ModuleEvent;
import org.pacos.base.event.UISystem;
import org.pacos.base.session.UserSession;
import org.pacos.base.utils.component.InfoBox;
import org.pacos.base.utils.component.TabSheetUtils;
import org.pacos.base.utils.component.VerticalLayoutUtils;
import org.pacos.base.window.shortcut.ShortcutType;
import org.pacos.core.component.plugin.dto.PluginDTO;
import org.pacos.core.component.plugin.manager.PluginManager;
import org.pacos.core.component.plugin.manager.data.PluginStatus;
import org.pacos.core.component.plugin.proxy.PluginProxy;
import org.pacos.core.component.plugin.service.PluginDownloadState;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;

@Component
@Scope("prototype")
public class PluginManagementTabLayout extends SettingPageLayout {

    private static final String UPLOAD="Upload plugin";
    private static final String INFO="Enable/disable a plugin in real time, " +
            "configure automatic start at system startup or upload plugin manually";
    public static final String PLUGIN_MANAGEMENT = "Plugin management";

    private final PluginManagementGrid pluginsGrid;
    private final UserSession userSession;

    public PluginManagementTabLayout(PluginManager pluginManager, PluginProxy pluginProxy) {
        VerticalLayoutUtils.configure(this);

        this.userSession = UserSession.getCurrent();
        this.pluginsGrid = new PluginManagementGrid(pluginProxy, pluginManager);

        UISystem.getCurrent().subscribeOnAttached(this, ModuleEvent.PLUGIN_INSTALL_STATE_CHANGED, this::pluginStatusChanged);
        UISystem.getCurrent().subscribeOnAttached(this, ModuleEvent.PLUGIN_DOWNLOAD_STATE_CHANGED, this::pluginDownloadedStatusChanged);

        InfoBox box = new InfoBox(INFO);
        box.getStyle().set("margin-bottom", "10px");

        pluginsGrid.setSizeFull();
        VerticalLayoutUtils plugins = VerticalLayoutUtils.defaults(box, pluginsGrid);
        plugins.setFlexShrink(0, box);
        plugins.setFlexGrow(1, pluginsGrid);
        plugins.getStyle().set("min-height", "0");

        TabSheetUtils tabs = new TabSheetUtils()
                .withTab("Plugins", plugins)
                .withTab(UPLOAD, new InstallPluginContentLayout(pluginManager, pluginProxy));
        tabs.getStyle().set("min-height", "0");
        add(tabs);
        setFlexGrow(1, tabs);
    }

    public static String getSearchIndex() {
        return String.join(" ", UPLOAD, INFO, PLUGIN_MANAGEMENT, InstallPluginContentLayout.getSearchIndex());
    }

    void pluginStatusChanged(Object event) {
        PluginStatus status = (PluginStatus) event;
        refreshItem(status.pluginDTO());
    }

    void pluginDownloadedStatusChanged(Object event) {
        PluginDownloadState status = (PluginDownloadState) event;
        refreshItem(status.pluginDTO());
    }

    void refreshItem(PluginDTO pluginDTO) {
        userSession.getUIs().forEach(ui -> ui.access(() -> {
            pluginsGrid.refreshPluginRow(pluginDTO);
            ui.push();
        }));
    }


    @Override
    public void onShortCutDetected(ShortcutType shortcutType) {
        //shortcut listener not implemented
    }
}
