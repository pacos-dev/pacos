package org.pacos.core.component.settings.view;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.doNothing;

import java.util.HashMap;
import java.util.Map;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import com.vaadin.flow.shared.Registration;

import org.config.PluginManagerMock;
import org.config.VaadinMock;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.pacos.core.component.settings.view.config.SettingsConfig;
import org.pacos.base.component.setting.SettingTab;
import org.pacos.common.view.tab.document.BatchResult;
import org.pacos.core.component.variable.view.global.SystemVariableSettings;
import org.pacos.core.component.settings.view.config.SystemAccessConfig;
import org.springframework.beans.factory.config.AutowireCapableBeanFactory;
import org.springframework.context.ApplicationContext;

import com.vaadin.flow.data.provider.hierarchy.HierarchicalQuery;

class PanelSettingsTest {

    @Test
    void whenInitializeThenNoException() {
        VaadinMock.mockSystem();

        ApplicationContext applicationContext = Mockito.mock(ApplicationContext.class);
        AutowireCapableBeanFactory beanFactory = Mockito.mock(AutowireCapableBeanFactory.class);
        PluginManagerMock.mockTabResources(Map.of("SystemAccessConfig", new SystemAccessConfig(applicationContext)), applicationContext);
        when(applicationContext.getAutowireCapableBeanFactory()).thenReturn(beanFactory);

        assertDoesNotThrow(() -> new PanelSettings(new SettingsConfig()));
    }

    @Test
    void whenPluginRemovedThenRefreshTabMap(){
        VaadinMock.mockSystem();
        ApplicationContext applicationContext = Mockito.mock(ApplicationContext.class);
        AutowireCapableBeanFactory beanFactory = Mockito.mock(AutowireCapableBeanFactory.class);
        PluginManagerMock.mockTabResources(Map.of("SystemAccessConfig", new SystemAccessConfig(applicationContext)), applicationContext);
        when(applicationContext.getAutowireCapableBeanFactory()).thenReturn(beanFactory);
        PanelSettings panel = new PanelSettings(new SettingsConfig());
        //when
        PluginManagerMock.mockTabResources(new HashMap<>(),applicationContext);
        panel.removeTab();
        //then
        assertEquals(0,panel.getMenuGrid().getDataProvider()
                .getChildCount(new HierarchicalQuery<>(null,null)));
    }

    @Test
    void whenPluginInstalledThenRefreshTabMap(){
        VaadinMock.mockSystem();
        ApplicationContext applicationContext = Mockito.mock(ApplicationContext.class);
        AutowireCapableBeanFactory beanFactory = Mockito.mock(AutowireCapableBeanFactory.class);
        PluginManagerMock.mockTabResources(new HashMap<>(),applicationContext);
        when(applicationContext.getAutowireCapableBeanFactory()).thenReturn(beanFactory);
        SystemAccessConfig config = new SystemAccessConfig(applicationContext) {
            @Override
            public String[] getGroup() {
                return null;
            }
        };
        SystemAccessConfig config2 = new SystemAccessConfig(applicationContext) {
            @Override
            public String getTitle() {
                return "System Access 2";
            }

            @Override
            public String[] getGroup() {
                return null;
            }
        };
        PluginManagerMock.mockTabResources(Map.of("SystemAccessConfig", config), applicationContext);
        PanelSettings panel = new PanelSettings(new SettingsConfig());
        //when
        PluginManagerMock.mockTabResources(
                Map.of("SystemAccessConfig", config,"System2", config2),
                applicationContext);
        panel.reloadSettingMenu();
        //then
        assertEquals(2,panel.getMenuGrid().getDataProvider()
                .getChildCount(new HierarchicalQuery<>(null,null)));

    }


    @Test
    void whenWorkspaceCloseCommitsWithWarningAndIsEmptyThenShutdownWindow() {
        var page = mock(SystemVariableSettings.class);
        var panel = panelWithVariables(page);
        when(page.requestWorkspaceClose()).thenReturn(CompletableFuture.completedFuture(
                new BatchResult<>(BatchResult.Status.COMMITTED_WITH_WARNING, List.of(), List.of("Warning"))));
        when(page.isWorkspaceEmpty()).thenReturn(true);

        panel.getWindowHeader().getCloseBtn().click();

        verify(panel).shutDown();
    }

    @Test
    void whenWorkspaceCloseCommitsWithWarningAndDocumentsRemainThenKeepWindowOpen() {
        var page = mock(SystemVariableSettings.class);
        var panel = panelWithVariables(page);
        when(page.requestWorkspaceClose()).thenReturn(CompletableFuture.completedFuture(
                new BatchResult<>(BatchResult.Status.COMMITTED_WITH_WARNING, List.of(), List.of("Warning"))));
        when(page.isWorkspaceEmpty()).thenReturn(false);

        panel.getWindowHeader().getCloseBtn().click();

        verify(panel, never()).shutDown();
    }

    @Test
    void whenSettingsPageRemovedThenDisposePageAndRemoveStateRegistration() {
        var page = mock(SystemVariableSettings.class);
        var registration = mock(Registration.class);
        when(page.addUnsavedChangesListener(any())).thenReturn(registration);
        var panel = panelWithVariables(page);
        PluginManagerMock.mockTabResources(new HashMap<>(), mock(ApplicationContext.class));

        panel.removeTab();
        panel.removeTab();

        verify(registration).remove();
        verify(page).dispose();
    }

    private PanelSettings panelWithVariables(SystemVariableSettings page) {
        VaadinMock.mockSystem();
        var context = mock(ApplicationContext.class);
        var beanFactory = mock(AutowireCapableBeanFactory.class);
        when(context.getAutowireCapableBeanFactory()).thenReturn(beanFactory);
        var config = mock(SettingTab.class);
        when(config.getTitle()).thenReturn("Variables");
        when(config.getId()).thenReturn("variables");
        when(config.generateContent()).thenReturn(page);
        when(config.shouldBeDisplayed(any())).thenReturn(true);
        PluginManagerMock.mockTabResources(Map.of("Variables", config), context);
        var panel = spy(new PanelSettings(new SettingsConfig()));
        doNothing().when(panel).shutDown();
        return panel;
    }
}
