package org.pacos.core.component.menu;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.icon.SvgIcon;
import java.util.List;

import org.config.VaadinMock;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.pacos.base.event.UISystem;
import org.pacos.base.session.UserSession;
import org.pacos.core.system.proxy.AppProxy;
import org.pacos.core.system.window.OnboardingWindow;
import org.pacos.theme.AppearanceSelector;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

class UserPanelPopoverTest {

    @Test
    void whenCurrentUserIsEligibleThenCreatePopoverWithGettingStartedAction() {
        VaadinMock.mockSystem();

        try (MockedStatic<OnboardingWindow> onboardingWindow = mockStatic(OnboardingWindow.class)) {
            onboardingWindow.when(() -> OnboardingWindow.isEligibleUser(UserSession.getCurrent())).thenReturn(true);

            UserPanelPopover popover = new UserPanelPopover(mock(AppProxy.class), mock(UISystem.class));

            assertNotNull(popover);
            assertEquals(3, popover.getChildren()
                    .flatMap(Component::getChildren)
                    .flatMap(Component::getChildren)
                    .filter(SvgIcon.class::isInstance)
                    .count());
            onboardingWindow.verify(() -> OnboardingWindow.isEligibleUser(UserSession.getCurrent()));
        }
    }

    @Test
    void whenOpenUserPanelThenProvideLightSystemAndDarkAppearanceOptions() {
        VaadinMock.mockSystem();
        UserPanelPopover popover = new UserPanelPopover(mock(AppProxy.class), mock(UISystem.class));

        AppearanceSelector selector = popover.getChildren().flatMap(Component::getChildren)
                .flatMap(Component::getChildren)
                .filter(AppearanceSelector.class::isInstance)
                .map(AppearanceSelector.class::cast)
                .findFirst().orElseThrow();

        List<String> options = selector.getChildren().filter(Button.class::isInstance)
                .map(button -> button.getElement().getAttribute("aria-label")).toList();
        assertEquals(List.of("Light mode", "System default", "Dark mode"), options);
    }
}
