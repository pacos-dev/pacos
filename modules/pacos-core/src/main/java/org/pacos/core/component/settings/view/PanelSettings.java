package org.pacos.core.component.settings.view;

import com.vaadin.flow.component.html.Image;
import com.vaadin.flow.component.button.Button;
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
import java.util.stream.Collectors;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;
import com.vaadin.flow.component.UI;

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
    private SettingPageLayout highlightedPage;
    private String highlightQuery = "";
    private boolean highlightUpdateScheduled;

    public PanelSettings(SettingsConfig moduleConfig) {
        super(moduleConfig);
        setSize(1100, 600);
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
        CompletionStage<Boolean> decision = CompletableFuture.completedFuture(true).thenComposeAsync(ignored -> dirty.size() > 1
                && dirty.stream().allMatch(SettingPageLayout::supportsSharedCloseDecision)
                ? confirmSettingsClose(dirty).thenComposeAsync(choice ->
                        choice == null || choice == SettingsCloseDecision.CANCEL
                                ? CompletableFuture.completedFuture(false)
                                : closePages(pages, dirty, choice, executor), executor)
                : closePages(pages, List.of(), null, executor), executor);
        decision.whenCompleteAsync((accepted, error) -> {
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
        }, executor);
    }

    CompletionStage<SettingsCloseDecision> confirmSettingsClose(List<SettingPageLayout> dirty) {
        return new SettingsCloseConfirmation(this).request(dirty.stream().allMatch(SettingPageLayout::canSaveChanges));
    }

    private CompletionStage<Boolean> closePages(List<SettingPageLayout> pages,
            List<SettingPageLayout> confirmed, SettingsCloseDecision choice, Executor executor) {
        CompletionStage<Boolean> decision = CompletableFuture.completedFuture(true);
        for (SettingPageLayout page : pages) {
            decision = decision.thenComposeAsync(accepted -> {
                if (!Boolean.TRUE.equals(accepted) || disposed) {
                    return CompletableFuture.completedFuture(false);
                }
                if (!contentMap.containsValue(page)) {
                    return CompletableFuture.completedFuture(true);
                }
                if (choice != null && page.hasUnsavedChanges() && !confirmed.contains(page)) {
                    return CompletableFuture.completedFuture(false);
                }
                if (choice == SettingsCloseDecision.SAVE && confirmed.contains(page)
                        && !page.canSaveChanges()) {
                    return CompletableFuture.completedFuture(false);
                }
                return confirmed.contains(page) ? page.requestPageClose(choice) : page.requestPageClose();
            }, executor);
        }
        return decision;
    }

    @Override
    public void close() {
        disposed = true;
        menuGrid.disposeSearch();
        if (highlightedPage != null) {
            TextHighlighter.clear(highlightedPage);
            highlightedPage = null;
        }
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
        highlightQuery = query;
        if (disposed || highlightUpdateScheduled) {
            return;
        }
        if (getUI().isEmpty()) {
            applySearchHighlight();
            return;
        }
        highlightUpdateScheduled = true;
        getUI().orElseThrow().beforeClientResponse(this, context -> {
            highlightUpdateScheduled = false;
            if (!disposed) {
                applySearchHighlight();
            }
        });
    }

    private void applySearchHighlight() {
        SettingPageLayout current = content.getContent() instanceof SettingPageLayout page ? page : null;
        if (highlightedPage != null && highlightedPage != current) {
            TextHighlighter.clear(highlightedPage);
        }
        highlightedPage = current;
        if (current != null) {
            TextHighlighter.highlight(current, highlightQuery);
        }
    }

    private void menuItemSelectListener(Optional<MenuNode> menuNodeOpt) {
        highlightSearchContent("");
        if (menuNodeOpt.isEmpty()) {
            NoContent noContent = new NoContent("No result was found", "");
            content.setContent(noContent);
        } else {
            showContentForSelectedItem(menuNodeOpt.get());
            highlightSearchContent(menuGrid.getSearchQuery().strip());
        }
    }

    private void showContentForSelectedItem(MenuNode menuNode) {
        try {
            SettingTab settingTab = menuNode.entity();
            if (settingTab == null) {
                Image illustration = PacosSvgIcon.SETTINGS_EMPTY_STATE.createImage("");
                illustration.setWidth("120px");
                illustration.setHeight("120px");
                NoContent noContent = new NoContent(illustration, "Select a settings category",
                        "Choose an item from the navigation panel to view and manage its settings.");
                content.setContent(noContent);
            } else {
                SettingPageLayout tabLayout = contentMap.computeIfAbsent(menuNode, this::createPage);
                tabLayout.addThemeName(PacosLayoutVariant.SURFACE.getVariantName());
                tabLayout.setSizeFull();
                content.setContent(tabLayout);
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
        Set<String> allowedIds = loadAllowedSettingTabs().stream()
                .map(SettingTab::getId).collect(Collectors.toSet());
        List<MenuNode> removedPages = contentMap.keySet().stream()
                .filter(node -> !allowedIds.contains(node.entity().getId())).toList();
        boolean selectedRemoved = menuGrid.getSelectedItems().stream()
                .anyMatch(node -> node.entity() != null && !allowedIds.contains(node.entity().getId()));
        removedPages.forEach(this::releasePage);
        if (selectedRemoved) {
            content.setContent(new NoContent("No result was found", ""));
        }
        reloadSettingMenu();
        if (selectedRemoved) {
            menuGrid.selectFirstItem();
        }
    }

    private void releasePage(MenuNode node) {
        Registration registration = pageStateRegistrations.remove(node);
        if (registration != null) {
            registration.remove();
        }
        menuGrid.setTabModified(node.entity().getId(), false);
        SettingPageLayout page = contentMap.remove(node);
        if (page != null) {
            page.dispose();
        }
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
