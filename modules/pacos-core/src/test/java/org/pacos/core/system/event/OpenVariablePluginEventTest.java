package org.pacos.core.system.event;

import org.config.VaadinMock;
import org.junit.jupiter.api.Test;
import org.pacos.base.event.UISystem;
import org.pacos.base.session.UserDTO;
import org.pacos.core.component.registry.proxy.RegistryProxy;
import org.pacos.core.component.user.view.config.UserGuestSessionConfig;
import org.pacos.core.component.variable.view.plugin.VariablePlugin;

import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class OpenVariablePluginEventTest {
    @Test
    void whenUserIsNotGuestThenOpenVariablePlugin() {
        VaadinMock.mockSystem();
        RegistryProxy proxy = mock(RegistryProxy.class);
        VariablePlugin pluginProxy = mock(VariablePlugin.class);
        OpenVariablePluginEvent.fireEvent(UISystem.getCurrent(), pluginProxy, proxy);
        verify(pluginProxy).open();
    }


    @Test
    void whenUserIsGuestAndRegistrationIsAllowedThenOpenRegistrationPanel() {
        VaadinMock.mockSystem(new UserDTO("guest"));
        RegistryProxy proxy = mock(RegistryProxy.class);
        doReturn(true).when(proxy).isRegistrationPanelEnabled();

        OpenVariablePluginEvent.fireEvent(UISystem.getCurrent(), null, proxy);
        verify(UISystem.getCurrent().getWindowManager()).showWindow(UserGuestSessionConfig.class);
    }

    @Test
    void whenUserIsGuestAndRegistrationIsNotAllowedThenDoNotOpenRegistrationPanel() {
        VaadinMock.mockSystem(new UserDTO("guest"));
        RegistryProxy proxy = mock(RegistryProxy.class);
        doReturn(false).when(proxy).isRegistrationPanelEnabled();

        OpenVariablePluginEvent.fireEvent(UISystem.getCurrent(), null, proxy);

        verifyNoInteractions(UISystem.getCurrent().getWindowManager());
    }
}