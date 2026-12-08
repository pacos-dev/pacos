package org.pacos.core.component.settings.view.config;

import org.pacos.base.component.setting.SettingPageLayout;
import org.pacos.base.component.setting.SettingTab;
import org.pacos.base.component.setting.SettingTabId;
import org.pacos.base.component.setting.SettingTabName;
import org.pacos.base.session.UserSession;
import org.pacos.core.component.filepicker.service.FilePickerPolicyService;
import org.pacos.core.component.security.domain.Role;
import org.pacos.core.component.security.service.RoleService;
import org.pacos.core.component.settings.view.tab.FilePickerLayout;
import org.springframework.stereotype.Component;

@Component
public class FilePickerConfig implements SettingTab {

    private final FilePickerPolicyService policyService;
    private final RoleService roleService;

    public FilePickerConfig(FilePickerPolicyService policyService, RoleService roleService) {
        this.policyService = policyService;
        this.roleService = roleService;
    }

    @Override
    public String getId() {
        return SettingTabId.FILE_PICKER.getId();
    }

    @Override
    public String getTitle() {
        return SettingTabName.FILE_PICKER.getName();
    }

    @Override
    public SettingPageLayout generateContent() {
        return new FilePickerLayout(policyService, roleService);
    }

    @Override
    public int getOrder() {
        return 20;
    }

    @Override
    public String[] getGroup() {
        return new String[] { "System" };
    }

    @Override
    public boolean shouldBeDisplayed(UserSession userSession) {
        return userSession.getUser().isAdminSession() || userSession.hasRole(Role.ROOT_ROLE);
    }

    @Override
    public String getSearchIndex() {
        return FilePickerLayout.getSearchIndex();
    }
}
