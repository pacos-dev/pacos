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
import java.util.concurrent.CompletableFuture;

import com.vaadin.flow.shared.Registration;

import org.config.PluginManagerMock;
import org.config.VaadinMock;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.pacos.core.component.settings.view.config.SettingsConfig;
import org.pacos.base.component.setting.SettingTab;
import org.pacos.base.component.setting.SettingPageLayout;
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
    void whenPageAcceptsCloseThenShutdownWindow() {
        var page = mock(SettingPageLayout.class);
        var panel = panelWithPages(Map.of("Variables", page));
        when(page.requestPageClose()).thenReturn(CompletableFuture.completedFuture(true));

        panel.getWindowHeader().getCloseBtn().click();

        verify(panel).shutDown();
    }

    @Test
    void whenPageRejectsCloseThenKeepWindowOpen() {
        var page = mock(SettingPageLayout.class);
        var panel = panelWithPages(Map.of("Variables", page));
        when(page.requestPageClose()).thenReturn(CompletableFuture.completedFuture(false));

        panel.getWindowHeader().getCloseBtn().click();

        verify(panel, never()).shutDown();
    }

    @Test
    void whenPageAcceptsCloseButRemainsDirtyThenKeepWindowOpen() {
        var page = mock(SettingPageLayout.class);
        var panel = panelWithPages(Map.of("Variables", page));
        when(page.requestPageClose()).thenReturn(CompletableFuture.completedFuture(true));
        when(page.hasUnsavedChanges()).thenReturn(true);

        panel.getWindowHeader().getCloseBtn().click();

        verify(panel, never()).shutDown();
    }

    @Test
    void whenHiddenPageRejectsCloseThenKeepWindowOpen() {
        var first = mock(SettingPageLayout.class);
        var second = mock(SettingPageLayout.class);
        var panel = panelWithPages(Map.of("First", first, "Second", second));
        panel.selectTab("Second");
        when(first.requestPageClose()).thenReturn(CompletableFuture.completedFuture(false));

        panel.getWindowHeader().getCloseBtn().click();

        verify(first).requestPageClose();
        verify(second, never()).requestPageClose();
        verify(panel, never()).shutDown();
    }

    @Test
    void whenMultiplePagesAcceptCloseThenShutdownAfterLastCompletion() {
        var first = mock(SettingPageLayout.class);
        var second = mock(SettingPageLayout.class);
        var panel = panelWithPages(Map.of("First", first, "Second", second));
        panel.selectTab("Second");
        var pending = new CompletableFuture<Boolean>();
        when(first.requestPageClose()).thenReturn(pending);
        when(second.requestPageClose()).thenReturn(CompletableFuture.completedFuture(true));

        panel.getWindowHeader().getCloseBtn().click();
        panel.getWindowHeader().getCloseBtn().click();

        verify(first).requestPageClose();
        verify(second, never()).requestPageClose();
        verify(panel, never()).shutDown();

        pending.complete(true);

        verify(second).requestPageClose();
        verify(panel).shutDown();
    }

    @Test
    void whenSettingsPageRemovedThenDisposePageAndRemoveStateRegistration() {
        var page = mock(SettingPageLayout.class);
        var registration = mock(Registration.class);
        when(page.addUnsavedChangesListener(any())).thenReturn(registration);
        var panel = panelWithPages(Map.of("Variables", page));
        PluginManagerMock.mockTabResources(new HashMap<>(), mock(ApplicationContext.class));

        panel.removeTab();
        panel.removeTab();

        verify(registration).remove();
        verify(page).dispose();
    }

    private PanelSettings panelWithPages(Map<String, SettingPageLayout> pages) {
        VaadinMock.mockSystem();
        var context = mock(ApplicationContext.class);
        var beanFactory = mock(AutowireCapableBeanFactory.class);
        when(context.getAutowireCapableBeanFactory()).thenReturn(beanFactory);
        Map<String, SettingTab> configs = new HashMap<>();
        pages.forEach((name, page) -> {
            var config = mock(SettingTab.class);
            when(config.getTitle()).thenReturn(name);
            when(config.getId()).thenReturn(name);
            when(config.generateContent()).thenReturn(page);
            when(config.shouldBeDisplayed(any())).thenReturn(true);
            configs.put(name, config);
        });
        PluginManagerMock.mockTabResources(configs, context);
        var panel = spy(new PanelSettings(new SettingsConfig()));
        doNothing().when(panel).shutDown();
        return panel;
    }
}
