package org.pacos.core.component.menu;

import com.vaadin.flow.component.Key;
import com.vaadin.flow.component.KeyDownEvent;
import com.vaadin.flow.component.Unit;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Image;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.Icon;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.textfield.Autocomplete;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.data.value.ValueChangeMode;
import com.vaadin.flow.server.streams.DownloadHandler;
import java.nio.file.Path;
import java.util.Set;

import org.pacos.base.event.ModuleEvent;
import org.pacos.base.event.UISystem;
import org.pacos.base.session.UserSession;
import org.pacos.base.utils.component.ImageUtils;
import org.pacos.base.window.DesktopWindow;
import org.pacos.base.window.config.WindowConfig;
import org.pacos.core.component.plugin.manager.PluginResource;
import org.pacos.core.component.plugin.manager.PluginState;
import org.pacos.theme.TopMenuClass;

public class ApplicationsModal extends Dialog {


    private transient Set<WindowConfig> applications = Set.of();
    private final Div board;
    private final ApplicationsModal dialog;
    final TextField searchField;
    final UserSession userSession;
    private final transient PluginState pluginState;

    public ApplicationsModal(PluginState pluginState) {
        this.pluginState = pluginState;
        this.userSession = UserSession.getCurrent();
        addClassName("applications-modal");
        setCloseOnEsc(true);
        setCloseOnOutsideClick(true);
        getFooter().removeAll();
        getHeader().removeAll();
        setWidth(432, Unit.PIXELS);
        setHeight(335, Unit.PIXELS);
        this.dialog = this;

        this.searchField = new TextField();
        searchField.setClassName("search-filter");
        searchField.setClearButtonVisible(true);
        searchField.setPlaceholder("Find application");
        searchField.setAutocomplete(Autocomplete.OFF);
        searchField.setPrefixComponent(new Icon(VaadinIcon.SEARCH));
        searchField.setValueChangeMode(ValueChangeMode.EAGER);
        searchField.focus();
        searchField.setWidthFull();
        searchField.addValueChangeListener(e -> {
            if (isOpened()) {
                displayApplicationList();
            }
        });
        searchField.addKeyDownListener(this::onKeyDownEvent);

        add(searchField);

        this.board = new Div();
        board.addClassName(TopMenuClass.BOARD.getName());
        add(board);
        setTop("19px");
        setLeft("34px");
        addOpenedChangeListener(event -> {
            if (!event.isOpened()) {
                releaseApplications();
            }
        });
        addDetachListener(event -> releaseApplications());
        UISystem.getCurrent().subscribeOnAttached(this, ModuleEvent.PLUGIN_INSTALL_STATE_CHANGED, e -> asyncReloadApplications());
    }

    void onKeyDownEvent(KeyDownEvent e) {
        if (e.getKey().equals(Key.ENTER)) {
            runFirstOnList(searchField.getValue());
        }
    }

    private void runFirstOnList(String filters) {
        if (!isOpened()) {
            return;
        }
        applications.stream().filter(e -> e.title().toLowerCase().contains(filters.toLowerCase()))
                .findFirst().ifPresent(e -> onClickListener(e, dialog));
    }

    private void displayApplicationList() {
        board.removeAll();
        applications.stream().filter(e -> e.title().toLowerCase().contains(searchField.getValue().toLowerCase()))
                .forEach(e -> board.add(buildIconElement(e, dialog)));
        pluginState.isInstallationInProgress().ifPresent(plugin -> {
            Div element = new Div();
            element.addClassNames(TopMenuClass.ICON_TILE.getName(), TopMenuClass.BLINK_IMAGE.getName());
            Path icon = plugin.getIconAbsolutePath();

            final Image image = ImageUtils.fromLocation(icon, plugin.getArtifactName());
            image.addClassName(TopMenuClass.ICON_IMAGE.getName());
            element.add(image);
            final Span title = new Span(plugin.getName());
            title.addClassName(TopMenuClass.TITLE.getName());
            element.add(title);
            board.add(element);

        });
    }

    private static Div buildIconElement(WindowConfig config, Dialog appDialog) {
        Div element = new Div();
        element.addClassName(TopMenuClass.ICON_TILE.getName());
        Image image;
        try {
            image = new Image(DownloadHandler.forClassResource(
                    config.getClass(), "/META-INF/resources/" + config.icon()), config.icon());
        } catch (Exception e) {
            image = new Image();
        }
        image.addClassName(TopMenuClass.ICON_IMAGE.getName());
        element.add(image);
        final Span title = new Span(config.title());
        title.addClassName(TopMenuClass.TITLE.getName());
        element.add(title);
        element.addClickListener(e -> onClickListener(config, appDialog));
        return element;
    }

    private static void onClickListener(WindowConfig config, Dialog appDialog) {
        appDialog.close();
        DesktopWindow dw = UISystem.getCurrent().getWindowManager().showWindow(config.getClass());
        dw.open();
        dw.moveToFront();
    }

    @Override
    public void open() {
        this.applications = PluginResource.getAppWindowConfigForUser(UserSession.getCurrent());
        searchField.setValue("");
        displayApplicationList();
        searchField.blur();
        searchField.focus();
        super.open();
    }

    private void releaseApplications() {
        applications = Set.of();
        board.removeAll();
    }

    private void asyncReloadApplications() {
        this.getUI().ifPresent(ui -> ui.access(() -> {
            if (!isOpened()) {
                return;
            }
            this.applications = PluginResource.getAppWindowConfigForUser(userSession);
            displayApplicationList();
            ui.push();
        }));
    }
}
