package org.pacos.core.component.settings.view;

import java.util.ArrayList;
import java.util.List;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.pacos.base.component.Style;
import org.pacos.base.component.Theme;
import org.pacos.base.component.setting.SettingTab;
import org.pacos.base.utils.component.TextHighlighter;
import org.pacos.base.utils.component.TextFieldUtils;
import org.pacos.common.event.ColumnFilterEvent;
import org.pacos.common.view.grid.decorator.SearchBarDecorator;

import com.vaadin.flow.component.grid.GridSingleSelectionModel;
import com.vaadin.flow.component.grid.GridVariant;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.treegrid.TreeGrid;
import com.vaadin.flow.data.provider.hierarchy.HierarchicalConfigurableFilterDataProvider;
import com.vaadin.flow.data.provider.hierarchy.HierarchicalDataProvider;
import com.vaadin.flow.data.provider.hierarchy.HierarchicalQuery;
import com.vaadin.flow.data.provider.hierarchy.TreeDataProvider;
import com.vaadin.flow.function.SerializableBiFunction;
import com.vaadin.flow.function.SerializablePredicate;

public class MenuGrid extends TreeGrid<MenuNode> implements ColumnFilterEvent {

    private final MenuData menuData;
    private final HierarchicalConfigurableFilterDataProvider<MenuNode, Void, String> filterProvider;
    private String searchQuery;
    private final TextFieldUtils searchField;
    private boolean navigating;
    private final Set<String> modifiedTabs = new HashSet<>();

    public MenuGrid(List<SettingTab> settingsTab) {
        this.menuData = new MenuData(settingsTab);
        configureStyle();

        var column = addComponentHierarchyColumn(this::renderLabel).setSortable(false);

        searchField = SearchBarDecorator.configureFor(this, column, this);
        SerializableBiFunction<Void, String, SerializablePredicate<MenuNode>> filterCombiner =
                (ignored, query) -> (MenuNode node) -> {
                    if (query == null || query.isBlank()) {
                        return true;
                    }
                    if(node.entity()==null || node.entity().getSearchIndex()==null){
                        return false;
                    }
                    return menuData.isVisible(node, query.toLowerCase().trim());
                };
        TreeDataProvider<MenuNode> baseProvider = new TreeDataProvider<>(menuData, HierarchicalDataProvider.HierarchyFormat.FLATTENED);
        this.filterProvider
                = baseProvider.withConfigurableFilter(filterCombiner);
        setDataProvider(filterProvider);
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
        return label;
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

    private void selectFirstFound(String query) {
        MenuNode selected = asSingleSelect().getValue();
        if (selected != null && MenuData.isVisibleNode(selected, query)) {
            return;
        }
        Optional<MenuNode> firstItem = getDataProvider()
                .fetch(new HierarchicalQuery<>(null, null))
                .findFirst();
        if (firstItem.isPresent()) {
            MenuNode item = firstItem.get();
            if (MenuData.isVisibleNode(item, query)) {
                select(item);
            } else {
                getDataCommunicator().expand(item);
                Optional<MenuNode> found = menuData.getChildren(item).stream().filter(node -> menuData.isVisible(node, query))
                        .findFirst();
                found.ifPresent(this::select);
            }
        } else {
            select(null);
        }

    }

    void selectFirstItem() {
        if (!menuData.getRootItems().isEmpty()) {
            select(menuData.getRootItems().getFirst());
        }
    }

    @Override
    public void onFilterSet(String query) {
        this.searchQuery = query;
        if (query == null || query.isBlank()) {
            filterProvider.setFilter(null);
        } else {
            String lowerQuery = query.toLowerCase().trim();
            filterProvider.setFilter(lowerQuery);
        }
        getDataCommunicator().reset();
        getDataProvider().refreshAll();
        if (!navigating) {
            selectFirstFound(query == null ? "" : query);
        }
        this.getParent().ifPresent(parent->
                TextHighlighter.highlight(parent, searchQuery));

    }

    boolean selectTab(String tabId) {
        Optional<MenuNode> target = menuData.findTabById(tabId);
        if (target.isEmpty()) {
            return false;
        }
        MenuNode node = target.get();
        navigating = true;
        try {
            if (!searchField.isEmpty()) {
                searchField.clear();
            } else if (searchQuery != null && !searchQuery.isBlank()) {
                onFilterSet("");
            }
            List<MenuNode> parents = new ArrayList<>();
            for (MenuNode parent = menuData.getParent(node); parent != null; parent = menuData.getParent(parent)) {
                parents.addFirst(parent);
            }
            parents.forEach(this::expand);
            select(node);
            if (isAttached()) {
                scrollToItem(node);
            }
            return true;
        } finally {
            navigating = false;
        }
    }

    String getSearchQuery() {
        return searchQuery;
    }

    void reload(List<SettingTab> settingTabs) {
        menuData.reload(settingTabs);
    }

    MenuNode getNodeByName(String node) {
        return menuData.getNodeByName(node);
    }

    Set<String> itemNames() {
        return menuData.itemNames();
    }
}