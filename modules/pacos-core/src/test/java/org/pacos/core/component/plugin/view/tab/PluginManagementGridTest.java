package org.pacos.core.component.plugin.view.tab;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.checkbox.Checkbox;
import com.vaadin.flow.component.html.Image;
import com.vaadin.flow.component.menubar.MenuBar;
import com.vaadin.flow.component.popover.Popover;
import org.config.VaadinMock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mockito;
import org.pacos.core.component.plugin.dto.PluginDTO;
import org.pacos.core.component.plugin.manager.PluginManager;
import org.pacos.core.component.plugin.manager.PluginState;
import org.pacos.core.component.plugin.manager.type.PluginStatusEnum;
import org.pacos.core.component.plugin.proxy.PluginProxy;
import org.pacos.core.component.plugin.service.PluginService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PluginManagementGridTest {

    private PluginProxy pluginProxy;
    private PluginManagementGrid pluginGrid;
    private PluginState pluginState;

    @BeforeEach
    void setUp() {
        PluginService pluginService = Mockito.mock(PluginService.class);
        PluginManager pluginManager = Mockito.mock(PluginManager.class);
        pluginProxy = Mockito.mock(PluginProxy.class);
        when(pluginProxy.getPluginService()).thenReturn(pluginService);
        when(pluginProxy.getPluginManager()).thenReturn(pluginManager);
        pluginState = new PluginState();
        when(pluginProxy.getPluginState()).thenReturn(pluginState);
        VaadinMock.mockSystem();
        this.pluginGrid = Mockito.spy(new PluginManagementGrid(pluginProxy, pluginManager));
    }

    @Test
    void whenGetStatusIconThenReturnComponent() {
        for (PluginStatusEnum status : PluginStatusEnum.values()) {
            assertNotNull(PluginManagementGrid.getStatusIcon(status));
        }
    }

    @Test
    void whenGetBtnTextThenReturnValue() {
        for (PluginStatusEnum status : PluginStatusEnum.values()) {
            assertNotNull(PluginManagementGrid.getButtonText(status));
        }
    }

    @Test
    void whenPluginFileIsMissingThenStatusExplainsHowToRecover() {
        var plugin = new PluginDTO();
        plugin.setGroupId("org.pacos.plugin");
        plugin.setArtifactName("database");
        plugin.setName("Database viewer");
        plugin.setVersion("3.1");

        var status = PluginManagementGrid.createStatusCell(plugin, PluginStatusEnum.FILE_MISSING);
        var detail = status.getChildren().filter(Button.class::isInstance).map(Button.class::cast)
                .findFirst().orElseThrow();
        var recovery = status.getChildren().filter(Popover.class::isInstance).map(Popover.class::cast)
                .findFirst().orElseThrow();

        assertEquals("File missing", detail.getText());
        assertSame(detail, recovery.getTarget());
        assertTrue(recovery.isOpenOnHover());
        assertTrue(recovery.isOpenOnFocus());
        assertTrue(recovery.isOpenOnClick());
        String text = recovery.getElement().getTextRecursively();
        assertTrue(text.contains("Database viewer 3.1"));
        assertTrue(text.contains("database-3.1.jar"));
        assertTrue(text.contains("Retry start"));
        assertTrue(text.contains("Uninstall"));
        assertTrue(text.contains("App Center"));
    }

    @Test
    void whenRenderIconColumnThenGetImager() {
        PluginDTO pluginDTO = new PluginDTO();
        pluginDTO.setArtifactName("pacos");
        pluginDTO.setGroupId("org.pacos");
        pluginDTO.setVersion("1.0.0");
        assertNotNull(pluginGrid.getImage(pluginDTO));
    }

    @Test
    void whenSetAutoStartToFalseThenDisablePluginAutoStart() {
        PluginDTO pluginDTO = new PluginDTO();
        pluginDTO.setDisabled(false);
        pluginDTO.setGroupId("org.pacos");
        pluginDTO.setArtifactName("monitor");
        pluginDTO.setVersion("1.0");
        pluginState.addPlugin(pluginDTO);
        Checkbox checkbox = PluginManagementGrid.createCheckboxForAutoStartConfig(pluginProxy,pluginDTO);
        assertEquals(true, checkbox.getValue());
        checkbox.setValue(false);
        verify(pluginProxy.getPluginService()).disablePlugin(pluginDTO);
    }

    @Test
    void whenSetAutoStartToTrueThenEnablePluginAutoStart() {
        PluginDTO pluginDTO = new PluginDTO();
        pluginDTO.setDisabled(true);
        pluginDTO.setGroupId("org.pacos");
        pluginDTO.setArtifactName("monitor");
        pluginDTO.setVersion("1.0");
        pluginState.addPlugin(pluginDTO);
        Checkbox checkbox = PluginManagementGrid.createCheckboxForAutoStartConfig(pluginProxy,pluginDTO);
        assertEquals(false, checkbox.getValue());
        checkbox.setValue(true);
        verify(pluginProxy.getPluginService()).enablePlugin(pluginDTO);
    }

    @ParameterizedTest
    @EnumSource(PluginStatusEnum.class)
    void whenPluginIsDisabledThenStartPlugin(PluginStatusEnum statusEnum){
        PluginDTO pluginDTO = new PluginDTO();
        pluginDTO.setGroupId("org.pacos");
        pluginDTO.setArtifactName("pacos");
        pluginDTO.setVersion("1.0.0");
        pluginState.setState(pluginDTO,statusEnum);
        Button btn = pluginGrid.createStartStopButtonForPlugin(pluginDTO,statusEnum);
        btn.click();
        if (!statusEnum.canProcess()) {
            Mockito.verifyNoInteractions(pluginProxy.getPluginManager());
        } else if (pluginState.getState(pluginDTO).canRun()) {
            verify(pluginProxy.getPluginManager()).startPlugin(pluginDTO);
        }else{
            verify(pluginProxy.getPluginManager()).stopPlugin(pluginDTO);
        }

    }

    @Test
    void whenGridIsInitializedThenActionsAreFrozenAndColumnsAreCompact() {
        assertEquals(4, pluginGrid.getColumns().size());
        assertTrue(pluginGrid.getColumns().get(3).isFrozenToEnd());
        assertEquals("140px", pluginGrid.getColumns().get(3).getWidth());
        assertEquals(0, pluginGrid.getColumns().get(3).getFlexGrow());
    }

    @Test
    void whenPluginStateChangesThenKeepTheGridDataProvider() {
        PluginDTO plugin = new PluginDTO();
        plugin.setGroupId("org.pacos.plugin");
        plugin.setArtifactName("monitor");
        plugin.setVersion("1.0");
        pluginState.addPlugin(plugin);
        pluginGrid.refreshPluginRow(plugin);
        var provider = pluginGrid.getDataProvider();

        pluginState.setState(plugin, PluginStatusEnum.INITIALIZATION);
        pluginGrid.refreshPluginRow(plugin);
        pluginState.setState(plugin, PluginStatusEnum.ON);
        pluginGrid.refreshPluginRow(plugin);
        pluginState.setState(plugin, PluginStatusEnum.SHUTDOWN);
        pluginGrid.refreshPluginRow(plugin);
        pluginState.setState(plugin, PluginStatusEnum.OFF);
        pluginGrid.refreshPluginRow(plugin);

        assertSame(provider, pluginGrid.getDataProvider());
        assertEquals(1, pluginGrid.getListDataView().getItemCount());
    }

    @Test
    void whenRenderOfficialPluginThenShowPacosSource() {
        var plugin = createPlugin();
        plugin.setRepoUrl(org.pacos.config.repository.data.AppRepository.DEFAULT_PLUGIN_REPOSITORY_URL);
        Mockito.doReturn(new Image()).when(pluginGrid).getImage(plugin);
        var cell = pluginGrid.createPluginCell(plugin);
        assertTrue(cell.getElement().getTextRecursively().contains("PacOS"));
        assertTrue(cell.getElement().getTextRecursively().contains("1.0"));
    }

    @Test
    void whenRenderManualPluginThenShowManualSource() {
        var plugin = createPlugin();
        plugin.setName(" ");
        Mockito.doReturn(new Image()).when(pluginGrid).getImage(plugin);
        var cell = pluginGrid.createPluginCell(plugin);
        assertTrue(cell.getElement().getTextRecursively().contains("Manual"));
        assertTrue(cell.getElement().getTextRecursively().contains("monitor"));
    }

    @Test
    void whenRenderPluginWithRemovedRepositoryThenShowExternalSource() {
        var plugin = createPlugin();
        plugin.setRepoUrl("https://external.example/repo");
        Mockito.doReturn(new Image()).when(pluginGrid).getImage(plugin);
        assertTrue(pluginGrid.createPluginCell(plugin).getElement().getTextRecursively().contains("External"));
    }

    @Test
    void whenRenderPluginWithConfiguredRepositoryThenShowRepositoryName() {
        var repositoryService = Mockito.mock(org.pacos.core.component.repository.service.PluginRepositoryService.class);
        var repository = new org.pacos.core.component.repository.domain.PluginRepository("Custom", "https://external.example/repo");
        when(repositoryService.findAll()).thenReturn(java.util.List.of(repository));
        when(pluginProxy.getPluginRepositoryService()).thenReturn(repositoryService);
        var grid = Mockito.spy(new PluginManagementGrid(pluginProxy, pluginProxy.getPluginManager()));
        var plugin = createPlugin();
        plugin.setRepoUrl(repository.getUrl());
        Mockito.doReturn(new Image()).when(grid).getImage(plugin);
        assertTrue(grid.createPluginCell(plugin).getElement().getTextRecursively().contains("Custom"));
    }

    @Test
    void whenRenderPluginStatusThenReturnStatusComponent() {
        assertNotNull(PluginManagementGrid.createStatusCell(createPlugin(), PluginStatusEnum.ON));
    }

    @Test
    void whenRenderActionsThenShowLifecycleLogsAndUninstall() {
        var plugin = createPlugin();
        pluginState.setState(plugin, PluginStatusEnum.ON);
        var menu = (MenuBar) pluginGrid.createActionsCell(plugin);
        var items = menu.getItems().getFirst().getSubMenu().getItems();
        assertEquals(3, items.size());
        assertTrue(items.get(0).getElement().getTextRecursively().contains("Turn off"));
        assertTrue(items.get(1).getElement().getTextRecursively().contains("View logs"));
        assertTrue(items.get(2).getElement().getTextRecursively().contains("Uninstall plugin"));
    }

    @Test
    void whenRenderRemovedPluginThenDisableActions() {
        var plugin = createPlugin();
        pluginState.addPlugin(plugin);
        pluginState.removePlugin(plugin);
        assertNotNull(PluginManagementGrid.createStatusCell(plugin, null));
        var menu = (MenuBar) pluginGrid.createActionsCell(plugin);
        assertFalse(menu.getItems().getFirst().isEnabled());
        assertFalse(pluginGrid.createStartStopButtonForPlugin(plugin, null).isEnabled());
        assertFalse(PluginManagementGrid.createCheckboxForAutoStartConfig(pluginProxy, plugin).isEnabled());
    }

    @Test
    void whenClickStaleAutoStartThenDoNotUpdatePlugin() {
        var plugin = createPlugin();
        pluginState.addPlugin(plugin);
        var checkbox = PluginManagementGrid.createCheckboxForAutoStartConfig(pluginProxy, plugin);
        pluginState.removePlugin(plugin);
        checkbox.setValue(false);
        Mockito.verifyNoInteractions(pluginProxy.getPluginService());
    }

    private PluginDTO createPlugin() {
        var plugin = new PluginDTO();
        plugin.setGroupId("org.pacos.plugin");
        plugin.setArtifactName("monitor");
        plugin.setName("Monitor");
        plugin.setVersion("1.0");
        return plugin;
    }
}
