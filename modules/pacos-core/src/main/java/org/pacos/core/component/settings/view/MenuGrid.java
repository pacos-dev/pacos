package org.pacos.core.component.settings.view;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import org.pacos.base.component.Style;
import org.pacos.base.component.Theme;
import org.pacos.base.component.search.FieldMatch;
import org.pacos.base.component.search.SearchField;
import org.pacos.base.component.search.SearchMatch;
import org.pacos.base.component.search.SearchScope;
import org.pacos.base.component.search.SearchTarget;
import org.pacos.base.component.setting.SettingTab;
import org.pacos.common.event.ColumnFilterEvent;
import org.pacos.common.view.search.InMemorySearchProvider;
import org.pacos.common.view.search.SearchBinding;
import org.pacos.common.view.search.SearchGridOptions;
import org.pacos.common.view.search.SearchVisibility;
import org.pacos.common.view.search.TreeGridSearchAdapter;

import com.vaadin.flow.component.grid.GridSingleSelectionModel;
import com.vaadin.flow.component.grid.GridVariant;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.treegrid.TreeGrid;
import com.vaadin.flow.data.provider.hierarchy.HierarchicalConfigurableFilterDataProvider;
import com.vaadin.flow.data.provider.hierarchy.HierarchicalDataProvider;
import com.vaadin.flow.data.provider.hierarchy.TreeDataProvider;
import com.vaadin.flow.function.SerializablePredicate;

/** Settings navigation backed by the common search binding. */
public class MenuGrid extends TreeGrid<MenuNode> implements ColumnFilterEvent {

    private static final String TITLE_FIELD = "title";
    private final MenuData menuData;
    private final HierarchicalConfigurableFilterDataProvider<MenuNode, Void, SearchVisibility<MenuSearchKey>> filterProvider;
    private final SearchBinding<MenuNode, MenuSearchKey> search;
    private final Set<String> modifiedTabs = new HashSet<>();
    private String lastHiddenTabId;
    private boolean searchDisposed;

    public MenuGrid(List<SettingTab> settingsTab) {
        this(settingsTab, Runnable::run, query -> { });
    }

    MenuGrid(List<SettingTab> settingsTab, Executor executor, Consumer<String> highlightContent) {
        menuData = new MenuData(settingsTab);
        configureStyle();
        var column = addComponentHierarchyColumn(this::renderLabel).setSortable(false);
        var baseProvider = new TreeDataProvider<>(menuData, HierarchicalDataProvider.HierarchyFormat.FLATTENED);
        filterProvider = baseProvider.withConfigurableFilter(
                (ignored, visibility) -> (SerializablePredicate<MenuNode>) node ->
                        visibility == null || visibility.includes(MenuSearchKey.of(node)));
        setDataProvider(filterProvider);
        var provider = new InMemorySearchProvider<>(menuData::getRootItems, menuData::getChildren,
                MenuSearchKey::of, MenuGrid::rowFields, MenuGrid::contentFields);
        SearchScope<MenuNode> scope = new SearchScope<>(Integer.MAX_VALUE,
                node -> node.entity() != null && node.entity().getSearchIndex() != null,
                node -> true, true);
        search = SearchBinding.create(this, provider, scope, executor, "Search",
                selection -> new TreeGridSearchAdapter<>(this, MenuSearchKey::of,
                        SearchGridOptions.defaults(), this::applySearchVisibility, selection,
                        match -> pathTo(match.item())),
                adapter -> new SearchTarget<MenuNode, MenuSearchKey>() {
                    @Override
                    public CompletionStage<Boolean> reveal(
                            SearchMatch<MenuNode, MenuSearchKey> match, FieldMatch occurrence,
                            String query, BooleanSupplier isCurrent) {
                        return adapter.reveal(match, occurrence, query, isCurrent).thenApply(accepted -> {
                            if (Boolean.TRUE.equals(accepted) && isCurrent.getAsBoolean()) {
                                highlightContent.accept(query);
                                return true;
                            }
                            return false;
                        });
                    }

                    @Override
                    public void clear() {
                        highlightContent.accept("");
                    }
                }, outcome -> { });
        prependHeaderRow().getCell(column).setComponent(search.bar());
    }

    private void applySearchVisibility(SearchVisibility<MenuSearchKey> visibility) {
        if (visibility.filtered() && visibility.visibleKeys().isEmpty()) {
            MenuNode selected = asSingleSelect().getValue();
            if (selected != null && selected.entity() != null) {
                lastHiddenTabId = selected.entity().getId();
            }
            filterProvider.setFilter(visibility);
            deselectAll();
            return;
        }

        filterProvider.setFilter(visibility);
        if (!searchDisposed && !visibility.filtered() && getSearchQuery().isBlank() && asSingleSelect().isEmpty()) {
            String previousTabId = lastHiddenTabId;
            lastHiddenTabId = null;
            Optional<MenuNode> previous = previousTabId == null
                    ? Optional.empty() : menuData.findTabById(previousTabId);
            if (previous.isPresent()) {
                MenuNode node = previous.get();
                List<MenuNode> path = pathTo(node);
                path.subList(0, path.size() - 1).forEach(this::expand);
                select(node);
            } else {
                selectFirstItem();
            }
        }
        if (visibility.filtered()) {
            lastHiddenTabId = null;
        }
    }

    private static List<SearchField> rowFields(MenuNode node) {
        return List.of(new SearchField(TITLE_FIELD, "Title", node.name(), SearchField.Kind.ROW, null));
    }

    private static List<SearchField> contentFields(MenuNode node) {
        if (node.entity() == null) {
            return List.of();
        }
        String index = node.entity().getSearchIndex();
        return index == null ? List.of() : List.of(
                new SearchField("index", "Settings keywords", index, SearchField.Kind.CONTENT, null));
    }

    private List<MenuNode> pathTo(MenuNode node) {
        List<MenuNode> path = new ArrayList<>();
        for (MenuNode current = node; current != null; current = menuData.getParent(current)) {
            path.addFirst(current);
        }
        return path;
    }

    static Span generateLabel(MenuNode node) {
        Span title = new Span(node.name());
        title.getElement().setAttribute("data-node-id", UUID.randomUUID().toString());
        return title;
    }

    Span renderLabel(MenuNode node) {
        Span label = generateLabel(node);
        if (node.entity() != null && modifiedTabs.contains(node.entity().getId())) {
            label.addClassName("pacos-settings-tab-dirty");
        }
        return search == null ? label : search.decorateLabel(label, node, TITLE_FIELD, true);
    }

    void setTabModified(String tabId, boolean modified) {
        boolean changed = modified ? modifiedTabs.add(tabId) : modifiedTabs.remove(tabId);
        if (changed) {
            menuData.findTabById(tabId).ifPresent(getDataProvider()::refreshItem);
        }
    }

    private void configureStyle() {
        addThemeName(Theme.NO_MARGIN.getName());
        addThemeName(Theme.NO_PADDING.getName());
        addThemeName(Theme.NO_BORDER.getName());
        addThemeVariants(GridVariant.LUMO_NO_ROW_BORDERS);
        setSelectionMode(SelectionMode.SINGLE);
        GridSingleSelectionModel<MenuNode> selectionModel =
                (GridSingleSelectionModel<MenuNode>) getSelectionModel();
        selectionModel.setDeselectAllowed(false);
        getStyle().set(Style.USER_SELECT.value(), "none");
    }

    void selectFirstItem() {
        if (!menuData.getRootItems().isEmpty() && getSearchQuery().isBlank()) {
            select(menuData.getRootItems().getFirst());
        }
    }

    @Override
    public void onFilterSet(String query) {
        search.bar().setQuery(query);
    }

    boolean selectTab(String tabId) {
        Optional<MenuNode> target = menuData.findTabById(tabId);
        if (target.isEmpty()) {
            return false;
        }
        search.bar().setQuery("");
        MenuNode node = target.get();
        List<MenuNode> path = pathTo(node);
        path.subList(0, path.size() - 1).forEach(this::expand);
        select(node);
        if (isAttached()) {
            scrollToItem(node);
        }
        return true;
    }

    String getSearchQuery() {
        return search.bar().query();
    }

    int searchResultCount() {
        return search.state().resultCount();
    }

    void reload(List<SettingTab> settingTabs) {
        menuData.reload(settingTabs);
        if (getSearchQuery().isBlank()) {
            getDataProvider().refreshAll();
        } else {
            search.refresh();
        }
    }

    void disposeSearch() {
        searchDisposed = true;
        search.close();
    }

    void focusSearch() {
        search.bar().focusSearch();
    }

    MenuNode getNodeByName(String node) {
        return menuData.getNodeByName(node);
    }

    Set<String> itemNames() {
        return menuData.itemNames();
    }
}
