package org.pacos.core.component.settings.view.config;

import org.pacos.base.component.setting.SettingPageLayout;
import org.pacos.base.component.setting.SettingTab;
import org.pacos.base.component.setting.SettingTabId;
import org.pacos.base.component.setting.SettingTabName;
import org.pacos.base.session.UserSession;
import org.pacos.core.component.settings.service.ResourceManagementService;
import org.pacos.core.component.settings.view.tab.ResourceManagementLayout;
import org.springframework.stereotype.Component;

@Component
public class ResourceManagementConfig implements SettingTab {

    private final ResourceManagementService service;

    public ResourceManagementConfig(ResourceManagementService service) {
        this.service = service;
    }

    @Override
    public String getId() {
        return SettingTabId.RESOURCE_MANAGEMENT.getId();
    }

    @Override
    public String getTitle() {
        return SettingTabName.RESOURCE_MANAGEMENT.getName();
    }

    @Override
    public String[] getGroup() {
        return new String[]{SettingTabName.SYSTEM.getName()};
    }

    @Override
    public int getOrder() {
        return 30;
    }

    @Override
    public boolean shouldBeDisplayed(UserSession userSession) {
        return ResourceManagementService.canManage(userSession);
    }

    @Override
    public SettingPageLayout generateContent() {
        return new ResourceManagementLayout(service);
    }

    @Override
    public String getSearchIndex() {
        return ResourceManagementLayout.getSearchIndex();
    }
}
