package org.pacos.core.component.plugin.view.plugin;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.internal.CurrentInstance;
import java.util.List;
import java.util.concurrent.RejectedExecutionException;

import org.config.ProxyMock;
import org.config.VaadinMock;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.pacos.base.event.ModuleEvent;
import org.pacos.base.session.UserDTO;
import org.pacos.base.utils.notification.NotificationUtils;
import org.pacos.config.repository.data.AppRepository;
import org.pacos.config.repository.info.Plugin;
import org.pacos.core.component.plugin.dto.PluginDTO;
import org.pacos.core.component.plugin.proxy.PluginProxy;
import org.pacos.core.component.plugin.service.PluginDownloadState;
import org.pacos.core.component.plugin.service.PluginInstallService;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PluginListTest {

    @AfterEach
    void clearVaadinContext() {
        CurrentInstance.clearAll();
    }

    @Test
    void whenDownloadAndInstallationEventsArriveThenUpdateTheMatchingRows() {
        var uiSystem = VaadinMock.mockSystem();
        PluginDTO release = prepareInstalledList().getFirst();
        PluginDTO snapshot = new PluginDTO(new Plugin("org.pacos", "preview", "", "2.0-SNAPSHOT", "", ""));
        PluginList list = new PluginList(ProxyMock.pluginProxyMock(),
                new PluginHandler(List.of(), List.of(release, snapshot), AppRepository.pluginRepo()),
                Mockito.mock(PluginDetails.class));
        UI.getCurrent().add(list);
        Button releaseButton = installButton(list);
        Button snapshotButton = list.getChildren().skip(1).findFirst().orElseThrow().getChildren()
                .filter(Button.class::isInstance).map(Button.class::cast).findFirst().orElseThrow();

        uiSystem.notify(ModuleEvent.PLUGIN_DOWNLOAD_STATE_CHANGED,
                new PluginDownloadState(release, DownloadPluginStatus.DOWNLOADING));
        assertEquals("Downloading", releaseButton.getText());
        assertFalse(releaseButton.isEnabled());
        assertEquals("Install", snapshotButton.getText());

        uiSystem.notify(ModuleEvent.PLUGIN_INSTALLED, release);
        uiSystem.notify(ModuleEvent.PLUGIN_INSTALLED, snapshot.forInstalledVersion("2.0-20260101.120000-1"));
        assertEquals("Installed", releaseButton.getText());
        assertFalse(releaseButton.isVisible());
        assertEquals("Check for update", snapshotButton.getText());
        assertTrue(snapshotButton.isEnabled());
    }

    @Test
    void whenDisplayInstalledModeThenNoException() {
        VaadinMock.mockSystem();
        PluginProxy pluginProxy = ProxyMock.pluginProxyMock();
        PluginDetails details = Mockito.mock(PluginDetails.class);
        PluginDTO installed = new PluginDTO(new Plugin("org.pacos", "test", "", "1.0", "", ""));
        PluginDTO inMarket = new PluginDTO(new Plugin("org.pacos", "test", "", "1.1", "", ""));

        PluginHandler handler = new PluginHandler(List.of(installed), List.of(inMarket),
                AppRepository.pluginRepo());
        assertDoesNotThrow(() -> new PluginList(pluginProxy, handler, details));
    }

    @Test
    void whenDisplayMarketPlaceModeThenNoException() {
        VaadinMock.mockSystem();
        PluginProxy pluginProxy = ProxyMock.pluginProxyMock();
        PluginDetails details = Mockito.mock(PluginDetails.class);

        PluginHandler handler = new PluginHandler(prepareInstalledList(), prepareMarketList(),
                AppRepository.pluginRepo());
        assertDoesNotThrow(() -> new PluginList(pluginProxy, handler, details));
    }

    @Test
    void whenInstallPluginWithoutPermissionThenDoNotStartDownload() {
        VaadinMock.mockSystem(new UserDTO(3, "limited", 0));
        PluginProxy pluginProxy = Mockito.mock(PluginProxy.class);
        PluginDTO plugin = new PluginDTO(new Plugin("org.pacos", "test", "", "1.0", "", ""));
        PluginHandler handler = new PluginHandler(List.of(), List.of(plugin), AppRepository.pluginRepo());
        PluginList pluginList = new PluginList(pluginProxy, handler, Mockito.mock(PluginDetails.class));
        Button installButton = installButton(pluginList);

        assertFalse(installButton.isEnabled());
        pluginList.installPlugin(plugin);

        verify(pluginProxy, never()).getPluginInstallService();
    }

    @Test
    void whenInstallPluginFromInstallerWithoutPermissionThenStartDownload() {
        VaadinMock.mockSystem(new UserDTO(3, "limited", 0));
        PluginProxy pluginProxy = Mockito.mock(PluginProxy.class);
        PluginInstallService installService = Mockito.mock(PluginInstallService.class);
        when(pluginProxy.getPluginInstallService()).thenReturn(installService);
        PluginDTO plugin = new PluginDTO(new Plugin("org.pacos", "test", "", "1.0", "", ""));
        PluginHandler handler = new PluginHandler(List.of(), List.of(plugin), AppRepository.pluginRepo());
        PluginList pluginList = new PluginList(pluginProxy, handler, Mockito.mock(PluginDetails.class), true);
        Button installButton = installButton(pluginList);

        assertTrue(installButton.isEnabled());
        pluginList.installPlugin(plugin);

        assertEquals("Waiting…", installButton.getText());
        assertFalse(installButton.isEnabled());
        pluginList.installPlugin(plugin);
        verify(installService).downloadAndInstallPluginFromRemote(plugin, AppRepository.pluginRepo());
    }

    @Test
    void whenDownloadQueueRejectsInstallThenKeepInstallButtonAvailable() {
        VaadinMock.mockSystem();
        PluginProxy pluginProxy = Mockito.mock(PluginProxy.class);
        PluginInstallService installService = Mockito.mock(PluginInstallService.class);
        when(pluginProxy.getPluginInstallService()).thenReturn(installService);
        PluginDTO plugin = prepareInstalledList().getFirst();
        AppRepository repository = AppRepository.pluginRepo();
        doThrow(new RejectedExecutionException()).when(installService).downloadAndInstallPluginFromRemote(plugin, repository);
        PluginList list = new PluginList(pluginProxy, new PluginHandler(List.of(), List.of(plugin), repository),
                Mockito.mock(PluginDetails.class));

        try (var notifications = Mockito.mockStatic(NotificationUtils.class)) {
            installButton(list).click();

            assertEquals("Install", installButton(list).getText());
            assertTrue(installButton(list).isEnabled());
            notifications.verify(() -> NotificationUtils.error("Plugin installation queue is busy. Try again."));
        }
    }

    @Test
    void whenSetErrorStatusWithoutPermissionThenKeepButtonDisabled() {
        VaadinMock.mockSystem(new UserDTO(3, "limited", 0));
        PluginDTO plugin = new PluginDTO(new Plugin("org.pacos", "test", "", "1.0", "", ""));
        Button button = new Button();
        button.setEnabled(false);

        PluginList.setBtnStatus(plugin, button, Mockito.mock(PluginDetails.class), DownloadPluginStatus.ERROR);

        assertFalse(button.isEnabled());
    }

    @Test
    void whenSetErrorStatusInInstallerWithoutPermissionThenEnableRetry() {
        VaadinMock.mockSystem(new UserDTO(3, "limited", 0));
        PluginDTO plugin = new PluginDTO(new Plugin("org.pacos", "test", "", "1.0", "", ""));
        Button button = new Button();
        button.setEnabled(false);

        PluginList.setBtnStatus(plugin, button, Mockito.mock(PluginDetails.class), DownloadPluginStatus.ERROR, true);

        assertTrue(button.isEnabled());
    }

    @Test
    void whenRowClickedThenShowDetails() {
        PluginDetails details = Mockito.mock(PluginDetails.class);
        PluginDTO installed = new PluginDTO(new Plugin("org.pacos", "test", "", "1.0", "", ""));
        Button button = new Button();

        PluginList.onPluginRowClickEvent(details, installed, button);

        verify(details).showForPlugin(installed);
        verify(details).setBtnAndSynchronize(button);
    }

    @Test
    void whenSetStatusThenNoException() {
        PluginDetails details = Mockito.mock(PluginDetails.class);
        PluginDTO installed = new PluginDTO(new Plugin("org.pacos", "test", "", "1.0", "", ""));

        for (DownloadPluginStatus status : DownloadPluginStatus.values()) {
            assertDoesNotThrow(() -> PluginList.setBtnStatus(installed, new Button(), details, status));
        }
    }

    @Test
    void whenFilterMatchesPluginNameAuthorOrArtifactThenOnlyMatchingRowsAreVisible() {
        VaadinMock.mockSystem();
        List<PluginDTO> plugins = prepareMarketList();
        plugins.getFirst().setName("Data Explorer");
        plugins.get(1).setAuthor("PacOS Team");
        PluginList list = new PluginList(ProxyMock.pluginProxyMock(),
                new PluginHandler(List.of(), plugins, AppRepository.pluginRepo()),
                Mockito.mock(PluginDetails.class));

        assertEquals(1, list.filter("  TEST2  "));
        assertEquals(1, list.filter("Data Explorer"));
        assertEquals(1, list.filter("PacOS Team"));
        assertEquals(3, list.filter(""));
        assertEquals(0, list.filter("not found"));
    }

    private Button installButton(PluginList pluginList) {
        return pluginList.getChildren()
                .flatMap(Component::getChildren)
                .filter(Button.class::isInstance)
                .map(Button.class::cast)
                .findFirst()
                .orElseThrow();
    }

    private List<PluginDTO> prepareInstalledList() {
        PluginDTO installed = new PluginDTO(new Plugin("org.pacos", "test", "", "1.0", "", ""));
        return List.of(installed);
    }

    private List<PluginDTO> prepareMarketList() {
        PluginDTO installed = new PluginDTO(new Plugin("org.pacos", "test", "", "1.0", "", ""));
        PluginDTO newVersion = new PluginDTO(new Plugin("org.pacos", "test", "", "1.1", "", ""));
        PluginDTO newPlugin = new PluginDTO(new Plugin("org.pacos", "test2", "", "1.1", "", ""));
        return List.of(installed, newVersion, newPlugin);
    }
}
