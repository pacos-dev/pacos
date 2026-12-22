package org.pacos.core.component.plugin.view.plugin;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.Unit;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Image;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.orderedlayout.Scroller;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.splitlayout.SplitLayout;
import com.vaadin.flow.data.value.ValueChangeMode;
import java.util.ArrayList;
import java.util.List;

import org.pacos.base.component.NoContent;
import org.pacos.base.utils.component.TextFieldUtils;
import org.pacos.base.utils.notification.NotificationUtils;
import org.pacos.config.repository.data.AppRepository;
import org.pacos.config.repository.info.Plugin;
import org.pacos.core.component.plugin.dto.PluginDTO;
import org.pacos.core.component.plugin.loader.PluginRefreshListener;
import org.pacos.core.component.plugin.proxy.PluginProxy;
import org.pacos.theme.PacosSvgIcon;

public class PluginListView extends Div implements PluginRefreshListener {

    private final transient PluginProxy pluginProxy;
    private final transient AppRepository repository;
    private final UI ui;
    private final boolean installerContext;
    private transient Runnable onLoaded = () -> {};

    public PluginListView(PluginProxy pluginProxy, boolean installerContext) {
        this(pluginProxy, AppRepository.pluginRepo(), installerContext);
    }

    public PluginListView(PluginProxy pluginProxy, AppRepository repository) {
        this(pluginProxy, repository, false);
    }

    private PluginListView(PluginProxy pluginProxy, AppRepository repository, boolean installerContext) {
        this.setSizeFull();
        this.pluginProxy = pluginProxy;
        this.repository = repository;
        this.installerContext = installerContext;
        Image illustration = PacosSvgIcon.PLUGIN_LOADING_STATE.createImage("");
        illustration.setWidth(160, Unit.PIXELS);
        illustration.setHeight(110, Unit.PIXELS);
        NoContent loading = new NoContent(illustration, "Loading plugins",
                "Fetching available plugins from the repository…");
        loading.getElement().setAttribute("role", "status");
        add(loading);
        this.ui = UI.getCurrent();
        addClassName("app-center-catalog");
    }

    public void setOnLoaded(Runnable onLoaded) {
        this.onLoaded = onLoaded;
    }

    @Override
    public void listLoaded(List<Plugin> pluginList) {
        List<PluginDTO> installedPlugins = pluginProxy.getPluginService().findAll();
        List<PluginDTO> pluginsFromRepo = new ArrayList<>();
        if (pluginList != null) {
            pluginsFromRepo = pluginList.stream().map(PluginDTO::new).toList();
        }

        PluginHandler handler = new PluginHandler(installedPlugins, pluginsFromRepo, repository);

        ui.access(() -> {
            try {
                reloadViewInBackground(pluginList, handler);
            } finally {
                onLoaded.run();
            }
            ui.push();
        });
    }

    static NoContent createEmptyState(String title, String description) {
        Image illustration = PacosSvgIcon.PLUGIN_EMPTY_STATE.createImage("");
        illustration.setWidth(120, Unit.PIXELS);
        illustration.setHeight(120, Unit.PIXELS);
        return new NoContent(illustration, title, description);
    }

    private void reloadViewInBackground(List<Plugin> pluginList, PluginHandler handler) {
        removeAll();
        if (pluginList == null && installerContext) {
            NotificationUtils.error("Can't load plugin list from remote server. "
                    + "Check your internet connection or firewall configuration");
        }

        if (handler.getPluginToDisplay().isEmpty()) {
            if (installerContext) {
                Image illustration = PacosSvgIcon.PLUGIN_EMPTY_STATE.createImage("");
                illustration.setWidth(120, Unit.PIXELS);
                illustration.setHeight(120, Unit.PIXELS);
                add(new NoContent(illustration, "There is no plugin to display here now", ""));
            } else {
                add(createEmptyState(pluginList == null
                        ? "Repository unavailable" : "No plugins available",
                        pluginList == null
                                ? "Check the repository URL, network connection or firewall configuration, then select a repository again."
                                : "This repository does not contain any available plugins."));
            }
            return;
        }
        PluginDetails details = new PluginDetails(repository);
        PluginList pluginListDiv = new PluginList(pluginProxy, handler, details, installerContext);
        Scroller scroller = new Scroller(pluginListDiv);
        scroller.setSizeFull();
        scroller.addClassName("app-center-list-scroll");
        VerticalLayout sidebar = new VerticalLayout();
        sidebar.addClassName("app-center-sidebar");
        sidebar.setSizeFull();
        sidebar.setPadding(false);
        sidebar.setSpacing(false);
        TextFieldUtils search = TextFieldUtils.configureSearchField("Search plugins...");
        search.setPrefixComponent(PacosSvgIcon.SEARCH.create());
        search.setValueChangeMode(ValueChangeMode.EAGER);
        Span count = new Span();
        count.addClassName("app-center-count");
        if (!installerContext) {
            sidebar.add(search);
            search.addValueChangeListener(event -> count.setText(
                    pluginListDiv.filter(event.getValue()) + " plugins"));
        }
        count.setText(handler.getPluginToDisplay().size() + " plugins");
        sidebar.add(scroller, count);
        sidebar.setFlexGrow(1, scroller);
        SplitLayout splitLayout = new SplitLayout(sidebar, details, SplitLayout.Orientation.HORIZONTAL);
        splitLayout.setSplitterPosition(35);
        splitLayout.setSizeFull();
        add(splitLayout);
    }
}