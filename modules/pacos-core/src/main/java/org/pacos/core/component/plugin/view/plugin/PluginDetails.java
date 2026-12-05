package org.pacos.core.component.plugin.view.plugin;

import com.vaadin.flow.component.DetachEvent;
import com.vaadin.flow.component.Text;
import com.vaadin.flow.component.UIDetachedException;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Image;
import com.vaadin.flow.component.orderedlayout.Scroller;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.tabs.TabSheet;
import org.pacos.base.component.Spinner;
import org.pacos.base.component.Style;
import org.pacos.base.utils.component.DivUtils;
import org.pacos.base.utils.component.LiUtils;
import org.pacos.base.utils.component.SpanUtils;
import org.pacos.base.utils.component.TabSheetUtils;
import org.pacos.base.utils.component.UlUtils;
import org.pacos.config.repository.data.AppRepository;
import org.pacos.config.repository.info.PluginRelease;
import org.pacos.core.component.plugin.dto.PluginDTO;
import org.pacos.core.component.plugin.event.LoadPluginDetailEvent;
import org.pacos.core.component.plugin.loader.PluginDetailsLoader;
import org.pacos.config.repository.info.PluginInfo;

public class PluginDetails extends Div {
    private final transient AppRepository repository;
    private PluginDTO currentDisplayed;
    private Button passedBtn;
    private Button btn;

    public PluginDetails() {
        this(AppRepository.pluginRepo());
    }

    public PluginDetails(AppRepository repository) {
        this.repository = repository;
        this.addClassName("m-detail");
        setSizeFull();
        showEmptyState("Select a plugin", "Choose a plugin from the list to view its details.");
    }

    private void showEmptyState(String title, String description) {
        removeAll();
        add(PluginListView.createEmptyState(title, description));
    }

    public void showForPlugin(PluginDTO plugin) {
        if (currentDisplayed != null && currentDisplayed == plugin) {
            return;
        }
        this.currentDisplayed = plugin;
        removeAll();
        add(new Spinner().center());
        if (plugin.getPluginInfoDTO() == null) {
            loadDetailsInBackground(plugin);
        } else {
            displayDetails(plugin);
        }
    }

    public void displayDetails(PluginDTO plugin) {
        renderForCurrentUi(plugin, () -> prepareViewContent(plugin));
    }

    public void refreshDetails(PluginDTO plugin, PluginInfo details) {
        renderForCurrentUi(plugin, () -> {
            plugin.setPluginInfoDTO(details);
            prepareViewContent(plugin);
        });
    }

    private void renderForCurrentUi(PluginDTO plugin, Runnable render) {
        getUI().ifPresent(ui -> {
            Runnable guardedRender = () -> {
                if (getUI().orElse(null) == ui && currentDisplayed == plugin) {
                    render.run();
                }
            };
            try {
                if (UI.getCurrent() == ui && ui.getSession() != null && ui.getSession().hasLock()) {
                    guardedRender.run();
                } else {
                    ui.access(guardedRender::run);
                }
            } catch (UIDetachedException ignored) {
                // The view was detached before the update could be scheduled.
            }
        });
    }

    @Override
    protected void onDetach(DetachEvent detachEvent) {
        PluginDetailsLoader.killProcess(this);
        currentDisplayed = null;
        showEmptyState("Select a plugin", "Choose a plugin from the list to view its details.");
        super.onDetach(detachEvent);
    }

    public void setBtnAndSynchronize(Button passedBtn) {
        this.passedBtn = passedBtn;
        cloneBtnSettings();
    }

    void synchronizeIfSelected(Button source) {
        if (passedBtn == source) {
            cloneBtnSettings();
        }
    }

    private void cloneBtnSettings() {
        if(this.btn!=null && passedBtn!=null) {
            this.btn.setText(passedBtn.getText());
            this.btn.setEnabled(passedBtn.isEnabled());
            // Preserve the action state independently of the selected list row.
            this.btn.removeThemeNames(btn.getThemeNames().toArray(new String[0]));
            this.btn.addThemeNames(passedBtn.getThemeNames().toArray(new String[0]));
        }
    }

    private void loadDetailsInBackground(PluginDTO plugin) {
        LoadPluginDetailEvent.fireEvent(plugin, repository, this);
    }

    void prepareViewContent(PluginDTO plugin) {
        removeAll();
        if (plugin.getPluginInfoDTO() == null) {
            showEmptyState("Plugin details unavailable", "The repository did not provide details for this plugin.");
            return;
        }

        if (passedBtn == null) {
            return;
        }
        this.btn = new Button(passedBtn.getText());
        btn.addClickListener(e -> passedBtn.click());
        btn.addClassName("app-center-install");
        cloneBtnSettings();

        Div topicContent = new Div();
        topicContent.addClassName("app-center-detail-header");
        Image icon = new Image(plugin.getIcon() == null ? "icons/noimage.png" : plugin.getIcon(), "");
        icon.addClassName("app-center-detail-icon");
        Div title = new Div(new Span(plugin.getName()), new Span(
                "v" + plugin.getPluginInfoDTO().version() + " · " + plugin.getAuthor()));
        title.addClassName("app-center-detail-title");
        topicContent.add(icon, title, btn);

        Span overviewContent = prepareOverview(plugin.getPluginInfoDTO().description());
        SpanUtils releaseNote = SpanUtils.ofClass("m-over");

        for (PluginRelease release : plugin.getPluginInfoDTO().releases()) {
            releaseNote.withComponents(new DivUtils().withComponents(new Div(release.version())));
            UlUtils ulList = new UlUtils();
            ulList.getStyle().set(Style.MARGIN_TOP.value(), "0");
            if(release.changes()!=null) {
                for (String info : release.changes()) {
                    ulList.withComponents(new LiUtils().withComponents(new Text(info)));
                }
            }
            releaseNote.add(ulList);
        }

        Scroller overviewScroll = new Scroller(overviewContent);
        overviewScroll.setSizeFull();
        Scroller releaseScroll = new Scroller(releaseNote);
        releaseScroll.setSizeFull();
        TabSheet tabs = new TabSheetUtils()
                .withTab("Overview", overviewScroll)
                .withTab("Release notes", releaseScroll);
        tabs.addClassName("app-center-detail-tabs");
        tabs.setSizeFull();
        add(topicContent, tabs);
    }

    private Span prepareOverview(String description) {
        Span overview = SpanUtils.ofClass("m-over");
        if (description == null) {
            return overview;
        }
        for (String s : description.split("\\n")) {

            String line = s.trim();
            if (line.isEmpty()) {
                continue;
            }

            if (line.startsWith("#")) {
                overview.add(DivUtils.ofClass("m-bold").withText(line.substring(1)));
            } else if (line.startsWith("-")) {
                overview.add(DivUtils.ofClass("m-point").withText(line.substring(1)));
            } else {
                Paragraph p = new Paragraph();
                p.setText(line);
                overview.add(p);
            }
        }
        return overview;
    }

}
