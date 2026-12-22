package org.pacos.core.component.settings.view.config;

import org.pacos.base.component.setting.SettingPageLayout;
import org.pacos.base.component.setting.SettingTab;
import org.pacos.base.component.setting.SettingTabId;
import org.pacos.base.component.setting.SettingTabName;
import org.pacos.base.session.UserSession;
import org.pacos.core.component.registry.proxy.RegistryProxy;
import org.pacos.core.component.settings.view.tab.SystemUpdateTabLayout;
import org.pacos.core.system.service.AutoUpdateService;
import org.pacos.core.system.service.StorageCleanupService;
import org.pacos.core.component.settings.view.tab.StorageCleanupLayout;
import org.springframework.stereotype.Component;

@Component
public class SystemUpdateConfig implements SettingTab {

    private final RegistryProxy registryProxy;
    private final AutoUpdateService autoUpdateService;

    private final StorageCleanupService cleanup;

    public SystemUpdateConfig(RegistryProxy registryProxy, AutoUpdateService autoUpdateService, StorageCleanupService cleanup) {
        this.registryProxy = registryProxy;
        this.autoUpdateService = autoUpdateService;
        this.cleanup = cleanup;
    }

    @Override
    public String getId() {
        return SettingTabId.SYSTEM_UPDATE.getId();
    }

    @Override
    public String getTitle() {
        return SettingTabName.SYSTEM_UPDATE.getName();
    }

    @Override
    public SettingPageLayout generateContent() {
        var layout = new SystemUpdateTabLayout(registryProxy, autoUpdateService);
        layout.add(new StorageCleanupLayout(cleanup));
        return layout;
    }

    @Override
    public int getOrder() {
        return 101;
    }

    public boolean shouldBeDisplayed(UserSession userSession) {
        return true;
    }

    @Override
    public String getSearchIndex() {
        return SystemUpdateTabLayout.getSearchIndex();
    }

    @Override
    public String[] getGroup() {
        return new String[]{SettingTabName.SYSTEM.getName()};
    }

}
