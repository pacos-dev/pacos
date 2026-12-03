package org.pacos.core.component.settings.view.tab;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.html.Hr;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import java.util.Optional;

import org.pacos.base.component.setting.SettingPageLayout;
import org.pacos.base.event.ModuleEvent;
import org.pacos.base.event.UISystem;
import org.pacos.base.utils.component.ButtonUtils;
import org.pacos.base.utils.component.CheckboxUtils;
import org.pacos.base.utils.component.InfoBox;
import org.pacos.base.utils.component.ListContent;
import org.pacos.base.utils.notification.NotificationUtils;
import org.pacos.base.window.shortcut.ShortcutType;
import org.pacos.core.component.plugin.event.SystemRestartRequiredEvent;
import org.pacos.core.component.plugin.service.data.PluginUpdateResult;
import org.pacos.core.component.registry.proxy.RegistryProxy;
import org.pacos.core.component.registry.service.RegistryName;
import org.pacos.core.component.security.SystemPermissions;
import org.pacos.core.system.event.RestartSystemEvent;
import org.pacos.core.system.service.AutoUpdateService;
import org.pacos.core.system.service.data.SystemUpdateResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class SystemUpdateTabLayout extends SettingPageLayout {

    private static final Logger LOG = LoggerFactory.getLogger(SystemUpdateTabLayout.class);

    private static final String ENABLE_AUTOUPDATE = "Enable automatic system update. " +
            "In case of an update, there will be an automatic restart to reload the system configuration.";
    private static final String ENABLE_PLUGIN = "Enable automatic plugin update";
    private static final String UPDATE_AND_RESTART = "Update system now and restart";
    private static final String UPDATE_PLUGINS = "Update plugins";
    private static final String CHECK_UPDATES = "Check available updates";

    private static final String INFO = "Automatic Updates Enables automatic updates for both the system and its " +
            "extensions. Scheduled updates are automatically triggered daily at 2:00 AM";

    private final transient RegistryProxy registryProxy;
    private final transient AutoUpdateService autoUpdateService;

    private final ListContent infoContent;
    private final ButtonUtils updateSystemBtn;
    private final ButtonUtils updatePluginBtn;

    public SystemUpdateTabLayout(RegistryProxy registryProxy, AutoUpdateService autoUpdateService) {
        this.registryProxy = registryProxy;
        this.autoUpdateService = autoUpdateService;
        CheckboxUtils autoUpdateEnabled = new CheckboxUtils(ENABLE_AUTOUPDATE);
        autoUpdateEnabled.withEnabledForPermission(SystemPermissions.SYSTEM_AUTO_UPDATE);
        autoUpdateEnabled.setValue(registryProxy.readBoolean(RegistryName.AUTO_UPDATE_ENABLED, false));
        autoUpdateEnabled.addValueChangeListener(e ->
                saveRegistryValue(RegistryName.AUTO_UPDATE_ENABLED, e.getValue()));

        CheckboxUtils autoUpdatePluginEnabled = new CheckboxUtils(ENABLE_PLUGIN);
        autoUpdatePluginEnabled.withEnabledForPermission(SystemPermissions.PLUGIN_AUTO_UPDATE);
        autoUpdatePluginEnabled.setValue(registryProxy.readBoolean(RegistryName.AUTO_UPDATE_PLUGIN_ENABLED, false));
        autoUpdatePluginEnabled.addValueChangeListener(e ->
                saveRegistryValue(RegistryName.AUTO_UPDATE_PLUGIN_ENABLED, e.getValue()));

        this.infoContent = new ListContent();
        this.updateSystemBtn = new ButtonUtils(UPDATE_AND_RESTART)
                .withEnabledForPermission(SystemPermissions.SYSTEM_RESTART)
                .floatRight()
                .asNeutral()
                .withClickListener(e -> updateSystemBtnClickEvent());
        this.updatePluginBtn = new ButtonUtils(UPDATE_PLUGINS)
                .withEnabledForPermission(SystemPermissions.SYSTEM_AUTO_UPDATE)
                .floatRight()
                .asNeutral()
                .withClickListener(e -> updatePluginBtnClickEvent());

        ButtonUtils checkUpdateBtn = new ButtonUtils(CHECK_UPDATES)
                .floatRight()
                .withVariants(ButtonVariant.PRIMARY)
                .withClickListener(e -> checkUpdateBtnClickEvent());

        add(new InfoBox(INFO));
        add(autoUpdateEnabled);
        add(autoUpdatePluginEnabled);
        add(new Hr());
        add(infoContent);
        add(new Hr());
        add(new HorizontalLayout(updateSystemBtn, updatePluginBtn, checkUpdateBtn));
        add(new Hr());
        refreshContent();

    }

    public static String getSearchIndex() {
        return String.join(" ", ENABLE_AUTOUPDATE, ENABLE_PLUGIN, UPDATE_AND_RESTART, UPDATE_PLUGINS, CHECK_UPDATES, INFO);
    }

    void checkUpdateBtnClickEvent() {
        boolean isToUpdate = autoUpdateService.checkIfUpdateAvailable();
        if (isToUpdate) {
            UISystem.getCurrent().notify(ModuleEvent.UPDATE_AVAILABLE);
        } else {
            NotificationUtils.info("No updates found");
        }
        refreshContent();
    }

    void updatePluginBtnClickEvent() {
        UI ui = getUI().orElse(null);
        if (ui == null || !updatePluginBtn.isEnabled()) {
            return;
        }
        updatePluginBtn.setEnabled(false);
        try {
            autoUpdateService.updatePluginsInBackground(true).whenComplete((result, failure) -> {
                if (failure != null) {
                    LOG.error("Manual plugin update failed", failure);
                }
                ui.accessLater(() -> {
                    if (getUI().orElse(null) == ui) {
                        showPluginUpdateResult(result, failure);
                    }
                }, () -> {}).run();
            });
        } catch (RuntimeException failure) {
            LOG.error("Could not schedule manual plugin update", failure);
            showPluginUpdateResult(Optional.empty(), failure);
        }
    }

    private void showPluginUpdateResult(Optional<PluginUpdateResult> result, Throwable failure) {
        updatePluginBtn.setEnabled(true);
        if (failure != null) {
            NotificationUtils.error("Plugin update failed");
            return;
        }
        result.ifPresent(update -> {
            if (!update.updated().isEmpty()) {
                NotificationUtils.info("Updated plugins: " + update.updated().size());
                updatePluginBtn.setVisible(false);
            }
            if (!update.failed().isEmpty()) {
                NotificationUtils.error("Failed plugin updates: " + update.failed().size());
            }
            refreshInfoContent(registryProxy, infoContent);
        });
    }

    void updateSystemBtnClickEvent() {
        Optional<SystemUpdateResult> result = autoUpdateService.updateSystem(true);
        if (result.isEmpty() || !result.get().isToUpdate()) {
            NotificationUtils.info("No updates found");
            refreshInfoContent(registryProxy, infoContent);
        } else {
            LOG.info("System updated. Restarting....");
            SystemRestartRequiredEvent.fireEvent(registryProxy);
            RestartSystemEvent.fireEvent();
        }
    }

    private static void refreshInfoContent(RegistryProxy registryProxy, ListContent infoContent) {
        String systemVersion = registryProxy.readRegistryOrDefault(RegistryName.SYSTEM_VERSION, "1.0");
        String lastUpdated = registryProxy.readTime(RegistryName.LAST_UPDATE_TIME, "---");
        String lastChecked = registryProxy.readTime(RegistryName.LAST_UPDATE_CHECK_TIME, "---");

        String availableVersion = registryProxy.isSystemToUpdate() ?
                registryProxy.readRegistryOrDefault(RegistryName.AVAILABLE_SYSTEM_VERSION,
                        "---") : "no update";
        String availablePlugin =
                registryProxy.readRegistry(RegistryName.AVAILABLE_PLUGINS_COUNT_TO_UPDATE, Integer.class, 0) > 0 ?
                        registryProxy.readRegistryOrDefault(RegistryName.AVAILABLE_PLUGINS_COUNT_TO_UPDATE,
                                "---") : "no update";

        infoContent.removeAll();
        infoContent.addRow("Last updated", lastUpdated, false);
        infoContent.addRow("Last checked", lastChecked, false);
        infoContent.addRow("Current system version", systemVersion, false);
        infoContent.addRow("Available system version", availableVersion, true);
        infoContent.addRow("Available plugins", availablePlugin, true);
    }

    private void refreshContent() {
        int pluginsToUpdateCount =
                registryProxy.readRegistry(RegistryName.AVAILABLE_PLUGINS_COUNT_TO_UPDATE, Integer.class, 0);
        boolean systemToUpdate = registryProxy.isSystemToUpdate();
        boolean pluginsToUpdate = pluginsToUpdateCount > 0;

        updateSystemBtn.setVisible(systemToUpdate);
        updatePluginBtn.setVisible(pluginsToUpdate);

        refreshInfoContent(registryProxy, infoContent);
    }

    void saveRegistryValue(RegistryName registryName, boolean value) {
        registryProxy.saveRegistry(registryName, value);
        String result = value ? "Enable " : "Disable ";
        NotificationUtils.success(result + "auto update");
    }

    @Override
    public void onShortCutDetected(ShortcutType shortcutType) {
        //shortcut listener not implemented
    }
}
