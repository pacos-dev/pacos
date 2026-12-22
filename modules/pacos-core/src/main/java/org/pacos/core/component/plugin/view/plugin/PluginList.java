package org.pacos.core.component.plugin.view.plugin;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.server.VaadinSession;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.RejectedExecutionException;

import org.pacos.base.event.ModuleEvent;
import org.pacos.base.event.UISystem;
import org.pacos.base.session.UserSession;
import org.pacos.base.utils.notification.NotificationUtils;
import org.pacos.core.component.plugin.PluginPermissions;
import org.pacos.core.component.plugin.dto.PluginDTO;
import org.pacos.core.component.plugin.proxy.PluginProxy;
import org.pacos.core.component.plugin.service.PluginDownloadState;
import org.pacos.theme.PacosButtonVariant;
import org.pacos.theme.PacosSvgIcon;

public class PluginList extends Div {

    private static final String INSTALLED = "Installed";

    private final transient PluginProxy pluginProxy;
    private final transient PluginHandler pluginHandler;
    private final Map<PluginDTO, Button> btnMap = new HashMap<>();
    private final PluginDetails details;
    private final Map<PluginDTO, PluginRowLine> rows = new LinkedHashMap<>();
    private PluginRowLine selectedRow;
    private final Map<Button, Span> rowStatuses = new HashMap<>();
    private final boolean installerContext;

    PluginList(PluginProxy pluginProxy, PluginHandler pluginHandler, PluginDetails details) {
        this(pluginProxy, pluginHandler, details, false);
    }

    PluginList(PluginProxy pluginProxy, PluginHandler pluginHandler, PluginDetails details, boolean installerContext) {
        this.pluginProxy = pluginProxy;
        this.pluginHandler = pluginHandler;
        this.details = details;
        this.installerContext = installerContext;
        setClassName("m-list");

        for (PluginDTO pluginDTO : pluginHandler.getPluginToDisplay()) {
            PluginRowLine row = new PluginRowLine(pluginDTO);
            Button button = configureForMarketPlace(pluginDTO, row);
            btnMap.put(pluginDTO, button);
            rows.put(pluginDTO, row);
            row.addClickListener(e -> selectRow(pluginDTO, row, button));
            add(row);
        }

        UISystem uiSystem = UserSession.getCurrent() == null ? null : UISystem.getCurrent();
        if (uiSystem != null) {
            uiSystem.subscribeOnAttached(this, ModuleEvent.PLUGIN_DOWNLOAD_STATE_CHANGED, this::downloadStateNotifier);
            uiSystem.subscribeOnAttached(this, ModuleEvent.PLUGIN_INSTALLED, this::installedNotifier);
        }
    }

    private void downloadStateNotifier(Object event) {
        PluginDownloadState status = (PluginDownloadState) event;
        Button btn = btnMap.get(status.pluginDTO());
        if (btn != null) {
            setBtnStatus(status.pluginDTO(), btn, details, status.status(), installerContext);
            refreshRowStatus(btn);
        }
    }

    private void installedNotifier(Object event) {
        PluginDTO pluginDTO = (PluginDTO) event;
        var artifact = pluginDTO.toArtifact();
        PluginDTO catalogPlugin = artifact.isTimestampedSnapshot()
                ? pluginDTO.forInstalledVersion(artifact.baseVersion()) : pluginDTO;
        Button btn = btnMap.get(catalogPlugin);
        if (btn == null) {
            return;
        }
        setBtnStatus(catalogPlugin, btn, details, DownloadPluginStatus.FINISHED, installerContext);
        refreshRowStatus(btn);
    }

    private Button configureForMarketPlace(PluginDTO pluginInMarket, PluginRowLine row) {
        Button button = new Button();
        if (pluginHandler.isInstalled(pluginInMarket)) {
            if (pluginHandler.isToUpdate(pluginInMarket)) {
                button.setText("Update");
                button.addClickListener(e -> installPlugin(pluginInMarket));
            } else {
                button.setText(INSTALLED);
                button.setEnabled(false);
            }
        } else {
            button.setText("Install");
            button.addClickListener(e -> installPlugin(pluginInMarket));
        }

        button.setEnabled(button.isEnabled() && hasInstallPermission(installerContext));
        button.addThemeVariants(ButtonVariant.LUMO_SUCCESS);
        button.addClassName("btn-group");
        row.add(button);
        if (!installerContext) {
            button.addClassName("app-center-row-action");
            Span status = new Span();
            status.addClassName("app-center-row-status");
            rowStatuses.put(button, status);
            row.add(status);
            status.getElement().setAttribute("role", "status");
            refreshRowStatus(button);
        }
        return button;
    }

    private void refreshRowStatus(Button button) {
        Span status = rowStatuses.get(button);
        if (status != null) {
            String text = button.getText();
            boolean installed = INSTALLED.equals(text);
            button.setVisible(!installed);
            status.removeAll();
            if (installed) {
                status.add(PacosSvgIcon.CHECK.create(), new Span(INSTALLED));
            }
            status.setClassName("app-center-row-status");
            if (INSTALLED.equals(text)) {
                status.addClassName("installed");
            }
            button.removeThemeVariants(ButtonVariant.LUMO_SUCCESS, ButtonVariant.LUMO_PRIMARY, ButtonVariant.LUMO_ERROR);
            button.addThemeName(PacosButtonVariant.NEUTRAL.getVariantName());
        }
    }

    static void onPluginRowClickEvent(PluginDetails details, PluginDTO pluginDTO, Button button) {
        details.setBtnAndSynchronize(button);
        details.showForPlugin(pluginDTO);
    }

    private void selectRow(PluginDTO plugin, PluginRowLine row, Button button) {
        if (selectedRow != null) {
            selectedRow.removeClassName("selected");
        }
        selectedRow = row;
        row.addClassName("selected");
        onPluginRowClickEvent(details, plugin, button);
    }

    int filter(String query) {
        String normalized = query == null ? "" : query.strip().toLowerCase(Locale.ROOT);
        int visible = 0;
        for (var entry : rows.entrySet()) {
            PluginDTO plugin = entry.getKey();
            String searchable = String.join(" ", Objects.toString(plugin.getName(), ""),
                            Objects.toString(plugin.getAuthor(), ""), Objects.toString(plugin.getArtifactName(), ""))
                    .toLowerCase(Locale.ROOT);
            boolean matches = searchable.contains(normalized);
            entry.getValue().setVisible(matches);
            if (matches) {
                visible++;
            }
        }
        return visible;
    }

    void installPlugin(PluginDTO pluginDTO) {
        if (!requireInstallPermission(installerContext)) {
            return;
        }
        Button button = btnMap.get(pluginDTO);
        if (button == null || !button.isEnabled()) {
            return;
        }
        try {
            pluginProxy.getPluginInstallService().downloadAndInstallPluginFromRemote(pluginDTO, pluginHandler.repository());
            button.setEnabled(false);
            button.setText("Waiting…");
            button.setTooltipText(null);
            details.synchronizeIfSelected(button);
        } catch (RejectedExecutionException rejected) {
            NotificationUtils.error("Plugin installation queue is busy. Try again.");
        }
    }

    static void setBtnStatus(PluginDTO pluginDTO, Button btn, PluginDetails details, DownloadPluginStatus status) {
        setBtnStatus(pluginDTO, btn, details, status, false);
    }

    static void setBtnStatus(PluginDTO pluginDTO, Button btn, PluginDetails details,
                             DownloadPluginStatus status, boolean installerContext) {
        switch (status) {
            case DOWNLOADING -> {
                btn.setTooltipText(null);
                btn.setEnabled(false);
                btn.setText("Downloading");
                btn.getStyle().set("color", "var(--pacos-color-disabled)");
                btn.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
                btn.removeThemeVariants(ButtonVariant.LUMO_SUCCESS);
            }
            case INSTALLING -> {
                btn.setEnabled(false);
                btn.setText("Installing ...");
                btn.setTooltipText(null);
                btn.getStyle().set("color", "var(--pacos-color-disabled)");
            }
            case ERROR -> {
                btn.setText("Error. Try again");
                btn.removeThemeVariants(ButtonVariant.LUMO_PRIMARY);
                btn.addThemeVariants(ButtonVariant.LUMO_ERROR);
                btn.setTooltipText(pluginDTO.getErrMsg());
                btn.setEnabled(hasInstallPermission(installerContext));
            }
            case FINISHED -> {
                boolean refreshableSnapshot = pluginDTO.toArtifact().isSnapshot()
                        && !pluginDTO.toArtifact().isTimestampedSnapshot();
                btn.setText(refreshableSnapshot ? "Check for update" : INSTALLED);
                btn.removeThemeVariants(ButtonVariant.LUMO_PRIMARY);
                btn.addThemeVariants(ButtonVariant.LUMO_SUCCESS);
                btn.setEnabled(refreshableSnapshot && hasInstallPermission(installerContext));
            }
        }
        details.synchronizeIfSelected(btn);
    }

    private static boolean hasInstallPermission(boolean installerContext) {
        if (installerContext) {
            return true;
        }
        if (VaadinSession.getCurrent() == null) {
            return false;
        }
        UserSession userSession = UserSession.getCurrent();
        return userSession != null && userSession.hasPermission(PluginPermissions.INSTALL_PLUGIN);
    }

    private static boolean requireInstallPermission(boolean installerContext) {
        if (hasInstallPermission(installerContext)) {
            return true;
        }
        NotificationUtils.info("You don't have permission to install plugins");
        return false;
    }
}
