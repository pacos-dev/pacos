package org.pacos.core.component.settings.view;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.html.Image;
import com.vaadin.flow.component.orderedlayout.Scroller;
import com.vaadin.flow.component.splitlayout.SplitLayout;
import com.vaadin.flow.component.treegrid.TreeGrid;
import com.vaadin.flow.shared.Registration;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import org.pacos.base.component.NoContent;
import org.pacos.base.component.setting.SettingPageLayout;
import org.pacos.base.component.setting.SettingTab;
import org.pacos.base.component.setting.SettingsCloseDecision;
import org.pacos.base.event.ModuleEvent;
import org.pacos.base.event.UISystem;
import org.pacos.base.session.UserSession;
import org.pacos.base.utils.component.SplitterUtils;
import org.pacos.base.utils.component.TextHighlighter;
import org.pacos.base.utils.notification.NotificationUtils;
import org.pacos.base.window.DesktopWindow;
import org.pacos.base.window.shortcut.ShortcutType;
import org.pacos.core.component.plugin.manager.PluginResource;
import org.pacos.core.component.settings.view.config.SettingsConfig;
import org.pacos.theme.PacosLayoutVariant;
import org.pacos.theme.PacosSvgIcon;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;

@Component
@Scope("prototype")
public class PanelSettings extends DesktopWindow {

    private static final Logger LOG = LoggerFactory.getLogger(PanelSettings.class);
    private final Map<MenuNode, SettingPageLayout> contentMap = new HashMap<>();
    private final Map<MenuNode, Registration> pageStateRegistrations = new HashMap<>();
    private final UserSession userSession;
    private final Scroller content = new Scroller();

    private final MenuGrid menuGrid;
    private boolean closePending;
    private boolean disposed;

    public PanelSettings(SettingsConfig moduleConfig) {
        super(moduleConfig);
        setSize(1130, 600);
        this.userSession = UserSession.getCurrent();
        this.menuGrid = new MenuGrid(loadAllowedSettingTabs(), Runnable::run, this::highlightSearchContent);

        add(new SplitterUtils(menuGrid, content, 25).orientation(SplitLayout.Orientation.HORIZONTAL));
        menuGrid.addSelectionListener(e -> menuItemSelectListener(e.getFirstSelectedItem()));
        menuGrid.selectFirstItem();
        menuGrid.setSizeFull();

        Button close = new Button(PacosSvgIcon.CLOSE.create(), event -> requestClose());
        close.setClassName("header-btn btn-close");
        close.setAriaLabel("Close window");
        getWindowHeader().addCloseButton(close);

        super.registerShortcut(ShortcutType.SAVE, e -> triggerShortcutOnSelectedTab(ShortcutType.SAVE));
        super.registerShortcut(ShortcutType.DELETE, e -> triggerShortcutOnSelectedTab(ShortcutType.DELETE));

        UISystem.getCurrent().subscribeOnAttached(this, ModuleEvent.PLUGIN_UNINSTALLED, plugin -> removeTabOnPluginUninstalled());
        UISystem.getCurrent().subscribeOnAttached(this, ModuleEvent.PLUGIN_INSTALLED, plugin -> addTabWhenPluginInstalled());
    }

    void requestClose() {
        if (closePending || disposed) {
            return;
        }
        closePending = true;
        UI ui = UI.getCurrent();
        Executor executor = command -> {
            if (UI.getCurrent() == ui) {
                command.run();
            } else {
                ui.access(command::run);
            }
        };
        List<SettingPageLayout> pages = contentMap.entrySet().stream()
                .sorted(Comparator.comparing(entry -> entry.getKey().entity().getId()))
                .map(Map.Entry::getValue).toList();
        List<SettingPageLayout> dirty = pages.stream().filter(SettingPageLayout::hasUnsavedChanges).toList();
        CompletableFuture.completedFuture(true)
                .thenComposeAsync(ignored -> resolveCloseDecision(pages, dirty, executor), executor)
                .whenCompleteAsync((accepted, error) -> finishClose(pages, accepted, error), executor);
    }

    private CompletionStage<Boolean> resolveCloseDecision(List<SettingPageLayout> pages,
            List<SettingPageLayout> dirty, Executor executor) {
        if (!dirty.isEmpty() && dirty.stream().allMatch(SettingPageLayout::supportsSharedCloseDecision)) {
            return confirmSettingsClose(dirty).thenComposeAsync(choice -> {
                if (choice == null || choice == SettingsCloseDecision.CANCEL) {
                    return CompletableFuture.completedFuture(false);
                }
                return closePages(pages, dirty, choice, executor);
            }, executor);
        }
        return closePages(pages, List.of(), null, executor);
    }

    private void finishClose(List<SettingPageLayout> pages, Boolean accepted, Throwable error) {
        closePending = false;
        if (disposed) {
            return;
        }
        if (error != null) {
            LOG.error("Settings close failed", error);
            NotificationUtils.error("Could not close settings");
            return;
        }
        if (Boolean.TRUE.equals(accepted)
                && pages.containsAll(contentMap.values())
                && contentMap.values().stream().noneMatch(SettingPageLayout::hasUnsavedChanges)) {
            shutDown();
        }
    }

    CompletionStage<SettingsCloseDecision> confirmSettingsClose(List<SettingPageLayout> dirty) {
        return new SettingsCloseConfirmation(this).request(dirty.stream().allMatch(SettingPageLayout::canSaveChanges));
    }

    private CompletionStage<Boolean> closePages(List<SettingPageLayout> pages,
            List<SettingPageLayout> confirmed, SettingsCloseDecision choice, Executor executor) {
        CompletionStage<Boolean> decision = CompletableFuture.completedFuture(true);
        for (SettingPageLayout page : pages) {
            decision = decision.thenComposeAsync(
                    accepted -> closePage(page, confirmed, choice, accepted), executor);
        }
        return decision;
    }

    private CompletionStage<Boolean> closePage(SettingPageLayout page, List<SettingPageLayout> confirmed,
            SettingsCloseDecision choice, Boolean accepted) {
        if (!Boolean.TRUE.equals(accepted) || disposed) {
            return CompletableFuture.completedFuture(false);
        }
        if (!contentMap.containsValue(page)) {
            return CompletableFuture.completedFuture(true);
        }
        boolean sharedDecision = confirmed.contains(page);
        if (choice != null && page.hasUnsavedChanges() && !sharedDecision) {
            return CompletableFuture.completedFuture(false);
        }
        if (choice == SettingsCloseDecision.SAVE && sharedDecision && !page.canSaveChanges()) {
            return CompletableFuture.completedFuture(false);
        }
        return sharedDecision ? page.requestPageClose(choice) : page.requestPageClose();
    }

    @Override
    public void close() {
        disposed = true;
        menuGrid.disposeSearch();
        TextHighlighter.clear(content);
        List.copyOf(contentMap.keySet()).forEach(this::releasePage);
        super.close();
    }

    private void triggerShortcutOnSelectedTab(ShortcutType shortcut) {
        if (!closePending && !disposed) {
            menuGrid.getSelectionModel().getFirstSelectedItem().map(contentMap::get)
                    .ifPresent(page -> page.onShortCutDetected(shortcut));
        }
    }

    private void highlightSearchContent(String query) {
        if (!disposed) {
            TextHighlighter.highlight(content, query);
        }
    }

    private void menuItemSelectListener(Optional<MenuNode> menuNodeOpt) {
        if (menuNodeOpt.isEmpty()) {
            showEmptyContent();
            highlightSearchContent("");
        } else {
            showContentForSelectedItem(menuNodeOpt.get());
            highlightSearchContent(menuGrid.getSearchQuery().strip());
        }
    }

    private void showEmptyContent() {
        String query = menuGrid.getSearchQuery();
        boolean searching = query != null && !query.isBlank();
        if (searching) {
            showPlaceholder(PacosSvgIcon.SEARCH_EMPTY_STATE, "No matching settings",
                    "Try a different search term or clear the search.");
        } else {
            showCategoryPlaceholder();
        }
    }

    private void showCategoryPlaceholder() {
        showPlaceholder(PacosSvgIcon.SETTINGS_EMPTY_STATE, "Select a settings category",
                "Choose an item from the navigation panel to view and manage its settings.");
    }

    private void showPlaceholder(PacosSvgIcon icon, String title, String description) {
        Image illustration = icon.createImage("");
        illustration.setWidth("120px");
        illustration.setHeight("120px");
        content.setContent(new NoContent(illustration, title, description));
    }

    private void showContentForSelectedItem(MenuNode menuNode) {
        try {
            SettingTab settingTab = menuNode.entity();
            if (settingTab == null) {
                showCategoryPlaceholder();
            } else if (menuGrid.containsNode(menuNode)) {
                SettingPageLayout tabLayout = contentMap.computeIfAbsent(menuNode, this::createPage);
                tabLayout.addThemeName(PacosLayoutVariant.SURFACE.getVariantName());
                tabLayout.setSizeFull();
                if (content.getContent() != tabLayout) {
                    content.setContent(tabLayout);
                }
            }
        } catch (Exception ex) {
            NotificationUtils.error(ex);
            LOG.error("Can't load setting page layout: ", ex);
        }
    }

    private SettingPageLayout createPage(MenuNode node) {
        SettingPageLayout page = node.entity().generateContent();
        page.setWindowOwner(this);
        Registration registration = page.addUnsavedChangesListener(
                modified -> menuGrid.setTabModified(node.entity().getId(), modified));
        pageStateRegistrations.put(node, registration);
        return page;
    }

    private List<SettingTab> loadAllowedSettingTabs() {
        Set<SettingTab> settingsTabSet = PluginResource.loadAvailableSettingTabs(userSession);
        return settingsTabSet.stream()
                .sorted(Comparator.comparing(SettingTab::getOrder))
                .sorted(Comparator.comparing(SettingTab::getTitle))
                .toList();
    }

    private void removeTabOnPluginUninstalled() {
        if (this.getUi() != null && this.getUi().getSession() != null) {
            this.getUi().getSession().access(this::removeTab);
        }
    }

    protected void removeTab() {
        List<SettingTab> allowed = loadAllowedSettingTabs();
        Set<String> allowedIds = allowed.stream().map(SettingTab::getId).collect(Collectors.toSet());
        removeTabs(tab -> !allowedIds.contains(tab.getId()), allowed);
    }

    /**
     * Releases only settings belonging to the retiring activation while its
     * context is still open. Called under the owning session lock.
     */
    public void removePluginTabs(Set<SettingTab> retiringTabs) {
        Predicate<SettingTab> retiring = tab -> retiringTabs.stream().anyMatch(candidate -> candidate == tab);
        List<SettingTab> allowed = loadAllowedSettingTabs().stream().filter(retiring.negate()).toList();
        removeTabs(retiring, allowed);
    }

    private void removeTabs(Predicate<SettingTab> retiring, List<SettingTab> allowed) {
        List<MenuNode> removedPages = contentMap.keySet().stream()
                .filter(node -> retiring.test(node.entity())).toList();
        if (closePending && !removedPages.isEmpty()) {
            throw new IllegalStateException("Settings close is still pending");
        }
        boolean selectedRemoved = menuGrid.getSelectedItems().stream()
                .anyMatch(node -> node.entity() != null && retiring.test(node.entity()));
        removedPages.forEach(this::releasePage);
        if (selectedRemoved) {
            menuGrid.deselectAll();
            showEmptyContent();
        }
        menuGrid.reload(allowed);
        if (selectedRemoved) {
            menuGrid.selectFirstItem();
        }
    }

    private void releasePage(MenuNode node) {
        Registration registration = pageStateRegistrations.get(node);
        if (registration != null) {
            registration.remove();
            pageStateRegistrations.remove(node);
        }
        SettingPageLayout page = contentMap.get(node);
        if (page != null) {
            page.dispose();
            page.removeFromParent();
            contentMap.remove(node);
        }
        menuGrid.setTabModified(node.entity().getId(), false);
    }

    void reloadSettingMenu() {
        menuGrid.reload(loadAllowedSettingTabs());
    }

    protected void addTabWhenPluginInstalled() {
        if (this.getUi() != null && this.getUi().getSession() != null) {
            this.getUi().getSession().access(this::reloadSettingMenu);
        }
    }

    /** Selects a currently allowed settings page without recreating cached content. */
    public boolean selectTab(String tabId) {
        List<SettingTab> allowed = loadAllowedSettingTabs();
        if (allowed.stream().filter(tab -> tabId.equals(tab.getId())).count() != 1) {
            return false;
        }
        return menuGrid.selectTab(tabId);
    }

    TreeGrid<MenuNode> getMenuGrid() {
        return menuGrid;
    }
}
