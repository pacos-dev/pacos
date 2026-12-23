package org.pacos.core.component.plugin.view.window.tab;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.textfield.TextField;
import java.util.List;

import org.config.ProxyMock;
import org.config.VaadinMock;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.pacos.base.event.UISystem;
import org.pacos.base.session.UserDTO;
import org.pacos.base.window.config.impl.ConfirmationWindowConfig;
import org.pacos.config.repository.data.AppRepository;
import org.pacos.config.repository.info.Plugin;
import org.pacos.core.component.plugin.event.RefreshAvailablePluginEvent;
import org.pacos.core.component.plugin.proxy.PluginProxy;
import org.pacos.core.component.plugin.view.plugin.PluginListView;
import org.pacos.core.component.repository.domain.PluginRepository;
import org.pacos.core.component.repository.service.PluginRepositoryService;
import org.pacos.core.component.repository.service.RepositoryFieldException;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MarketplaceViewTest {

    private MockedStatic<RefreshAvailablePluginEvent> refreshEvent;

    @BeforeEach
    void isolateRepositoryRefresh() {
        refreshEvent = mockStatic(RefreshAvailablePluginEvent.class);
    }

    @AfterEach
    void releaseRepositoryRefresh() {
        refreshEvent.close();
    }


    @Test
    void whenInitializedThenNoException() {
        PluginProxy pluginProxy = ProxyMock.pluginProxyMock();
        VaadinMock.mockSystem();

        assertDoesNotThrow(() -> new MarketplaceView(pluginProxy));
    }

    @Test
    void whenRepositoryIsSelectedThenRepositoryServiceSelectsIt() {
        VaadinMock.mockSystem();
        PluginProxy pluginProxy = ProxyMock.pluginProxyMock();
        PluginRepositoryService repositoryService = pluginProxy.getPluginRepositoryService();
        PluginRepository selected = repository(1L);
        PluginRepository next = repository(2L);
        when(repositoryService.findAll()).thenReturn(List.of(selected, next));
        when(repositoryService.getSelectedRepository()).thenReturn(selected);
        when(repositoryService.toAppRepository(selected)).thenReturn(AppRepository.pluginRepo());
        when(repositoryService.toAppRepository(next)).thenReturn(AppRepository.pluginRepo());

        MarketplaceView view = new MarketplaceView(pluginProxy);
        ComboBox<PluginRepository> selector = findSelector(view);

        selector.setValue(next);

        verify(repositoryService).selectRepository(2L);
        assertEquals(next, selector.getValue());
    }

    @Test
    void whenRepositorySelectionFailsThenPreviousRepositoryIsRestored() {
        VaadinMock.mockSystem();
        PluginProxy pluginProxy = ProxyMock.pluginProxyMock();
        PluginRepositoryService repositoryService = pluginProxy.getPluginRepositoryService();
        PluginRepository selected = repository(1L);
        PluginRepository next = repository(2L);
        when(repositoryService.findAll()).thenReturn(List.of(selected, next));
        when(repositoryService.getSelectedRepository()).thenReturn(selected);
        when(repositoryService.toAppRepository(selected)).thenReturn(AppRepository.pluginRepo());
        when(repositoryService.toAppRepository(next)).thenReturn(AppRepository.pluginRepo());
        org.mockito.Mockito.doThrow(new IllegalStateException("Repository unavailable"))
                .when(repositoryService).selectRepository(2L);

        MarketplaceView view = new MarketplaceView(pluginProxy);
        ComboBox<PluginRepository> selector = findSelector(view);

        selector.setValue(next);

        assertEquals(selected, selector.getValue());
    }

    @Test
    void whenUserHasNoManagementPermissionThenRepositorySelectionIsRejected() {
        VaadinMock.mockSystem(new UserDTO(3, "user", 0));
        PluginProxy pluginProxy = ProxyMock.pluginProxyMock();
        PluginRepositoryService repositoryService = pluginProxy.getPluginRepositoryService();
        PluginRepository selected = repository(1L);
        PluginRepository next = repository(2L);
        when(repositoryService.findAll()).thenReturn(List.of(selected, next));
        when(repositoryService.getSelectedRepository()).thenReturn(selected);
        when(repositoryService.toAppRepository(selected)).thenReturn(AppRepository.pluginRepo());

        MarketplaceView view = new MarketplaceView(pluginProxy);
        ComboBox<PluginRepository> selector = findSelector(view);

        assertFalse(selector.isEnabled());
        selector.setValue(next);

        verify(repositoryService, never()).selectRepository(2L);
        assertEquals(selected, selector.getValue());
    }

    @Test
    void whenRepositoryFieldsAreBlankThenMarkBothInvalid() {
        TextField name = new TextField();
        TextField url = new TextField();

        assertFalse(MarketplaceView.validateRepositoryFields(name, url));
        assertTrue(name.isInvalid());
        assertTrue(url.isInvalid());
        assertEquals("Repository name is required", name.getErrorMessage());
        assertEquals("Repository URL is required", url.getErrorMessage());
    }

    @Test
    void whenRepositoryFieldsAreCorrectedThenClearRequiredErrors() {
        TextField name = new TextField();
        TextField url = new TextField();
        MarketplaceView.validateRepositoryFields(name, url);
        name.setValue("Partner");
        url.setValue("https://repo.example.com/maven");

        assertTrue(MarketplaceView.validateRepositoryFields(name, url));
        assertFalse(name.isInvalid());
        assertFalse(url.isInvalid());
    }

    @Test
    void whenRepositoryNameIsRejectedThenShowErrorOnNameField() {
        TextField name = new TextField();
        TextField url = new TextField();

        MarketplaceView.showRepositoryFieldError(name, url,
                new RepositoryFieldException(RepositoryFieldException.Field.NAME, "Duplicate name"));

        assertTrue(name.isInvalid());
        assertEquals("Duplicate name", name.getErrorMessage());
        assertFalse(url.isInvalid());
    }

    @Test
    void whenRepositoryUrlIsRejectedThenShowErrorOnUrlField() {
        TextField name = new TextField();
        TextField url = new TextField();

        MarketplaceView.showRepositoryFieldError(name, url,
                new RepositoryFieldException(RepositoryFieldException.Field.URL, "Invalid URL"));

        assertTrue(url.isInvalid());
        assertEquals("Invalid URL", url.getErrorMessage());
        assertFalse(name.isInvalid());
    }

    @Test
    void whenRemoveRepositoryClickedThenRequireConfirmationBeforeDeletion() {
        UISystem uiSystem = VaadinMock.mockSystem();
        PluginProxy pluginProxy = ProxyMock.pluginProxyMock();
        PluginRepositoryService repositoryService = pluginProxy.getPluginRepositoryService();
        PluginRepository selected = repository(1L);
        PluginRepository other = repository(2L);
        when(repositoryService.findAll()).thenReturn(List.of(selected, other));
        when(repositoryService.getSelectedRepository()).thenReturn(selected);
        when(repositoryService.toAppRepository(selected)).thenReturn(AppRepository.pluginRepo());
        MarketplaceView view = new MarketplaceView(pluginProxy);

        Button remove = view.getChildren()
                .filter(HorizontalLayout.class::isInstance)
                .flatMap(Component::getChildren)
                .filter(Button.class::isInstance)
                .map(Button.class::cast)
                .filter(button -> "Remove repository".equals(button.getElement().getAttribute("aria-label")))
                .findFirst().orElseThrow();
        remove.click();

        verify(uiSystem.getWindowManager()).showModalWindow(any(ConfirmationWindowConfig.class));
        verify(repositoryService, never()).deleteRepository(anyLong());
    }

    @Test
    void whenCallRefreshThenReloadSelectedRepositoryWithoutChangingSelection() {
        VaadinMock.mockSystem();
        PluginProxy pluginProxy = ProxyMock.pluginProxyMock();
        PluginRepositoryService repositoryService = pluginProxy.getPluginRepositoryService();
        PluginRepository selected = repository(1L);
        AppRepository repository = AppRepository.pluginRepo();
        when(repositoryService.findAll()).thenReturn(List.of(selected));
        when(repositoryService.getSelectedRepository()).thenReturn(selected);
        when(repositoryService.toAppRepository(selected)).thenReturn(repository);
        MarketplaceView view = new MarketplaceView(pluginProxy);

        Button refresh = view.getChildren()
                .filter(HorizontalLayout.class::isInstance)
                .flatMap(Component::getChildren)
                .filter(Button.class::isInstance)
                .map(Button.class::cast)
                .filter(button -> "Refresh plugins".equals(button.getElement().getAttribute("aria-label")))
                .findFirst().orElseThrow();
        assertFalse(refresh.isEnabled());
        completeLoading(view, List.of());
        assertTrue(refresh.isEnabled());
        refresh.click();
        assertFalse(refresh.isEnabled());
        clearInvocations(UI.getCurrent());
        completeLoading(view, null);
        assertTrue(refresh.isEnabled());

        refreshEvent.verify(() -> RefreshAvailablePluginEvent.fireEvent(
                eq(repository), same(view), any()), times(2));
        verify(repositoryService, never()).selectRepository(anyLong());
        assertEquals(selected, findSelector(view).getValue());
    }

    @Test
    void whenCallRefreshWithoutManagementPermissionThenReloadCatalog() {
        VaadinMock.mockSystem(new UserDTO(3, "user", 0));
        PluginProxy pluginProxy = ProxyMock.pluginProxyMock();
        PluginRepositoryService repositoryService = pluginProxy.getPluginRepositoryService();
        PluginRepository selected = repository(1L);
        AppRepository repository = AppRepository.pluginRepo();
        when(repositoryService.findAll()).thenReturn(List.of(selected));
        when(repositoryService.getSelectedRepository()).thenReturn(selected);
        when(repositoryService.toAppRepository(selected)).thenReturn(repository);
        MarketplaceView view = new MarketplaceView(pluginProxy);

        List<Button> buttons = view.getChildren()
                .filter(HorizontalLayout.class::isInstance)
                .flatMap(Component::getChildren)
                .filter(Button.class::isInstance)
                .map(Button.class::cast)
                .toList();

        assertEquals(List.of("Refresh plugins", "Add repository", "Remove repository"),
                buttons.stream().map(button -> button.getElement().getAttribute("aria-label")).toList());
        assertFalse(buttons.get(0).isEnabled());
        completeLoading(view, List.of());
        assertTrue(buttons.get(0).isEnabled());
        assertFalse(buttons.get(1).isEnabled());
        assertFalse(buttons.get(2).isEnabled());
        buttons.get(0).click();

        refreshEvent.verify(() -> RefreshAvailablePluginEvent.fireEvent(
                eq(repository), same(view), any()), times(2));
        verify(repositoryService, never()).selectRepository(anyLong());
    }

    private static void completeLoading(MarketplaceView view, List<Plugin> plugins) {
        view.getChildren().filter(PluginListView.class::isInstance)
                .map(PluginListView.class::cast).findFirst().orElseThrow().listLoaded(plugins);
        VaadinMock.executeAllUiCommands();
    }

    private static PluginRepository repository(Long id) {
        PluginRepository repository = org.mockito.Mockito.mock(PluginRepository.class);
        when(repository.getId()).thenReturn(id);
        when(repository.getName()).thenReturn("Repository " + id);
        when(repository.getUrl()).thenReturn("https://repo" + id + ".example.com");
        return repository;
    }

    @SuppressWarnings("unchecked")
    private static ComboBox<PluginRepository> findSelector(MarketplaceView view) {
        return (ComboBox<PluginRepository>) view.getChildren()
                .filter(HorizontalLayout.class::isInstance)
                .map(HorizontalLayout.class::cast)
                .flatMap(Component::getChildren)
                .filter(ComboBox.class::isInstance)
                .findFirst()
                .orElseThrow();
    }
}