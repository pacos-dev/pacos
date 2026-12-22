package org.pacos.core.component.settings.view.config;

import org.pacos.base.component.setting.SettingPageLayout;
import org.pacos.base.component.setting.SettingTab;
import org.pacos.base.session.UserSession;
import org.pacos.core.component.settings.view.tab.StorageLayout;
import org.pacos.core.system.service.StorageCleanupService;
import org.pacos.core.system.service.StorageInfoService;
import org.springframework.stereotype.Component;

@Component
public class StorageConfig implements SettingTab {
    private final StorageCleanupService cleanup;
    private final StorageInfoService info;

    public StorageConfig(StorageCleanupService cleanup, StorageInfoService info) {
        this.cleanup = cleanup;
        this.info = info;
    }

    @Override
    public String getId() {
        return "system.storage";
    }

    @Override
    public String getTitle() {
        return "Storage";
    }

    @Override
    public String[] getGroup() {
        return new String[] { "System" };
    }

    @Override
    public int getOrder() {
        return 100;
    }

    @Override
    public boolean shouldBeDisplayed(UserSession session) {
        return session != null && session.isAdminSession();
    }

    @Override
    public String getSearchIndex() {
        return "storage disk capacity library cleanup obsolete files";
    }

    @Override
    public SettingPageLayout generateContent() {
        return new StorageLayout(cleanup, info);
    }
}
