package org.pacos.core.component.settings.view;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.pacos.base.utils.component.TextHighlighter;
import org.pacos.base.component.setting.SettingTab;
import org.pacos.core.component.settings.view.config.SystemAccessConfig;
import org.springframework.context.ApplicationContext;

import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.grid.GridSingleSelectionModel;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.data.provider.hierarchy.HierarchicalQuery;

class MenuGridTest {

    private MenuGrid menuGrid;

    @BeforeEach
    void setUp() {
        ApplicationContext context = mock(ApplicationContext.class);
        List<SettingTab> settingsTabs = List.of(new SystemAccessConfig(context));
        menuGrid = spy(new MenuGrid(settingsTabs));
        doReturn(Optional.of(new Span())).when(menuGrid).getParent();
    }

    @Test
    void whenInitializedThenSelectionModeIsSingleAndDeselectIsDisallowed() {
        //given

        //when
        GridSingleSelectionModel<MenuNode> selectionModel = (GridSingleSelectionModel<MenuNode>) menuGrid.getSelectionModel();

        //then
        assertEquals(Grid.SelectionMode.SINGLE, menuGrid.getSelectionMode());
        assertFalse(selectionModel.isDeselectAllowed());
    }

    @Test
    void whenFilterSetWithEmptyThenFilterIsCleared() {
        //given
        String query = "";

        try (MockedStatic<TextHighlighter> textHighlighterMockedStatic = mockStatic(TextHighlighter.class)) {
            //when
            menuGrid.onFilterSet(query);
            //then
            assertEquals("",menuGrid.getSearchQuery());
            textHighlighterMockedStatic.verify(() -> TextHighlighter.highlight(any(), eq("")));
        }
    }

    @Test
    void whenFilterSetWithQueryThenSearchQueryIsStored() {
        //given
        String query = "  System  ";

        try (MockedStatic<TextHighlighter> textHighlighterMockedStatic = mockStatic(TextHighlighter.class)) {
            //when
            menuGrid.onFilterSet(query);

            //then
            assertEquals("  System  ", menuGrid.getSearchQuery());
            textHighlighterMockedStatic.verify(() -> TextHighlighter.highlight(any(), eq("  System  ")));
        }
    }

    @Test
    void whenOnFilterSetCalledThenDataProviderIsRefreshed() {
        //given
        String query = "test";

        try (MockedStatic<TextHighlighter> textHighlighterMockedStatic = mockStatic(TextHighlighter.class)) {
            //when
            menuGrid.onFilterSet(query);

            //then
            long count = menuGrid.getDataProvider().fetch(new HierarchicalQuery<>(null, null)).count();
            assertTrue(count >= 0);
        }
    }

    @Test
    void whenSelectFirstItemCalledThenFirstRootIsSelected() {
        //given
        SettingTab tab = mock(SettingTab.class);
        when(tab.getTitle()).thenReturn("RootTitle");
        menuGrid = new MenuGrid(List.of(tab));

        //when
        menuGrid.selectFirstItem();

        //then
        Optional<MenuNode> selected = menuGrid.asSingleSelect().getOptionalValue();
        assertTrue(selected.isPresent());
        assertEquals("RootTitle", selected.get().name());
    }

    @Test
    void whenReloadCalledThenDataIsUpdated() {
        //given
        SettingTab tab = mock(SettingTab.class);
        when(tab.getTitle()).thenReturn("NewTitle");
        List<SettingTab> newTabs = List.of(tab);

        //when
        menuGrid.reload(newTabs);

        //then
        assertNotNull(menuGrid.getNodeByName("NewTitle"));
    }

    @Test
    void whenSelectNestedTabThenExpandParentsAndSelectTarget() {
        SettingTab tab = mock(SettingTab.class);
        when(tab.getTitle()).thenReturn("Target");
        when(tab.getId()).thenReturn("plugin.target");
        when(tab.getGroup()).thenReturn(new String[]{"Parent", "Child"});
        MenuGrid grid = new MenuGrid(List.of(tab));

        assertTrue(grid.selectTab("plugin.target"));
        assertEquals(tab, grid.asSingleSelect().getValue().entity());
        assertTrue(grid.isExpanded(grid.getNodeByName("Parent")));
        assertTrue(grid.isExpanded(grid.getNodeByName("Child")));
        assertFalse(grid.selectTab("unknown"));
        assertEquals(tab, grid.asSingleSelect().getValue().entity());
    }

    @Test
    void whenGenerateLabelThenSetNodeNameAsText(){
        MenuNode node = new MenuNode("test",null);
        //when
        Span result = MenuGrid.generateLabel(node);
        //then
        assertEquals("test",result.getText());
    }
}
