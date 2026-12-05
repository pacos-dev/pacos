package org.pacos.core.component.settings.view.config;

import java.util.List;

import org.pacos.base.component.icon.PacosIcon;
import org.pacos.base.window.DesktopWindow;
import org.pacos.base.window.config.WindowConfig;
import org.pacos.core.system.window.OnboardingWindow;
import org.springframework.stereotype.Component;

/**
 * Window configuration for the first-run PacOS guide.
 */
@Component
public class OnboardingWindowConfig implements WindowConfig {

    @Override
    public String title() {
        return "Getting started with PacOS";
    }

    @Override
    public String icon() {
        return PacosIcon.ONBOARD.getUrl();
    }

    @Override
    public Class<? extends DesktopWindow> activatorClass() {
        return OnboardingWindow.class;
    }

    @Override
    public List<String> stylesheets() {
        return List.of("/css/element/onboarding.css");
    }

    @Override
    public boolean isApplication() {
        return false;
    }

    @Override
    public boolean isAllowMultipleInstance() {
        return false;
    }
}
