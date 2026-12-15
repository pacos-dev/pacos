package org.pacos.core.component.settings.view;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.html.Image;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.data.provider.hierarchy.HierarchicalQuery;
import com.vaadin.flow.shared.Registration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;

import org.config.PluginManagerMock;
import org.config.VaadinMock;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.pacos.base.component.NoContent;
import org.pacos.base.component.setting.SettingPageLayout;
import org.pacos.base.component.setting.SettingTab;
import org.pacos.base.component.setting.SettingsCloseDecision;
import org.pacos.base.window.shortcut.ShortcutType;
import org.pacos.core.component.registry.proxy.RegistryProxy;
import org.pacos.core.component.settings.view.config.SettingsConfig;
import org.pacos.core.component.settings.view.config.SystemAccessConfig;
import org.pacos.core.component.settings.view.tab.SystemAccessTabLayout;
import org.springframework.beans.factory.config.AutowireCapableBeanFactory;
import org.springframework.context.ApplicationContext;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PanelSettingsTest {

    @Test
    void whenInitializeThenNoException() {
        VaadinMock.mockSystem();

        ApplicationContext applicationContext = Mockito.mock(ApplicationContext.class);
        AutowireCapableBeanFactory beanFactory = Mockito.mock(AutowireCapableBeanFactory.class);
        configureSystemAccessPage(applicationContext);
        PluginManagerMock.mockTabResources(Map.of("SystemAccessConfig", new SystemAccessConfig(applicationContext)), applicationContext);
        when(applicationContext.getAutowireCapableBeanFactory()).thenReturn(beanFactory);

        assertDoesNotThrow(() -> new PanelSettings(new SettingsConfig()));
    }

    @Test
    void whenPluginRemovedThenRefreshTabMap(){
        VaadinMock.mockSystem();
        ApplicationContext applicationContext = Mockito.mock(ApplicationContext.class);
        AutowireCapableBeanFactory beanFactory = Mockito.mock(AutowireCapableBeanFactory.class);
        configureSystemAccessPage(applicationContext);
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
        configureSystemAccessPage(applicationContext);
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
        var page = page();
        var panel = panelWithPages(Map.of("Variables", page));
        doReturn(CompletableFuture.completedFuture(true)).when(page).requestPageClose();

        requestClose(panel);

        verify(panel).shutDown();
    }

    @Test
    void whenPageRejectsCloseThenKeepWindowOpen() {
        var page = page();
        var panel = panelWithPages(Map.of("Variables", page));
        doReturn(CompletableFuture.completedFuture(false)).when(page).requestPageClose();

        requestClose(panel);

        verify(panel, never()).shutDown();
    }

    @Test
    void whenPageAcceptsCloseButRemainsDirtyThenKeepWindowOpen() {
        var page = page();
        var panel = panelWithPages(Map.of("Variables", page));
        doReturn(CompletableFuture.completedFuture(true)).when(page).requestPageClose();
        when(page.hasUnsavedChanges()).thenReturn(true);

        requestClose(panel);

        verify(panel, never()).shutDown();
    }

    @Test
    void whenHiddenPageRejectsCloseThenKeepWindowOpen() {
        var first = page();
        var second = page();
        var panel = panelWithPages(Map.of("First", first, "Second", second));
        panel.selectTab("Second");
        doReturn(CompletableFuture.completedFuture(false)).when(first).requestPageClose();

        requestClose(panel);

        verify(first).requestPageClose();
        verify(second, never()).requestPageClose();
        verify(panel, never()).shutDown();
    }

    @Test
    void whenMultiplePagesAcceptCloseThenShutdownAfterLastCompletion() {
        var first = page();
        var second = page();
        var panel = panelWithPages(Map.of("First", first, "Second", second));
        panel.selectTab("Second");
        var pending = new CompletableFuture<Boolean>();
        doReturn(pending).when(first).requestPageClose();
        doReturn(CompletableFuture.completedFuture(true)).when(second).requestPageClose();

        requestClose(panel);
        requestClose(panel);

        verify(first).requestPageClose();
        verify(second, never()).requestPageClose();
        verify(panel, never()).shutDown();

        pending.complete(true);

        verify(second).requestPageClose();
        verify(panel).shutDown();
    }

    @Test
    void whenSettingsPageRemovedThenDisposePageAndRemoveStateRegistration() {
        var page = page();
        var registration = mock(Registration.class);
        doReturn(registration).when(page).addUnsavedChangesListener(any());
        var panel = panelWithPages(Map.of("Variables", page));
        PluginManagerMock.mockTabResources(new HashMap<>(), mock(ApplicationContext.class));

        panel.removeTab();
        panel.removeTab();

        verify(registration).remove();
        verify(page).dispose();
    }

    @Test
    void whenPluginTabsRetireThenDetachOnlyOwnedPagesAndKeepOtherSettings() {
        var first = page();
        var second = page();
        var panel = panelWithPages(Map.of("First", first, "Second", second));
        var grid = (MenuGrid) panel.getMenuGrid();
        var retiring = grid.getNodeByName("First").entity();
        panel.selectTab("Second");
        panel.selectTab("First");

        panel.removePluginTabs(Set.of(retiring));
        panel.removePluginTabs(Set.of(retiring));

        verify(first).dispose();
        verify(second, never()).dispose();
        assertTrue(first.getParent().isEmpty());
        assertEquals(Set.of("Second"), grid.itemNames());
        assertTrue(second.getParent().isPresent());
    }

    @Test
    void whenRetiringSettingsDisposeFailsThenRetainPageForRetry() {
        var page = page();
        var panel = panelWithPages(Map.of("First", page));
        var grid = (MenuGrid) panel.getMenuGrid();
        var retiring = Set.of(grid.getNodeByName("First").entity());
        doThrow(new IllegalStateException("Disposal failed")).doNothing().when(page).dispose();

        assertThrows(IllegalStateException.class, () -> panel.removePluginTabs(retiring));
        assertTrue(page.getParent().isPresent());
        assertEquals(Set.of("First"), grid.itemNames());

        panel.removePluginTabs(retiring);

        verify(page, times(2)).dispose();
        assertTrue(page.getParent().isEmpty());
        assertTrue(grid.itemNames().isEmpty());
    }

    @Test
    void whenSettingsCloseIsPendingThenDoNotRetirePageUntilDecisionCompletes() {
        var page = page();
        var panel = panelWithPages(Map.of("First", page));
        var grid = (MenuGrid) panel.getMenuGrid();
        var retiring = Set.of(grid.getNodeByName("First").entity());
        var decision = new CompletableFuture<Boolean>();
        doReturn(decision).when(page).requestPageClose();

        requestClose(panel);
        assertThrows(IllegalStateException.class, () -> panel.removePluginTabs(retiring));
        verify(page, never()).dispose();

        decision.complete(false);
        panel.removePluginTabs(retiring);

        verify(page).dispose();
        assertFalse(grid.itemNames().contains("First"));
    }

    @Test
    void whenSearchHasNoMatchesThenHidePageWithoutDisposingItsChanges() {
        var page = page();
        var panel = panelWithPages(Map.of("Dock", page));
        var grid = (MenuGrid) panel.getMenuGrid();
        when(page.hasUnsavedChanges()).thenReturn(true);

        grid.onFilterSet("Dock");
        grid.onFilterSet("Dock xyz");

        assertTrue(grid.asSingleSelect().isEmpty());
        assertTrue(page.getParent().isEmpty());
        verify(page, never()).dispose();

        grid.onFilterSet("Dock");
        assertEquals("Dock", grid.asSingleSelect().getValue().name());
        assertTrue(page.getParent().isPresent());
        assertTrue(page.hasUnsavedChanges());
        verify(page, never()).dispose();
    }

    @Test
    void whenSearchHasNoMatchesThenShowIllustratedEmptyState() {
        var panel = panelWithPages(Map.of("Variables", page()));
        var grid = (MenuGrid) panel.getMenuGrid();

        grid.onFilterSet("no-matching-settings");

        NoContent placeholder = descendants(panel).filter(NoContent.class::isInstance)
                .map(NoContent.class::cast).findFirst().orElseThrow();
        assertTrue(placeholder.hasClassName("no-content-illustrated"));
        assertTrue(placeholder.getChildren().filter(Image.class::isInstance).map(Image.class::cast)
                .anyMatch(image -> image.getSrc().endsWith("/search-empty-state.svg")));
        assertTrue(placeholder.getChildren().filter(Span.class::isInstance).map(Span.class::cast)
                .anyMatch(label -> "No matching settings".equals(label.getText())));
    }

    private Stream<Component> descendants(Component component) {
        return Stream.concat(Stream.of(component),
                component.getChildren().flatMap(this::descendants));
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
            when(config.getSearchIndex()).thenReturn(name);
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

    private void configureSystemAccessPage(ApplicationContext context) {
        when(context.getBean(SystemAccessTabLayout.class))
                .thenAnswer(ignored -> new SystemAccessTabLayout(mock(RegistryProxy.class)));
    }

    private SettingPageLayout page() {
        return spy(new TestPage());
    }

    private void requestClose(PanelSettings panel) {
        panel.requestClose();
    }

    @Test
    void whenMultipleDirtyPagesThenApplyOneSharedSaveDecision() {
        var first = page();
        var second = page();
        var panel = panelWithPages(Map.of("First", first, "Second", second));
        panel.selectTab("Second");
        configureDirtyPage(first);
        configureDirtyPage(second);
        doReturn(CompletableFuture.completedFuture(SettingsCloseDecision.SAVE))
                .when(panel).confirmSettingsClose(any());

        requestClose(panel);

        verify(panel).confirmSettingsClose(List.of(first, second));
        verify(first).requestPageClose(SettingsCloseDecision.SAVE);
        verify(second).requestPageClose(SettingsCloseDecision.SAVE);
        verify(first, never()).requestPageClose();
        verify(second, never()).requestPageClose();
        verify(panel).shutDown();
    }

    @Test
    void whenSingleDirtySharedPageThenAllowDiscardFromCentralConfirmation() {
        var page = page();
        var panel = panelWithPages(Map.of("First", page));
        configureDirtyPage(page);
        doReturn(CompletableFuture.completedFuture(SettingsCloseDecision.DISCARD))
                .when(panel).confirmSettingsClose(any());

        requestClose(panel);

        verify(panel).confirmSettingsClose(List.of(page));
        verify(page).requestPageClose(SettingsCloseDecision.DISCARD);
        verify(page, never()).requestPageClose();
        verify(panel).shutDown();
    }

    @Test
    void whenSingleDirtySharedPageThenAllowSaveFromCentralConfirmation() {
        var page = page();
        var panel = panelWithPages(Map.of("First", page));
        configureDirtyPage(page);
        doReturn(CompletableFuture.completedFuture(SettingsCloseDecision.SAVE))
                .when(panel).confirmSettingsClose(any());

        requestClose(panel);

        verify(panel).confirmSettingsClose(List.of(page));
        verify(page).requestPageClose(SettingsCloseDecision.SAVE);
        verify(page, never()).requestPageClose();
        verify(panel).shutDown();
    }

    @Test
    void whenSingleDirtySharedConfirmationCancelledThenKeepWindowOpen() {
        var page = page();
        var panel = panelWithPages(Map.of("First", page));
        configureDirtyPage(page);
        doReturn(CompletableFuture.completedFuture(SettingsCloseDecision.CANCEL))
                .when(panel).confirmSettingsClose(any());

        requestClose(panel);

        verify(panel).confirmSettingsClose(List.of(page));
        verify(page, never()).requestPageClose(any(SettingsCloseDecision.class));
        verify(page, never()).requestPageClose();
        verify(panel, never()).shutDown();
    }

    @Test
    void whenSharedCloseCancelledThenDoNotResolveAnyPage() {
        var first = page();
        var second = page();
        var panel = panelWithPages(Map.of("First", first, "Second", second));
        panel.selectTab("Second");
        configureDirtyPage(first);
        configureDirtyPage(second);
        doReturn(CompletableFuture.completedFuture(SettingsCloseDecision.CANCEL))
                .when(panel).confirmSettingsClose(any());

        requestClose(panel);

        verify(first, never()).requestPageClose(any(SettingsCloseDecision.class));
        verify(second, never()).requestPageClose(any(SettingsCloseDecision.class));
        verify(panel, never()).shutDown();
    }

    @Test
    void whenSharedSaveRejectedThenDoNotResolveRemainingPage() {
        var first = page();
        var second = page();
        var panel = panelWithPages(Map.of("First", first, "Second", second));
        panel.selectTab("Second");
        configureDirtyPage(first);
        configureDirtyPage(second);
        doReturn(CompletableFuture.completedFuture(false))
                .when(first).requestPageClose(SettingsCloseDecision.SAVE);
        doReturn(CompletableFuture.completedFuture(SettingsCloseDecision.SAVE))
                .when(panel).confirmSettingsClose(any());

        requestClose(panel);

        verify(second, never()).requestPageClose(any(SettingsCloseDecision.class));
        verify(panel, never()).shutDown();
    }

    @Test
    void whenSharedConfirmationFailsThenAllowAnotherCloseRequest() {
        var first = page();
        var second = page();
        var panel = panelWithPages(Map.of("First", first, "Second", second));
        panel.selectTab("Second");
        configureDirtyPage(first);
        configureDirtyPage(second);
        doReturn(CompletableFuture.failedFuture(new IllegalStateException("Dialog failed")),
                CompletableFuture.completedFuture(SettingsCloseDecision.DISCARD))
                .when(panel).confirmSettingsClose(any());

        requestClose(panel);
        requestClose(panel);

        verify(panel, times(2)).confirmSettingsClose(any());
        verify(first).requestPageClose(SettingsCloseDecision.DISCARD);
        verify(second).requestPageClose(SettingsCloseDecision.DISCARD);
        verify(panel).shutDown();
    }

    private void configureDirtyPage(SettingPageLayout page) {
        var dirty = new AtomicBoolean(true);
        Mockito.doAnswer(ignored -> dirty.get()).when(page).hasUnsavedChanges();
        doReturn(true).when(page).supportsSharedCloseDecision();
        doReturn(true).when(page).canSaveChanges();
        Mockito.doAnswer(ignored -> {
            dirty.set(false);
            return CompletableFuture.completedFuture(true);
        }).when(page).requestPageClose(any(SettingsCloseDecision.class));
    }

    private static final class TestPage extends SettingPageLayout {

        @Override
        @SuppressWarnings("java:S1186")
        public void onShortCutDetected(ShortcutType shortcutType) {
        }
    }
}
