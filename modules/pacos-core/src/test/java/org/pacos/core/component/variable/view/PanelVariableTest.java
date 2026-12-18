package org.pacos.core.component.variable.view;

import com.vaadin.flow.component.UI;

import org.config.VaadinMock;
import org.junit.jupiter.api.Test;
import org.pacos.base.event.ModuleEvent;
import org.pacos.core.component.variable.proxy.UserVariableCollectionProxy;
import org.pacos.core.component.variable.proxy.UserVariableProxy;
import org.pacos.core.component.variable.view.config.VariableConfig;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class PanelVariableTest {

    @Test
    void whenInitializeThenNoException() {
        VaadinMock.mockSystem();
        assertDoesNotThrow(this::createPanel);
    }

    @Test
    void whenCloseRequestedWithEmptyWorkspaceThenShutdownWindow() {
        var system = VaadinMock.mockSystem();
        var panel = createPanel();

        panel.getWindowHeader().getCloseBtn().click();

        verify(system).notify(ModuleEvent.MODULE_SHUTDOWN, panel);
    }

    @Test
    void whenWindowDisposedThenIgnoreSubsequentCloseRequest() {
        var system = VaadinMock.mockSystem();
        var panel = createPanel();

        panel.close();
        panel.getWindowHeader().getCloseBtn().click();

        verify(system, never()).notify(ModuleEvent.MODULE_SHUTDOWN, panel);
        verify(system.getShortcutManager()).unregisterAll(panel);
    }

    @Test
    void whenCloseRequestedAfterRefreshThenShutdownWindow() {
        var system = VaadinMock.mockSystem();
        var panel = createPanel();
        UI previous = UI.getCurrent();
        UI replacement = mock(UI.class);
        panel.restoreUiOwner(replacement);
        UI.setCurrent(replacement);
        try {
            panel.getWindowHeader().getCloseBtn().click();
            verify(system).notify(ModuleEvent.MODULE_SHUTDOWN, panel);
        } finally {
            UI.setCurrent(previous);
        }
    }

    private PanelVariable createPanel() {
        return new PanelVariable(new VariableConfig(), mock(UserVariableCollectionProxy.class),
                mock(UserVariableProxy.class));
    }
}
