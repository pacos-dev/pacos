package org.pacos.core.component.settings.view;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.pacos.base.component.setting.SettingTab;

class MenuDataTest {

    @Test
    void whenReloadCalledThenOldNodesAreRemoved() {
        MenuData menuData = new MenuData(List.of(settingTab("Old", "System", "Security")));

        menuData.reload(List.of(settingTab("New", "System", "Security")));

        assertNull(menuData.getNodeByName("Old"));
        assertNotNull(menuData.getNodeByName("New"));
        assertEquals(1, menuData.getRootItems().size());
        MenuNode system = menuData.getRootItems().getFirst();
        MenuNode security = menuData.getChildren(system).getFirst();
        assertEquals("New", menuData.getChildren(security).getFirst().name());
    }

    @Test
    void whenSettingsTabHasNestedGroupsThenEachGroupIsAddedToItsParent() {
        MenuData menuData = new MenuData(List.of(settingTab("Users", "System", "Security", "Users")));

        MenuNode system = menuData.getRootItems().getFirst();
        MenuNode security = menuData.getChildren(system).getFirst();
        MenuNode usersGroup = menuData.getChildren(security).getFirst();
        MenuNode usersTab = menuData.getChildren(usersGroup).getFirst();

        assertEquals("System", system.name());
        assertEquals("Security", security.name());
        assertEquals("Users", usersGroup.name());
        assertNull(usersGroup.entity());
        assertEquals("Users", usersTab.name());
        assertNotNull(usersTab.entity());
    }

    @Test
    void whenGroupRootMatchesExistingTabThenExistingRootIsReused() {
        SettingTab systemTab = settingTab("System");
        SettingTab securityTab = settingTab("Security", "System", "General");

        MenuData menuData = new MenuData(List.of(systemTab, securityTab));

        assertEquals(1, menuData.getRootItems().size());
        MenuNode system = menuData.getRootItems().getFirst();
        assertEquals("System", system.name());
        assertEquals(systemTab, system.entity());
        assertEquals("General", menuData.getChildren(system).getFirst().name());
        assertEquals("Security", menuData.getChildren(menuData.getChildren(system).getFirst()).getFirst().name());
    }

    @Test
    void whenTabsShareTitleThenOnlyOneTabNodeIsAdded() {
        SettingTab first = settingTab("General", "System");
        SettingTab duplicate = settingTab("General", "Plugins");

        MenuData menuData = new MenuData(List.of(first, duplicate));

        long matchingTabs = menuData.getRootItems().stream()
                .flatMap(root -> menuData.getChildren(root).stream())
                .filter(node -> node.name().equals("General") && node.entity() != null)
                .count();

        assertEquals(1, matchingTabs);
        assertEquals(1, menuData.getRootItems().size());
        assertEquals("System", menuData.getRootItems().getFirst().name());
    }

    @Test
    void whenRootAndGroupedTabsShareTitleThenOnlyRootTabIsAdded() {
        SettingTab rootTab = settingTab("General");
        SettingTab groupedTab = settingTab("General", "System");

        MenuData menuData = new MenuData(List.of(groupedTab, rootTab));

        assertEquals(1, menuData.getRootItems().size());
        MenuNode root = menuData.getRootItems().getFirst();
        assertEquals("General", root.name());
        assertEquals(rootTab, root.entity());
        assertTrue(menuData.getChildren(root).isEmpty());
    }

    @Test
    void whenDifferentGroupPathsShareSegmentNameThenSeparateNodesAreCreated() {
        MenuData menuData = new MenuData(List.of(
                settingTab("First", "System", "General"),
                settingTab("Second", "Plugins", "General")
        ));

        MenuNode system = menuData.getRootItems().stream()
                .filter(node -> node.name().equals("System"))
                .findFirst()
                .orElseThrow();
        MenuNode plugins = menuData.getRootItems().stream()
                .filter(node -> node.name().equals("Plugins"))
                .findFirst()
                .orElseThrow();
        MenuNode systemGeneral = menuData.getChildren(system).getFirst();
        MenuNode pluginsGeneral = menuData.getChildren(plugins).getFirst();

        assertNotSame(systemGeneral, pluginsGeneral);
        assertNotEquals(systemGeneral, pluginsGeneral);
        assertEquals("General", systemGeneral.name());
        assertEquals("General", pluginsGeneral.name());
        assertEquals("First", menuData.getChildren(systemGeneral).getFirst().name());
        assertEquals("Second", menuData.getChildren(pluginsGeneral).getFirst().name());
    }

    @Test
    void whenReloadCalledRepeatedlyThenNewParentReferencesAreUsed() {
        MenuData menuData = new MenuData(List.of(settingTab("Initial", "System", "Security")));

        menuData.reload(List.of(settingTab("Updated", "System", "Security")));
        menuData.reload(List.of(settingTab("Final", "System", "Security")));

        MenuNode system = menuData.getRootItems().getFirst();
        MenuNode security = menuData.getChildren(system).getFirst();

        assertEquals(1, menuData.getRootItems().size());
        assertEquals(1, menuData.getChildren(system).size());
        assertEquals("Final", menuData.getChildren(security).getFirst().name());
        assertTrue(menuData.itemNames().contains("Final"));
        assertFalse(menuData.itemNames().contains("Initial"));
        assertFalse(menuData.itemNames().contains("Updated"));
    }

    @Test
    void whenSameTabInstanceIsProvidedTwiceThenOnlyOneNodeIsAdded() {
        SettingTab tab = settingTab("General", "System");

        MenuData menuData = new MenuData(List.of(tab, tab));

        MenuNode system = menuData.getRootItems().getFirst();
        long matchingTabs = menuData.getChildren(system).stream()
                .filter(node -> node.name().equals("General") && node.entity() == tab)
                .count();

        assertEquals(1, matchingTabs);
    }

    @Test
    void whenTabHasStableIdThenFindOnlyMatchingTab() {
        SettingTab tab = settingTab("Renamed", "System");
        when(tab.getId()).thenReturn("plugin.settings");
        MenuData data = new MenuData(List.of(tab));

        assertEquals(tab, data.findTabById("plugin.settings").orElseThrow().entity());
        assertTrue(data.findTabById("Renamed").isEmpty());
        data.reload(List.of());
        assertTrue(data.findTabById("plugin.settings").isEmpty());
    }

    @Test
    void whenTabIdsAreAmbiguousThenRejectNavigation() {
        SettingTab first = settingTab("First");
        SettingTab second = settingTab("Second");
        when(first.getId()).thenReturn("duplicate");
        when(second.getId()).thenReturn("duplicate");

        assertTrue(new MenuData(List.of(first, second)).findTabById("duplicate").isEmpty());
    }

    private SettingTab settingTab(String title, String... group) {
        SettingTab settingTab = mock(SettingTab.class);
        when(settingTab.getTitle()).thenReturn(title);
        when(settingTab.getGroup()).thenReturn(group);
        return settingTab;
    }
}
