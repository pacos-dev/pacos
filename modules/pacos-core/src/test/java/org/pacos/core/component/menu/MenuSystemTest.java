package org.pacos.core.component.menu;

import com.vaadin.flow.component.AttachEvent;
import com.vaadin.flow.component.button.Button;
import org.pacos.core.component.registry.proxy.RegistryProxy;
import org.pacos.core.component.registry.service.RegistryName;
import com.vaadin.flow.component.ComponentUtil;
import com.vaadin.flow.component.DetachEvent;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.internal.CurrentInstance;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.config.PluginManagerMock;
import org.config.ProxyMock;
import org.config.VaadinMock;
import org.config.util.TestWindowConfig;
import org.junit.jupiter.api.Test;
import org.pacos.base.session.UserDTO;
import org.pacos.base.session.UserSession;
import org.pacos.core.component.security.domain.Role;
import org.pacos.core.component.variable.dto.UserVariableCollectionDTO;
import org.pacos.core.component.variable.view.plugin.VariablePlugin;
import org.pacos.core.system.proxy.AppProxy;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verifyNoInteractions;

class MenuSystemTest {

    @Test
    void whenBuildMenuThenNoException() {
        VaadinMock.mockSystem();

        AppProxy appProxy = ProxyMock.appProxyMock();
        UserVariableCollectionDTO collectionDTO = UserVariableCollectionDTO.builder()
                .global(true).userId(2).build();
        when(appProxy.getUserVariableCollectionProxy().loadUserCollections(any())).thenReturn(List.of(collectionDTO));
        when(appProxy.getRegistryProxy().isSystemToUpdate()).thenReturn(true);

        PluginManagerMock.mockPluginResources(Map.of("testWindow", new TestWindowConfig()));
        MenuSystem menuSystem = new MenuSystem(appProxy);

        menuSystem.onAttach(attachTo(UI.getCurrent()));
        VariablePlugin variablePlugin = ComponentUtil.getData(UI.getCurrent(), VariablePlugin.class);
        assertNotNull(variablePlugin);
        assertTrue(menuSystem.getChildren().anyMatch(component -> component == variablePlugin));
        assertNull(UserSession.getCurrent().getFromSession("variablePlugin"));
    }

    @Test
    void whenGuestBuildsMenuThenDoNotInitializePersonalVariables() {
        VaadinMock.mockSystem(new UserDTO("Preview guest"));
        AppProxy appProxy = ProxyMock.appProxyMock();
        PluginManagerMock.mockPluginResources(Map.of("testWindow", new TestWindowConfig()));

        MenuSystem menu = new MenuSystem(appProxy);
        UI ui = UI.getCurrent();
        menu.onAttach(attachTo(ui));

        assertNull(ComponentUtil.getData(ui, VariablePlugin.class));
        assertFalse(menu.getChildren().anyMatch(VariablePlugin.class::isInstance));
        verifyNoInteractions(appProxy.getUserVariableCollectionProxy(), appProxy.getUserVariableProxy());

        DetachEvent detach = mock(DetachEvent.class);
        when(detach.getUI()).thenReturn(ui);
        menu.onDetach(detach);

        assertNull(ComponentUtil.getData(ui, VariablePlugin.class));
    }

    @Test
    void whenRegisteredUserHasGuestRoleThenInitializePersonalVariablePlugin() {
        VaadinMock.mockSystem(new UserDTO(3, "registered", null), Set.of(Role.GUEST_ROLE));
        AppProxy appProxy = ProxyMock.appProxyMock();
        UserVariableCollectionDTO collection = UserVariableCollectionDTO.builder()
                .id(12).global(true).userId(3).build();
        when(appProxy.getUserVariableCollectionProxy().loadUserCollections(3)).thenReturn(List.of(collection));
        PluginManagerMock.mockPluginResources(Map.of("testWindow", new TestWindowConfig()));

        MenuSystem menu = new MenuSystem(appProxy);
        menu.onAttach(attachTo(UI.getCurrent()));

        VariablePlugin plugin = ComponentUtil.getData(UI.getCurrent(), VariablePlugin.class);
        assertNotNull(plugin);
        assertTrue(menu.getChildren().anyMatch(component -> component == plugin));
    }

    @Test
    void whenMoveMenuToReplacementUiThenRegisterSameVariablePluginOnlyInNewUi() {
        VaadinMock.mockSystem();

        AppProxy appProxy = ProxyMock.appProxyMock();
        UserVariableCollectionDTO collectionDTO = UserVariableCollectionDTO.builder()
                .global(true).userId(2).build();
        when(appProxy.getUserVariableCollectionProxy().loadUserCollections(any())).thenReturn(List.of(collectionDTO));
        when(appProxy.getRegistryProxy().isSystemToUpdate()).thenReturn(true);
        PluginManagerMock.mockPluginResources(Map.of("testWindow", new TestWindowConfig()));

        MenuSystem menu = new MenuSystem(appProxy);
        UI firstUi = UI.getCurrent();
        menu.onAttach(attachTo(firstUi));
        VariablePlugin plugin = ComponentUtil.getData(firstUi, VariablePlugin.class);
        assertNotNull(plugin);

        UI secondUi = new UI();
        CurrentInstance.set(UI.class, secondUi);

        assertNull(ComponentUtil.getData(secondUi, VariablePlugin.class));

        DetachEvent detach = mock(DetachEvent.class);
        when(detach.getUI()).thenReturn(firstUi);
        menu.onDetach(detach);
        menu.onAttach(attachTo(secondUi));

        assertNull(ComponentUtil.getData(firstUi, VariablePlugin.class));
        assertSame(plugin, ComponentUtil.getData(secondUi, VariablePlugin.class));
    }

    @Test
    void whenPluginUpdateIsAvailableThenIndicateUpdateAndRestoreNormalState() {
        RegistryProxy registry = mock(RegistryProxy.class);
        Button button = new Button();
        when(registry.readRegistry(RegistryName.AVAILABLE_PLUGINS_COUNT_TO_UPDATE, Integer.class, 0))
                .thenReturn(2, 0);

        MenuSystem.refreshAboutButton(button, registry);
        assertEquals("Plugin updates available", button.getElement().getAttribute("aria-label"));

        MenuSystem.refreshAboutButton(button, registry);
        assertEquals("About PacOS", button.getElement().getAttribute("aria-label"));
    }

    private static AttachEvent attachTo(UI ui) {
        AttachEvent attach = mock(AttachEvent.class);
        when(attach.getUI()).thenReturn(ui);
        return attach;
    }
}