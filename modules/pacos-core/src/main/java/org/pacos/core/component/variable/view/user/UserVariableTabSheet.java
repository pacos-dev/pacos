package org.pacos.core.component.variable.view.user;

import java.util.HashMap;
import java.util.Map;
import java.util.List;
import java.util.Optional;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Image;
import com.vaadin.flow.component.tabs.Tab;
import org.pacos.base.component.NoContent;
import org.pacos.theme.PacosSvgIcon;
import org.pacos.base.event.UISystem;
import org.pacos.base.utils.component.ButtonUtils;
import org.pacos.base.utils.component.TabSheetUtils;
import org.pacos.base.window.shortcut.ShortcutPlatformResolver;
import org.pacos.common.view.tab.TabMonitoring;
import org.pacos.core.component.variable.dto.UserVariableCollectionDTO;
import org.pacos.core.component.variable.dto.UserVariableDTO;
import org.pacos.core.component.variable.event.user.PasteToClipboardSelectedVariables;
import org.pacos.core.component.variable.event.user.PasteVariableEvent;
import org.pacos.core.component.variable.event.user.SaveUserVariableEvent;
import org.pacos.core.component.variable.system.user.UserVariableEvent;
import org.pacos.core.component.variable.system.user.UserVariableSystem;

public class UserVariableTabSheet extends Div {

    private final Map<UserVariableCollectionDTO, TabMonitoring> userVariableCollectionDTOTabMap = new HashMap<>();
    private final transient UserVariableSystem system;
    private final TabSheetUtils tabSheet;
    private final NoContent noContent;
    private final Map<Tab, UserVariableForm> contentMap = new HashMap<>();
    private final transient VariableMenuBar menu;

    public UserVariableTabSheet(UserVariableSystem system) {
        this.system = system;
        this.tabSheet = new TabSheetUtils();
        this.menu = new VariableMenuBar(system);
        system.setVariableGrid(this);

        Button closeBtn = new ButtonUtils("Close all", e -> closeAll()).tabsheetBtn();
        closeBtn.getElement().setAttribute("aria-label", "Close all");
        tabSheet.setSuffixComponent(closeBtn);

        Button saveButton = new ButtonUtils("Save", e -> saveVariables()).tabsheetBtn();

        saveButton.getElement().setAttribute("aria-label", "Save");
        saveButton.setTooltipText(ShortcutPlatformResolver.getModifierLabel() + " + S");
        tabSheet.setPrefixComponent(saveButton);

        system.subscribe(UserVariableEvent.OPEN_COLLECTION_VARIABLE_TAB, o -> openTab((UserVariableCollectionDTO) o));
        system.subscribe(UserVariableEvent.CLOSE_ALL_TABS, o -> closeAll());
        system.subscribe(UserVariableEvent.CLOSE_TAB, o -> closeTab((UserVariableCollectionDTO) o));
        system.subscribe(UserVariableEvent.REFRESH_COLLECTION_NAME, o -> refreshTabName((UserVariableCollectionDTO) o));
        noContent = createEmptyState();
        tabSheet.addSelectedChangeListener(e -> synchronizeCollectionSelection());
        if (system.getCollectionGrid() != null) {
            system.getCollectionGrid().addSelectionListener(e -> e.getFirstSelectedItem()
                    .map(userVariableCollectionDTOTabMap::get)
                    .filter(tab -> tab != tabSheet.getSelectedTab())
                    .ifPresent(tabSheet::setSelectedTab));
        }
        refreshContent();

        add(noContent);
        add(menu);
        add(tabSheet);

        system.subscribe(UserVariableEvent.SAVE_SHORTCUT_EVENT, e -> saveVariables());
        UISystem.getCurrent().subscribe(UserVariableEvent.REFRESH_VARIABLE, e -> refreshVariables((UserVariableDTO) e));

        system.subscribe(UserVariableEvent.COPY_SHORTCUT_EVENT, e -> onCopyVariablesEvent());
        system.subscribe(UserVariableEvent.DELETE_SHORTCUT_EVENT, e -> onElementDeletedEvent());
        system.subscribe(UserVariableEvent.PASTE_SHORTCUT_EVENT, e -> onPasteVariablesEvent());
    }

    private NoContent createEmptyState() {
        Image illustration = PacosSvgIcon.VARIABLE_EMPTY_STATE.createImage("");
        illustration.setWidth("120px");
        illustration.setHeight("120px");

        return new NoContent(illustration, "No collection selected",
                "Select a collection from the list to open its variables, or create a new collection.");
    }

    private void synchronizeCollectionSelection() {
        UserVariableCollectionGrid grid = system.getCollectionGrid();
        if (grid == null) {
            return;
        }
        Tab selected = tabSheet.getSelectedTab();
        userVariableCollectionDTOTabMap.entrySet().stream()
                .filter(entry -> entry.getValue() == selected)
                .map(Map.Entry::getKey)
                .findFirst()
                .ifPresentOrElse(grid::select, grid::deselectAll);
    }

    private void refreshVariables(UserVariableDTO e) {
        contentMap.values().forEach(form -> form.refreshVariableChangesFromPlugin(e));
    }

    private void onPasteVariablesEvent() {
        getSelectedTab().ifPresent(selectedTab -> {
            if (selectedTab.isEditorClosed()) {
                PasteVariableEvent.fireEvent(system, getSelectedTab().get());
            }
        });
    }

    private void onCopyVariablesEvent() {
        getSelectedTab().ifPresent(selectedTab -> {
            if (selectedTab.isEditorClosed() && !getSelectedTab().get()
                    .getSelectedItems()
                    .isEmpty()) {
                PasteToClipboardSelectedVariables.fireEvent(getSelectedTab().get().getSelectedItems());
            }
        });
    }

    private void onElementDeletedEvent() {
        getSelectedTab().ifPresent(selectedTab -> {
            if (selectedTab.isEditorClosed() && !getSelectedTab().get()
                    .getSelectedItems()
                    .isEmpty()) {
                for (UserVariableDTO userVariableDTO : getSelectedTab().get().getSelectedItems()) {
                    getSelectedTab().get().removeParam(userVariableDTO);
                }
            }
        });
    }

    private void saveVariables() {
        this.userVariableCollectionDTOTabMap.entrySet().stream()
                .filter(entry -> entry.getValue().equals(tabSheet.getSelectedTab()))
                .findFirst().ifPresent(entry -> {
                    UserVariableForm form = (UserVariableForm) this.tabSheet.getComponent(entry.getValue());
                    SaveUserVariableEvent.fireEvent(system, entry.getKey(), form);
                });
    }

    private void refreshTabName(UserVariableCollectionDTO o) {
        if (userVariableCollectionDTOTabMap.containsKey(o)) {
            userVariableCollectionDTOTabMap.get(o).setLabel(o.getName());
        }
    }

    private void openTab(UserVariableCollectionDTO e) {
        if (userVariableCollectionDTOTabMap.get(e) == null) {
            final TabMonitoring tab = new TabMonitoring(e.getName());
            tab.add(generateCloseBtn(e));
            UserVariableForm content = new UserVariableForm(system, e, tab);
            contentMap.put(tab, content);
            userVariableCollectionDTOTabMap.put(e, tab);
            tabSheet.add(tab, content);
        }
        tabSheet.setSelectedTab(userVariableCollectionDTOTabMap.get(e));
        synchronizeCollectionSelection();
        refreshContent();
    }

    private Button generateCloseBtn(UserVariableCollectionDTO dto) {
        return new ButtonUtils().tabCloseBtn().withClickListener(e -> closeTab(dto));
    }

    private void closeTab(UserVariableCollectionDTO dto) {
        if (userVariableCollectionDTOTabMap.containsKey(dto)) {
            Tab tab = userVariableCollectionDTOTabMap.get(dto);
            contentMap.remove(tab);
            userVariableCollectionDTOTabMap.remove(dto);
            tabSheet.remove(tab);

        }
        refreshContent();
    }

    public void closeAll() {
        var tabs = List.copyOf(userVariableCollectionDTOTabMap.values());
        userVariableCollectionDTOTabMap.clear();
        contentMap.clear();
        tabs.forEach(tabSheet::remove);
        synchronizeCollectionSelection();
        refreshContent();
    }

    private void refreshContent() {
        tabSheet.setVisible(tabSheet.getSelectedTab() != null);
        menu.setVisible(tabSheet.getSelectedTab() != null);
        noContent.setVisible(tabSheet.getSelectedTab() == null);
    }

    Optional<UserVariableForm> getSelectedTab() {
        if (tabSheet.getSelectedTab() != null) {
            return Optional.ofNullable(contentMap.get(tabSheet.getSelectedTab()));
        }
        return Optional.empty();
    }

    TabSheetUtils getTabSheet() {
        return tabSheet;
    }
}
