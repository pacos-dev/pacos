package org.pacos.core.component.settings.view;

import com.vaadin.flow.component.ComponentUtil;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.grid.GridSingleSelectionModel;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.treegrid.CollapseEvent;
import com.vaadin.flow.component.treegrid.ExpandEvent;
import com.vaadin.flow.data.provider.hierarchy.HierarchicalQuery;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.pacos.base.component.setting.SettingTab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MenuGridTest {

    @Test
    void whenInitializedThenSelectionModeIsSingleAndDeselectIsDisallowed() {
        MenuGrid grid = new MenuGrid(List.of());
        GridSingleSelectionModel<MenuNode> selectionModel = (GridSingleSelectionModel<MenuNode>) grid.getSelectionModel();

        assertEquals(Grid.SelectionMode.SINGLE, grid.getSelectionMode());
        assertFalse(selectionModel.isDeselectAllowed());
    }

    @Test
    void whenSearchMatchesNestedContentThenKeepAncestorsAndSelectPage() {
        SettingTab tab = tab("target", "Target", "credentials permissions", "Parent", "Child");
        SettingTab other = tab("other", "Other", "unrelated");
        List<String> highlights = new ArrayList<>();
        MenuGrid grid = new MenuGrid(List.of(tab, other), Runnable::run, highlights::add);

        grid.onFilterSet("  PERMISSIONS  ");

        assertEquals(1, grid.searchResultCount());
        assertEquals(tab, grid.asSingleSelect().getValue().entity());
        assertEquals(List.of("Parent"), grid.getDataProvider().fetch(new HierarchicalQuery<>(null, null))
                .map(MenuNode::name).toList());
        assertTrue(grid.isExpanded(grid.getNodeByName("Parent")));
        assertTrue(grid.isExpanded(grid.getNodeByName("Child")));
        assertEquals("PERMISSIONS", highlights.getLast());
        verify(tab, never()).generateContent();
        verify(other, never()).generateContent();
    }

    @Test
    void whenClearQueryThenRestoreAllRoots() {
        MenuGrid grid = new MenuGrid(List.of(tab("a", "Alpha", "alpha"), tab("b", "Beta", "beta")));
        grid.onFilterSet("alpha");
        grid.onFilterSet("");

        assertEquals(0, grid.searchResultCount());
        assertEquals(2, grid.getDataProvider().getChildCount(new HierarchicalQuery<>(null, null)));
    }

    @Test
    void whenLegacyTabHasNullIndexThenExcludeItFromSearch() {
        MenuGrid grid = new MenuGrid(List.of(tab("a", "Alpha", null)));
        grid.onFilterSet("alpha");

        assertEquals(0, grid.searchResultCount());
        assertEquals(0, grid.getDataProvider().getChildCount(new HierarchicalQuery<>(null, null)));
    }

    @Test
    void whenSelectFirstItemCalledThenFirstRootIsSelected() {
        MenuGrid grid = new MenuGrid(List.of(tab("root", "RootTitle", null)));
        grid.selectFirstItem();

        assertEquals("RootTitle", grid.asSingleSelect().getValue().name());
    }

    @Test
    void whenReloadCalledThenRefreshActiveSearch() {
        MenuGrid grid = new MenuGrid(List.of(tab("a", "Alpha", "permissions")));
        grid.onFilterSet("permissions");
        SettingTab replacement = tab("b", "Beta", "permissions");
        grid.reload(List.of(replacement));

        assertNotNull(grid.getNodeByName("Beta"));
        assertEquals(1, grid.searchResultCount());
        assertEquals(replacement, grid.asSingleSelect().getValue().entity());
    }

    @Test
    void whenSelectNestedTabThenClearSearchAndExpandParents() {
        SettingTab target = tab("plugin.target", "Target", "target", "Parent", "Child");
        MenuGrid grid = new MenuGrid(List.of(target, tab("other", "Other", "other")));
        grid.onFilterSet("other");

        assertTrue(grid.selectTab("plugin.target"));
        assertEquals("", grid.getSearchQuery());
        assertEquals(target, grid.asSingleSelect().getValue().entity());
        assertTrue(grid.isExpanded(grid.getNodeByName("Parent")));
        assertTrue(grid.isExpanded(grid.getNodeByName("Child")));
        assertFalse(grid.selectTab("unknown"));
    }

    @Test
    void whenSelectNestedTabThenDataProviderResolvesAncestors() {
        MenuGrid grid = new MenuGrid(List.of(tab("target", "Target", "target", "Parent", "Child")));
        grid.onFilterSet("target");
        assertTrue(grid.selectTab("target"));
        MenuNode target = grid.asSingleSelect().getValue();
        MenuNode child = grid.getNodeByName("Child");
        MenuNode parent = grid.getNodeByName("Parent");
        assertEquals(child, grid.getDataProvider().getParent(target));
        assertEquals(parent, grid.getDataProvider().getParent(child));
        assertNull(grid.getDataProvider().getParent(parent));
    }

    @Test
    void whenRenderMatchedDirtyTabThenPreserveDirtyClass() {
        MenuGrid grid = new MenuGrid(List.of(tab("a", "Alpha", "alpha")));
        grid.setTabModified("a", true);
        grid.onFilterSet("alpha");

        Span label = grid.renderLabel(grid.getNodeByName("Alpha"));
        assertTrue(label.getClassNames().contains("pacos-settings-tab-dirty"));
        assertTrue(label.getChildren().findFirst().orElseThrow().getElement()
                .getClassList().contains("pacos-search-match"));
    }

    @Test
    void whenGenerateLabelThenSetNodeNameAsText() {
        assertEquals("test", MenuGrid.generateLabel(new MenuNode("test", null)).getText());
    }

    @Test
    void whenQueryIsExtendedThenRevealSameSelectedPageWithNewQuery() {
        SettingTab variables = tab("variables", "Variables", "variables");
        List<String> highlights = new ArrayList<>();
        MenuGrid grid = new MenuGrid(List.of(variables), Runnable::run, highlights::add);

        grid.onFilterSet("var");
        grid.onFilterSet("vari");

        assertEquals(variables, grid.asSingleSelect().getValue().entity());
        assertEquals(1, grid.searchResultCount());
        assertEquals("vari", highlights.getLast());
    }

    @Test
    void whenSearchHasNoMatchesThenDeselectActivePageAndRestoreItOnClear() {
        SettingTab dock = tab("dock", "Dock", "dock");
        MenuGrid grid = new MenuGrid(List.of(dock));
        grid.onFilterSet("dock");
        grid.onFilterSet("dock xyz");

        assertEquals(0, grid.searchResultCount());
        assertTrue(grid.asSingleSelect().isEmpty());
        assertEquals(0, grid.getDataProvider().getChildCount(new HierarchicalQuery<>(null, null)));

        grid.onFilterSet("");
        assertEquals(dock, grid.asSingleSelect().getValue().entity());
    }

    @Test
    void whenSearchHasMatchesAgainThenSelectMatchingPage() {
        SettingTab dock = tab("dock", "Dock", "dock");
        SettingTab variables = tab("variables", "Variables", "variables");
        MenuGrid grid = new MenuGrid(List.of(dock, variables));
        grid.onFilterSet("dock");
        grid.onFilterSet("missing");
        grid.onFilterSet("var");

        assertEquals(variables, grid.asSingleSelect().getValue().entity());
        assertEquals(1, grid.searchResultCount());
    }

    @Test
    void whenQueryChangesWithoutSelectionChangeThenPublishEachCompletedQuery() {
        SettingTab variables = tab("variables", "Variables", "variables");
        List<String> highlights = new ArrayList<>();
        MenuGrid grid = new MenuGrid(List.of(variables), Runnable::run, highlights::add);
        grid.selectFirstItem();

        grid.onFilterSet("var");
        grid.onFilterSet("vari");
        grid.onFilterSet("var");
        grid.onFilterSet("");

        assertEquals(List.of("var", "vari", "var", ""), highlights);
        assertEquals(variables, grid.asSingleSelect().getValue().entity());
    }

    @Test
    void whenClientExpandsParentThenSelectItsSettingsPage() {
        SettingTab parent = tab("parent", "Parent", "parent");
        MenuGrid grid = new MenuGrid(List.of(parent, tab("child", "Child", "child", "Parent")));
        MenuNode node = grid.getNodeByName("Parent");
        grid.select(grid.getNodeByName("Child"));

        ComponentUtil.fireEvent(grid, new ExpandEvent<>(grid, true, List.of(node)));

        assertEquals(node, grid.asSingleSelect().getValue());
    }

    @Test
    void whenClientCollapsesParentThenSelectItsSettingsPage() {
        SettingTab parent = tab("parent", "Parent", "parent");
        MenuGrid grid = new MenuGrid(List.of(parent, tab("child", "Child", "child", "Parent")));
        MenuNode node = grid.getNodeByName("Parent");
        grid.select(grid.getNodeByName("Child"));

        ComponentUtil.fireEvent(grid, new CollapseEvent<>(grid, true, List.of(node)));

        assertEquals(node, grid.asSingleSelect().getValue());
    }

    @Test
    void whenServerExpandsOrCollapsesParentThenKeepSelectedPage() {
        MenuGrid grid = new MenuGrid(List.of(tab("parent", "Parent", "parent"),
                tab("child", "Child", "child", "Parent")));
        MenuNode parent = grid.getNodeByName("Parent");
        MenuNode child = grid.getNodeByName("Child");
        grid.select(child);

        ComponentUtil.fireEvent(grid, new ExpandEvent<>(grid, false, List.of(parent)));
        ComponentUtil.fireEvent(grid, new CollapseEvent<>(grid, false, List.of(parent)));

        assertEquals(child, grid.asSingleSelect().getValue());
    }

    @Test
    void whenClientExpandsGroupWithoutPageThenKeepSelectedPage() {
        MenuGrid grid = new MenuGrid(List.of(tab("child", "Child", "child", "Group")));
        MenuNode child = grid.getNodeByName("Child");
        grid.select(child);

        ComponentUtil.fireEvent(grid, new ExpandEvent<>(grid, true, List.of(grid.getNodeByName("Group"))));

        assertEquals(child, grid.asSingleSelect().getValue());
    }

    private static SettingTab tab(String id, String title, String index, String... group) {
        SettingTab tab = mock(SettingTab.class);
        when(tab.getId()).thenReturn(id);
        when(tab.getTitle()).thenReturn(title);
        when(tab.getSearchIndex()).thenReturn(index);
        when(tab.getGroup()).thenReturn(group);
        return tab;
    }
}
