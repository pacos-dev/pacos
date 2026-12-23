package org.pacos.core.component.plugin.view.tab;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.checkbox.Checkbox;
import com.vaadin.flow.component.contextmenu.MenuItem;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.H4;
import com.vaadin.flow.component.html.Image;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.menubar.MenuBar;
import com.vaadin.flow.component.orderedlayout.FlexComponent.Alignment;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.popover.Popover;
import com.vaadin.flow.component.popover.PopoverVariant;
import com.vaadin.flow.component.shared.Tooltip;
import com.vaadin.flow.data.renderer.ComponentRenderer;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.RejectedExecutionException;
import java.util.stream.Collectors;

import org.pacos.base.component.Spinner;
import org.pacos.base.event.UISystem;
import org.pacos.base.file.FileInfo;
import org.pacos.base.session.UserSession;
import org.pacos.base.utils.component.ButtonUtils;
import org.pacos.base.utils.component.CheckboxUtils;
import org.pacos.base.utils.component.ImageUtils;
import org.pacos.base.utils.notification.NotificationUtils;
import org.pacos.config.property.WorkingDir;
import org.pacos.config.repository.data.AppRepository;
import org.pacos.core.component.plugin.PluginPermissions;
import org.pacos.core.component.plugin.dto.PluginDTO;
import org.pacos.core.component.plugin.event.RemovePluginEvent;
import org.pacos.core.component.plugin.manager.PluginManager;
import org.pacos.core.component.plugin.manager.type.PluginStatusEnum;
import org.pacos.core.component.plugin.proxy.PluginProxy;
import org.pacos.core.component.repository.domain.PluginRepository;
import org.pacos.theme.PacosButtonVariant;
import org.pacos.theme.PacosColor;
import org.pacos.theme.PacosMenuBarVariant;
import org.pacos.theme.PacosMenuItemVariant;
import org.pacos.theme.PacosSvgIcon;

/**
 * Lists installed plugins and offers their lifecycle and recovery actions.
 * Rendering tolerates plugins removed concurrently with a grid refresh.
 * Mutating callbacks recheck current plugin state and permissions before execution.
 */
public class PluginManagementGrid extends Grid<PluginDTO> {

    private static final String DISPLAY = "display";
    private static final String MIN_WIDTH = "min-width";
    private static final String FONT_SIZE = "font-size";
    private static final String WAITING = "Waiting";

    @SuppressWarnings("java:S1948")
    private final PluginProxy pluginProxy;
    @SuppressWarnings("java:S1948")
    private final PluginManager pluginManager;
    private final Map<String, String> repositoryNames;

    public PluginManagementGrid(PluginProxy pluginProxy, PluginManager pluginManager) {
        super(PluginDTO.class, false);
        this.pluginManager = pluginManager;
        this.pluginProxy = pluginProxy;
        var repositoryService = pluginProxy.getPluginRepositoryService();
        this.repositoryNames = repositoryService == null ? Map.of() : repositoryService.findAll().stream()
                .collect(Collectors.toMap(PluginRepository::getUrl, PluginRepository::getName, (first, second) -> first));
        this.setSizeFull();
        addColumn(new ComponentRenderer<>(this::createPluginCell))
                .setHeader("Plugin").setWidth("180px").setFlexGrow(1);
        addColumn(new ComponentRenderer<>(plugin -> createCheckboxForAutoStartConfig(pluginProxy, plugin)))
                .setHeader("Auto start").setWidth("90px").setFlexGrow(0);
        addColumn(new ComponentRenderer<>(plugin ->
                createStatusCell(plugin, pluginProxy.getPluginState().getState(plugin))))
                .setHeader("Status").setWidth("130px").setFlexGrow(0);
        addColumn(new ComponentRenderer<>(this::createActionsCell))
                .setHeader("Actions").setWidth("140px").setFlexGrow(0).setFrozenToEnd(true);

        setItems(pluginProxy.getPluginState().getPlugins());
    }

    Component createPluginCell(PluginDTO plugin) {
        Span name = new Span(plugin.getName() == null || plugin.getName().isBlank()
                ? plugin.getArtifactName() : plugin.getName());
        Span version = new Span(plugin.getVersion());
        version.getStyle().set(FONT_SIZE, "0.85em").set("color", "var(--pacos-color-secondary)");
        name.getStyle().set("overflow-wrap", "anywhere");
        String url = plugin.getRepoUrl();
        String sourceName = resolveSourceName(url);
        Span source = new Span(VaadinIcon.GLOBE.create(), new Span(sourceName));
        source.getStyle().set(DISPLAY, "inline-flex").set("align-items", "center").set("gap", "4px")
                .set(MIN_WIDTH, "0").set("overflow", "hidden");
        source.addClassName("pacos-plugin-source");
        Tooltip.forComponent(source).withText(url == null ? "Manual installation" : url);
        source.getElement().getChild(0).getStyle().set("width", "12px").set("height", "12px");
        Div metadata = new Div(version, new Span("·"), source);
        metadata.getStyle().set(DISPLAY, "flex").set("align-items", "center").set("gap", "6px")
                .set(FONT_SIZE, "0.85em").set("color", "var(--pacos-color-secondary)");
        version.getStyle().remove(FONT_SIZE);
        Div description = new Div(name, metadata);
        description.getStyle().set(DISPLAY, "flex").set("flex-direction", "column").set(MIN_WIDTH, "0");
        Image image = getImage(plugin);
        image.getStyle().set("flex-shrink", "0");
        HorizontalLayout cell = new HorizontalLayout(image, description);
        cell.setPadding(false);
        cell.setAlignItems(Alignment.CENTER);
        return cell;
    }

    private String resolveSourceName(String url) {
        if (url == null) {
            return "Manual";
        }
        if (AppRepository.DEFAULT_PLUGIN_REPOSITORY_URL.equals(url)) {
            return "PacOS";
        }
        return repositoryNames.getOrDefault(url, "External");
    }

    Component createActionsCell(PluginDTO plugin) {
        PluginStatusEnum status = pluginProxy.getPluginState().getState(plugin);
        MenuBar menu = new MenuBar();
        menu.addThemeName(PacosMenuBarVariant.COMPACT.getVariantName());
        menu.setWidthFull();
        menu.getStyle().set(MIN_WIDTH, "max-content");
        MenuItem root = menu.addItem("Actions");
        if (status == null) {
            root.setEnabled(false);
            return menu;
        }
        var submenu = root.getSubMenu();
        MenuItem lifecycle = submenu.addItem(
                actionLabel(status.canStop() ? PacosSvgIcon.POWER_OFF.create() : PacosSvgIcon.PLAY_CIRCLE.create(), getButtonText(status)),
                event -> executeLifecycleAction(plugin, event.getSource()));
        lifecycle.setEnabled(status.canProcess()
                && UserSession.getCurrent().hasPermission(PluginPermissions.LIFECYCLE_PLUGIN));
        submenu.addItem(actionLabel(PacosSvgIcon.FILE_TEXT.create(PacosColor.INFO), "View logs"),
                event -> {
                    if (pluginProxy.getPluginState().getState(plugin) != null) {
                        openLogs(plugin);
                    }
                });
        MenuItem uninstall = submenu.addItem(
                actionLabel(PacosSvgIcon.TRASH.create(PacosColor.ERROR), "Uninstall plugin"),
                event -> {
                    if (pluginProxy.getPluginState().getState(plugin) != null
                            && UserSession.getCurrent().hasPermission(PluginPermissions.REMOVE_PLUGIN)) {
                        uninstallPlugin(plugin);
                    }
                });
        uninstall.getElement().getThemeList().add(PacosMenuItemVariant.DESTRUCTIVE.getVariantName());
        uninstall.setEnabled(UserSession.getCurrent().hasPermission(PluginPermissions.REMOVE_PLUGIN));
        return menu;
    }

    private void executeLifecycleAction(PluginDTO plugin, MenuItem action) {
        PluginStatusEnum current = pluginProxy.getPluginState().getState(plugin);
        if (current == null || !current.canProcess()
                || !UserSession.getCurrent().hasPermission(PluginPermissions.LIFECYCLE_PLUGIN)) {
            return;
        }
        action.setEnabled(false);
        try {
            if (current.canRun()) {
                pluginManager.startPlugin(plugin);
            } else {
                pluginManager.stopPlugin(plugin);
            }
        } catch (RejectedExecutionException rejected) {
            action.setEnabled(true);
            NotificationUtils.error("Plugin lifecycle queue is busy. Try again.");
        }
    }

    private static Span actionLabel(Component icon, String text) {
        Span label = new Span(icon, new Span(text));
        label.getElement().getThemeList().add(PacosMenuItemVariant.ACTION.getVariantName());
        return label;
    }

    static Checkbox createCheckboxForAutoStartConfig(PluginProxy pluginProxy, PluginDTO plugin) {
        Checkbox cb = new CheckboxUtils().withEnabledForPermission(PluginPermissions.CONFIGURE_AUTORUN);
        cb.setValue(!plugin.isDisabled());
        cb.setEnabled(cb.isEnabled() && pluginProxy.getPluginState().getState(plugin) != null);
        cb.addValueChangeListener(e -> updatePluginAutoStart(pluginProxy, plugin, e.getValue()));
        return cb;
    }

    private static void updatePluginAutoStart(PluginProxy pluginProxy, PluginDTO plugin, boolean value) {
        if (pluginProxy.getPluginState().getState(plugin) == null
                || !UserSession.getCurrent().hasPermission(PluginPermissions.CONFIGURE_AUTORUN)) {
            return;
        }
        if (value) {
            pluginProxy.getPluginService().enablePlugin(plugin);
        } else {
            pluginProxy.getPluginService().disablePlugin(plugin);
        }
        NotificationUtils.success("Updated");
    }

    protected Image getImage(PluginDTO plugin) {
        Image image;
        if (plugin.getIconAbsolutePath().toFile().exists()) {
            image = ImageUtils.fromLocation(plugin.getIconAbsolutePath(), plugin.getArtifactName());
        } else {
            image = new Image();
        }
        image.setWidth("32px");
        image.setHeight("32px");
        return image;
    }

    protected static Component getStatusIcon(PluginStatusEnum state) {
        return switch (state) {
            case null -> new Span();
            case ON -> PacosSvgIcon.PLAY_CIRCLE.create(PacosColor.SUCCESS, "Plugin is running");
            case OFF -> PacosSvgIcon.STOP.create(PacosColor.ERROR, "Plugin is disabled");
            case ERROR -> PacosSvgIcon.ERROR.create(PacosColor.ERROR, "An error occurred while starting the plugin");
            case FILE_MISSING -> PacosSvgIcon.WARNING.create(PacosColor.ERROR, "Plugin file missing");
            case STOP_FAILED -> PacosSvgIcon.WARNING.create(PacosColor.ERROR,
                    "Plugin shutdown failed. Resources retained. Retry stop; see server logs for details.");
            default -> new Spinner();
        };
    }

    static Component createStatusCell(PluginDTO plugin, PluginStatusEnum status) {
        if (status != PluginStatusEnum.FILE_MISSING) {
            Component statusIcon = getStatusIcon(status);
            statusIcon.getStyle().set("margin-left", "5px");
            return statusIcon;
        }

        Button detail = new Button("File missing", PacosSvgIcon.WARNING.create(PacosColor.WARNING));
        detail.addThemeName(PacosButtonVariant.GRID_BUTTON.getVariantName());
        Popover recovery = new Popover();
        recovery.setAriaLabel("Missing plugin file and recovery options");
        recovery.addThemeVariants(PopoverVariant.ARROW);
        recovery.setWidth("min(24rem, calc(100vw - 2rem))");
        recovery.setOpenOnHover(true);
        recovery.setOpenOnFocus(true);
        recovery.setOpenOnClick(true);
        recovery.setTarget(detail);
        String pluginName = plugin.getName() == null || plugin.getName().isBlank()
                ? plugin.getArtifactName() : plugin.getName();
        recovery.add(new H4(pluginName + " " + plugin.getVersion()),
                new Paragraph("The installed file " + plugin.toArtifact().getJarFileName() + " is missing."),
                new Paragraph("Restore the original JAR in the PacOS plugin library, then select Retry start."),
                new Paragraph("To reinstall the same version, use Uninstall first. Then upload the JAR in Plugin Management "
                        + "or install it from App Center if it is listed there. Uninstall keeps the plugin data."));
        return new Div(detail, recovery);
    }

    Button createStartStopButtonForPlugin(PluginDTO plugin, PluginStatusEnum status) {
        ButtonUtils button =
                new ButtonUtils(getButtonText(status));
        button.setWidth("108px");
        button.setTooltipText(getButtonText(status));
        button.setAriaLabel(getButtonText(status));
        button.addClickListener(e -> startOrStopBtnEvent(plugin, button));
        button.withEnabledForPermission(PluginPermissions.LIFECYCLE_PLUGIN);
        button.setEnabled(status != null && status.canProcess() && button.isEnabled());
        button.withThemes(PacosButtonVariant.GRID_BUTTON.getVariantName());
        return button;
    }

    void startOrStopBtnEvent(PluginDTO plugin, ButtonUtils button) {
        PluginStatusEnum current = pluginProxy.getPluginState().getState(plugin);
        if (current == null || !current.canProcess()
                || !UserSession.getCurrent().hasPermission(PluginPermissions.LIFECYCLE_PLUGIN)) {
            button.setEnabled(false);
            return;
        }
        if (current.canRun()) {
            button.setEnabled(false);
            button.setText(WAITING);
            button.setTooltipText(WAITING);
            button.setAriaLabel(WAITING);
            pluginManager.startPlugin(plugin);
        } else {
            button.setEnabled(false);
            button.setText(WAITING);
            button.setTooltipText(WAITING);
            button.setAriaLabel(WAITING);
            pluginManager.stopPlugin(plugin);
        }
    }

    private void uninstallPlugin(PluginDTO plugin) {
        RemovePluginEvent.fireEvent(pluginProxy, plugin,
                () -> getUI().ifPresent(ui -> ui.access(() -> {
                    setItems(pluginProxy.getPluginState().getPlugins());
                    NotificationUtils.success("Uninstalled");
                    ui.push();
                })));
    }

    private void openLogs(PluginDTO plugin) {
        Path logPath = WorkingDir.getModulePath(plugin.getArtifactName()).resolve("log")
                .resolve("plugin_initialization.log");
        if (logPath.toFile().exists()) {
            UISystem.getCurrent().getApplicationManager().open(FileInfo.of(logPath));
        } else {
            NotificationUtils.info("Log file from plugin initialization not found");
        }
    }

    protected static String getButtonText(PluginStatusEnum state) {
        return switch (state) {
            case null -> "Unavailable";
            case ON -> "Turn off";
            case OFF -> "Turn on";
            case ERROR -> "Error. Try again";
            case FILE_MISSING -> "Retry start";
            case SHUTDOWN -> "Stopping";
            case STOP_FAILED -> "Retry stop";
            case INITIALIZATION -> "Initializing";
        };
    }

    void refreshPluginRow(PluginDTO pluginDTO) {
        var catalog = pluginProxy.getPluginState().getPlugins();
        var rows = getListDataView();
        if (rows.getItemCount() != catalog.size() || !rows.getItems().allMatch(catalog::contains)) {
            setItems(catalog);
        } else if (getDataCommunicator().isItemActive(pluginDTO)) {
            getDataProvider().refreshItem(pluginDTO);
        }
    }
}
