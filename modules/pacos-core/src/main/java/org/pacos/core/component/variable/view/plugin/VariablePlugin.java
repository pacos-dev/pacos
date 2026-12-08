package org.pacos.core.component.variable.view.plugin;

import com.vaadin.flow.component.ClientCallable;
import com.vaadin.flow.component.Unit;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.dialog.DialogVariant;
import com.vaadin.flow.component.html.Image;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.Scroller;
import com.vaadin.flow.component.select.Select;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.pacos.base.component.NoContent;
import org.pacos.base.event.UISystem;
import org.pacos.base.session.UserSession;
import org.pacos.base.utils.component.ButtonUtils;
import org.pacos.base.utils.component.DivUtils;
import org.pacos.base.window.DesktopWindow;
import org.pacos.base.window.DialogJS;
import org.pacos.common.view.grid.decorator.BlurAndFocusDecorator;
import org.pacos.core.component.user.proxy.UserProxyService;
import org.pacos.core.component.variable.dto.UserVariableCollectionDTO;
import org.pacos.core.component.variable.event.user.PasteToClipboardSelectedVariables;
import org.pacos.core.component.variable.event.user.UserVariableCollectionChangeEvent;
import org.pacos.core.component.variable.proxy.UserVariableCollectionProxy;
import org.pacos.core.component.variable.proxy.UserVariableProxy;
import org.pacos.core.component.variable.system.user.UserVariableEvent;
import org.pacos.core.component.variable.view.config.VariableConfig;
import org.pacos.core.component.variable.view.config.VariableHelpConfig;
import org.pacos.theme.PacosSvgIcon;

public class VariablePlugin extends Dialog {
    final PluginVariableGrid variableGrid;
    final PluginVariableGrid globalGrid;
    private final transient UserVariableCollectionProxy service;
    private final transient UserVariableProxy userVariableProxy;
    private final transient UserProxyService userProxyService;
    private final CollectionSelect collectionDTOSelect;
    private transient List<UserVariableCollectionDTO> collectionDTOList;
    private final transient UserVariableCollectionDTO globalCollection;

    public VariablePlugin(UserVariableCollectionProxy userVariableCollectionProxy,
                          UserVariableProxy userVariableProxy,
                          UserProxyService userProxyService) {
        this.userProxyService = userProxyService;
        this.service = userVariableCollectionProxy;
        this.userVariableProxy = userVariableProxy;
        setCloseOnEsc(true);
        setCloseOnOutsideClick(true);
        getFooter().removeAll();
        getHeader().removeAll();
        setWidth(600, Unit.PIXELS);
        setHeight(590, Unit.PIXELS);
        setTop("15px");
        addThemeVariants(DialogVariant.LUMO_NO_PADDING);

        var globalGridNoContent = createEmptyState("No global variables",
                "Configure global variables to reuse values.", "Manage global variables");
        var variableGridNoContent = createEmptyState("No collection variables",
                "Create variables in a collection to reuse values.", "Manage collections");

        this.variableGrid = new PluginVariableGrid(userVariableProxy, userVariableCollectionProxy);
        this.variableGrid.setHeight(250, Unit.PIXELS);

        this.globalGrid = new PluginVariableGrid(userVariableProxy, userVariableCollectionProxy);
        this.globalGrid.setHeight(250, Unit.PIXELS);


        this.collectionDTOList = new ArrayList<>(service.loadUserCollections(UserSession.getCurrent().getUserId()));
        this.globalCollection = fetchGlobalCollection(userVariableCollectionProxy);
        globalGrid.setCollectionId(globalCollection.getId());
        globalGrid.setAddingAllowed(true);
        globalGrid.setVariables(userVariableProxy.loadVariables(globalCollection.getId()));

        this.collectionDTOSelect = new CollectionSelect(collectionDTOList);

        Integer variableCollectionId = UserSession.getCurrent().getUser().getVariableCollectionId();
        UserVariableCollectionDTO selected = collectionDTOList.stream()
                .filter(e -> e.getId().equals(variableCollectionId)).findFirst().orElse(null);
        collectionDTOSelect.setValue(selected);
        reloadVariableGrid(selected);

        collectionDTOSelect.addValueChangeListener(e -> collectionSelectEvent(e.getValue()));

        ButtonUtils manageCollectionBtn = new ButtonUtils("Manage collections", e ->
                openWindowAndMoveToFront(UISystem.getCurrent().getWindowManager().showWindow(VariableConfig.class))).asPrimary().floatRight();

        ButtonUtils helpBtn = new ButtonUtils(PacosSvgIcon.HELP.create(), e ->
                openWindowAndMoveToFront(UISystem.getCurrent().getWindowManager().showWindow(VariableHelpConfig.class))).floatRight();
        helpBtn.setAriaLabel("Variables help");

        HorizontalLayout content = new HorizontalLayout(new DivUtils()
                .withComponents(new DivUtils().withText("Active collection")
                        .withStyle("padding-top", "10px")
                        .withStyle("font-weight", "400")
                        .withStyle("text-shadow", " 0 0 #0b0b0b")
                        .withStyle("width", "120px")
                ),
                collectionDTOSelect,
                manageCollectionBtn,
                helpBtn);
        content.getStyle().set("background-color", "var(--pacos-background-secondary)");

        content.setPadding(true);
        add(content);

        add(new Scroller(variableGrid));
        variableGrid.setEmptyStateComponent(variableGridNoContent);
        add(new DivUtils()
                .withStyle("background-color", "var(--pacos-background-secondary)")
                .withComponents(new DivUtils().withText("Global scope")
                        .withStyle("padding-top", "6px")
                        .withStyle("margin", "auto")
                        .withStyle("font-weight", "400")
                        .withStyle("text-shadow", " 0 0 #0b0b0b")
                        .withStyle("width", "100px")));
        add(new Scroller(globalGrid));
        globalGrid.setEmptyStateComponent(globalGridNoContent);

        UISystem.getCurrent().subscribe(UserVariableEvent.REFRESH_COLLECTION_LIST, e -> refreshCollectionList(collectionDTOSelect, variableCollectionId));
        UISystem.getCurrent().subscribe(UserVariableEvent.REFRESH_VARIABLE_LIST, e -> onRefreshVariableListEvent((UserVariableCollectionDTO) e, collectionDTOSelect));

        BlurAndFocusDecorator.configureFor(variableGrid.grid());
        BlurAndFocusDecorator.configureFor(globalGrid.grid());

        addOpenedChangeListener(this::addCopyShortcutListener);
        DialogJS.setAbsolutePosition("unset", "0", "0", this);
    }

    private void openWindowAndMoveToFront(DesktopWindow dw) {
        UISystem.getCurrent().getWindowManager().showAndMoveToFront(dw);
        close();
    }

    private void collectionSelectEvent(UserVariableCollectionDTO value) {
        if (isOpened()) {
            UserVariableCollectionChangeEvent.fireEvent(value, UISystem.getCurrent(), userProxyService);
            reloadVariableGrid(value);
        }
    }

    private void reloadVariableGrid(UserVariableCollectionDTO selected) {
        if (selected != null) {
            variableGrid.setCollectionId(selected.getId());
            variableGrid.setAddingAllowed(true);
            this.variableGrid.setVariables(userVariableProxy.loadVariables(selected.getId()));
        } else {
            variableGrid.setAddingAllowed(false);
            this.variableGrid.setVariables(new ArrayList<>());
        }
    }

    private UserVariableCollectionDTO fetchGlobalCollection(UserVariableCollectionProxy userVariableCollectionProxy) {
        UserVariableCollectionDTO collectionDTO;
        Optional<UserVariableCollectionDTO> globalOpt = collectionDTOList.stream()
                .filter(UserVariableCollectionDTO::isGlobal).findFirst();

        if (globalOpt.isEmpty()) {
            collectionDTO = userVariableCollectionProxy.createGlobalCollection(UserSession.getCurrent().getUserId());
        } else {
            collectionDTO = globalOpt.get();
            collectionDTOList.remove(collectionDTO);
        }
        return collectionDTO;
    }

    private void onRefreshVariableListEvent(UserVariableCollectionDTO refreshedCollection, Select<UserVariableCollectionDTO> collectionDTOSelect) {
        if (collectionDTOSelect.getValue() != null && refreshedCollection.equals(collectionDTOSelect.getValue())) {
            variableGrid.updateVariableList(refreshedCollection.getVariables());
        }
        if (refreshedCollection.getId().equals(globalCollection.getId())) {
            globalGrid.updateVariableList(refreshedCollection.getVariables());
        }
    }

    private NoContent createEmptyState(String title, String description, String actionLabel) {
        Image illustration = PacosSvgIcon.VARIABLE_EMPTY_STATE.createImage("");
        illustration.setWidth("80px");
        illustration.setHeight("80px");

        Button action = new Button(actionLabel, e -> {
            UISystem.getCurrent().getWindowManager().showWindow(VariableConfig.class);
            close();
        });
        action.addThemeVariants(ButtonVariant.LUMO_TERTIARY, ButtonVariant.LUMO_SMALL);

        return new NoContent(illustration, title, description).add(action);
    }

    private void refreshCollectionList(Select<UserVariableCollectionDTO> collectionDTOSelect, Integer variableCollectionId) {
        this.collectionDTOList = new ArrayList<>(service.loadUserCollections(UserSession.getCurrent().getUserId()));
        collectionDTOList.remove(globalCollection);

        collectionDTOSelect.setItems(collectionDTOList);
        if (UserSession.getCurrent().getUser().getVariableCollectionId() == null) {
            collectionDTOSelect.setValue(null);
            this.variableGrid.setAddingAllowed(false);
            this.variableGrid.setVariables(null);
        } else {
            UserVariableCollectionDTO s = collectionDTOList.stream().filter(es -> es.getId().equals(variableCollectionId))
                    .findFirst().orElse(null);
            if (s != null) {
                collectionDTOSelect.setValue(s);
                this.variableGrid.setAddingAllowed(true);
                this.variableGrid.setVariables(userVariableProxy.loadVariables(s.getId()));
            }
        }
    }

    private void addCopyShortcutListener(Dialog.OpenedChangeEvent e) {
        getElement().executeJs(
                "document.addEventListener('keydown', function(e) {" +
                        "   if (e.ctrlKey && e.key === 'c') {" +
                        "       $0.$server.copyVariablesToClipboard();" +  // Wywołanie metody serwerowej
                        "   }" +
                        "});",
                this
        );
    }

    //Called when client uses shortcut ctrl + c on selected line in grid
    @ClientCallable
    public void copyVariablesToClipboard() {
        if (this.isOpened()) {
            getActiveGrid().ifPresent(grid ->
                    PasteToClipboardSelectedVariables.fireEvent(grid.getSelectedItems()));
        }
    }

    private Optional<PluginVariableGrid> getActiveGrid() {
        if (globalGrid.getElement().hasAttribute("focused")) {
            return Optional.of(globalGrid);
        }
        if (variableGrid.getElement().hasAttribute("focused")) {
            return Optional.of(variableGrid);
        }
        return Optional.empty();
    }
}
