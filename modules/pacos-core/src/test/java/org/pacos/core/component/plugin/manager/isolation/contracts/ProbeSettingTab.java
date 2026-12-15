package org.pacos.core.component.plugin.manager.isolation.contracts;

import org.pacos.base.component.setting.SettingPageLayout;
import org.pacos.base.component.setting.SettingTab;
import org.pacos.base.session.UserSession;
import org.pacos.base.window.shortcut.ShortcutType;

public final class ProbeSettingTab implements SettingTab {

    @Override
    public String getTitle() {
        return "Isolation probe";
    }

    @Override
    public SettingPageLayout generateContent() {
        return new Page();
    }

    @Override
    public int getOrder() {
        return 0;
    }

    @Override
    public boolean shouldBeDisplayed(UserSession session) {
        return true;
    }

    public static final class Page extends SettingPageLayout {

        @Override
        // The isolation fixture has no shortcut actions; only its loading and unloading are exercised.
        @SuppressWarnings("java:S1186")
        public void onShortCutDetected(ShortcutType shortcutType) {
        }
    }
}
