package org.pacos.core.component.plugin.view.window.tab;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.formlayout.FormLayout;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.textfield.TextField;
import java.util.List;

import org.pacos.base.event.UISystem;
import org.pacos.base.session.UserSession;
import org.pacos.base.utils.notification.NotificationUtils;
import org.pacos.base.window.config.impl.ConfirmationWindowConfig;
import org.pacos.config.repository.data.AppRepository;
import org.pacos.core.component.plugin.PluginPermissions;
import org.pacos.core.component.plugin.event.RefreshAvailablePluginEvent;
import org.pacos.core.component.plugin.proxy.PluginProxy;
import org.pacos.core.component.plugin.view.plugin.PluginListView;
import org.pacos.core.component.repository.domain.PluginRepository;
import org.pacos.core.component.repository.service.PluginRepositoryService;
import org.pacos.core.component.repository.service.RepositoryFieldException;
import org.pacos.theme.PacosButtonVariant;
import org.pacos.theme.PacosSvgIcon;

public class MarketplaceView extends VerticalLayout {

    private static final String REMOVE_REPOSITORY = "Remove repository";

    private static final String ADD_REPOSITORY = "Add repository";
    public static final String ARIA_LABEL = "aria-label";
    public static final String REFRESH_PLUGINS = "Refresh plugins";

    private final transient PluginProxy pluginProxy;
    private final transient PluginRepositoryService repositoryService;
    private final ComboBox<PluginRepository> repositorySelector = new ComboBox<>();
    private final Button refreshRepositoryButton = new Button();
    private final Button addRepositoryButton = new Button(ADD_REPOSITORY);
    private final Button removeRepositoryButton = new Button(REMOVE_REPOSITORY);
    private PluginListView pluginListView;
    private Long activeRepositoryId;

    public MarketplaceView(PluginProxy pluginProxy) {
        addRepositoryButton.addThemeName(PacosButtonVariant.NEUTRAL.getVariantName());
        removeRepositoryButton.addThemeName(PacosButtonVariant.DANGER.getVariantName());
        removeRepositoryButton.addClassName("app-center-remove-repository");
        refreshRepositoryButton.addClassName("app-center-refresh-repository");
        this.pluginProxy = pluginProxy;
        this.repositoryService = pluginProxy.getPluginRepositoryService();
        addClassName("app-center");
        setSizeFull();
        setPadding(false);
        setSpacing(false);

        repositorySelector.setItemLabelGenerator(PluginRepository::getName);
        repositorySelector.setAriaLabel("Plugin repository");
        refreshRepositoryButton.setIcon(PacosSvgIcon.REFRESH.create());
        refreshRepositoryButton.setTooltipText(REFRESH_PLUGINS);
        refreshRepositoryButton.getElement().setAttribute(ARIA_LABEL, REFRESH_PLUGINS);
        refreshRepositoryButton.addClickListener(event -> showRepository(repositorySelector.getValue()));
        addRepositoryButton.setIcon(PacosSvgIcon.PLUS.create());
        addRepositoryButton.setText("");
        addRepositoryButton.setTooltipText(ADD_REPOSITORY);
        addRepositoryButton.getElement().setAttribute(ARIA_LABEL, ADD_REPOSITORY);
        removeRepositoryButton.setIcon(PacosSvgIcon.TRASH.create());
        removeRepositoryButton.setText("");
        removeRepositoryButton.setTooltipText(REMOVE_REPOSITORY);
        removeRepositoryButton.getElement().setAttribute(ARIA_LABEL, REMOVE_REPOSITORY);
        repositorySelector.setWidthFull();
        addRepositoryButton.addClickListener(event -> openAddRepositoryDialog());
        removeRepositoryButton.addClickListener(event -> removeSelectedRepository());

        HorizontalLayout repositoryLabel = new HorizontalLayout(PacosSvgIcon.PACKAGE.create(), new Span("Repository"));
        repositoryLabel.addClassName("app-center-repository-label");
        repositoryLabel.setAlignItems(Alignment.CENTER);
        repositoryLabel.setSpacing(false);
        HorizontalLayout toolbar = new HorizontalLayout(repositoryLabel, repositorySelector, refreshRepositoryButton, addRepositoryButton, removeRepositoryButton);
        toolbar.setWidthFull();
        toolbar.setAlignItems(Alignment.CENTER);
        toolbar.setFlexGrow(1, repositorySelector);
        toolbar.addClassName("app-center-toolbar");
        add(toolbar);

        boolean canManageRepositories = hasInstallPermission();
        repositorySelector.setEnabled(canManageRepositories);
        addRepositoryButton.setEnabled(canManageRepositories);

        initializeRepositories();
        repositorySelector.addValueChangeListener(event -> onRepositorySelected(event.getValue()));
    }

    private void initializeRepositories() {
        List<PluginRepository> repositories = repositoryService.findAll();
        PluginRepository selected = repositoryService.getSelectedRepository();
        repositorySelector.setItems(repositories);
        repositorySelector.setValue(selected);
        showRepository(selected);
    }

    private void onRepositorySelected(PluginRepository selected) {
        if (selected == null || selected.getId() == null
                || selected.getId().equals(activeRepositoryId)) {
            return;
        }
        if (!requireRepositoryManagementPermission()) {
            repositorySelector.setValue(repositoryService.getSelectedRepository());
            return;
        }
        try {
            repositoryService.selectRepository(selected.getId());
            showRepository(selected);
        } catch (RuntimeException exception) {
            NotificationUtils.error(exception.getMessage());
            repositorySelector.setValue(repositoryService.getSelectedRepository());
        }
    }

    private void showRepository(PluginRepository selected) {
        activeRepositoryId = selected.getId();
        repositorySelector.setTooltipText(selected.getUrl());
        removeRepositoryButton.setEnabled(hasInstallPermission()
                && repositoryService.findAll().size() > 1);
        AppRepository repository = repositoryService.toAppRepository(selected);
        if (pluginListView != null) {
            remove(pluginListView);
        }
        pluginListView = new PluginListView(pluginProxy, repository);
        PluginListView loadingView = pluginListView;
        refreshRepositoryButton.setEnabled(false);
        refreshRepositoryButton.addClassName("app-center-refresh-loading");
        loadingView.setOnLoaded(() -> {
            if (pluginListView == loadingView) {
                refreshRepositoryButton.setEnabled(true);
                refreshRepositoryButton.removeClassName("app-center-refresh-loading");
            }
        });
        add(pluginListView);
        setFlexGrow(1, pluginListView);
        RefreshAvailablePluginEvent.fireEvent(repository, this, pluginListView);
    }

    private void openAddRepositoryDialog() {
        if (!requireRepositoryManagementPermission()) {
            return;
        }

        Dialog dialog = new Dialog();
        dialog.setHeaderTitle("Add plugin repository");
        dialog.setWidth("450px");
        TextField nameField = new TextField("Repository name");
        nameField.setRequiredIndicatorVisible(true);
        nameField.addValueChangeListener(event -> nameField.setInvalid(false));
        nameField.setMaxLength(120);
        nameField.setWidthFull();

        TextField urlField = new TextField("Maven repository URL");
        urlField.setRequiredIndicatorVisible(true);
        urlField.addValueChangeListener(event -> urlField.setInvalid(false));
        urlField.setPlaceholder("https://repo.example.com/repository/plugins");
        urlField.setWidthFull();

        Button saveButton = new Button("Add", event -> {
            if (!validateRepositoryFields(nameField, urlField)) {
                return;
            }
            try {
                PluginRepository repository = repositoryService.addRepository(
                        nameField.getValue(), urlField.getValue());
                dialog.close();
                repositorySelector.setItems(repositoryService.findAll());
                activeRepositoryId = null;
                repositorySelector.setValue(repository);
            } catch (RepositoryFieldException exception) {
                showRepositoryFieldError(nameField, urlField, exception);
            } catch (RuntimeException exception) {
                NotificationUtils.error(exception.getMessage());
            }
        });
        Button cancelButton = new Button("Cancel", event -> dialog.close());
        saveButton.addThemeVariants(ButtonVariant.PRIMARY);
        cancelButton.addThemeName(PacosButtonVariant.NEUTRAL.getVariantName());
        FormLayout form = new FormLayout(nameField, urlField);
        form.setResponsiveSteps(new FormLayout.ResponsiveStep("0", 1));
        dialog.add(form);
        dialog.getFooter().add(cancelButton, saveButton);
        dialog.open();
    }

    static boolean validateRepositoryFields(TextField name, TextField url) {
        name.setInvalid(false);
        url.setInvalid(false);
        if (name.getValue().isBlank()) {
            showFieldError(name, "Repository name is required");
        }
        if (url.getValue().isBlank()) {
            showFieldError(url, "Repository URL is required");
        }
        return !name.isInvalid() && !url.isInvalid();
    }

    static void showRepositoryFieldError(TextField name, TextField url, RepositoryFieldException exception) {
        TextField field = exception.getField() == RepositoryFieldException.Field.NAME ? name : url;
        showFieldError(field, exception.getMessage());
    }

    private static void showFieldError(TextField field, String message) {
        field.setErrorMessage(message);
        field.setInvalid(true);
    }

    private void removeSelectedRepository() {
        if (!requireRepositoryManagementPermission()) {
            return;
        }
        PluginRepository selected = repositorySelector.getValue();
        if (selected == null || selected.getId() == null) {
            return;
        }
        ConfirmationWindowConfig confirmation = new ConfirmationWindowConfig(() -> deleteRepository(selected.getId()));
        confirmation.setTitle("Remove plugin repository");
        confirmation.getWindowState().withConfirmationBtnLabel("Remove");
        confirmation.setWarning(true);
        confirmation.getWindowState().withHeight(200);
        confirmation.getWindowState().withWarningMode(true);
        confirmation.getContent().add(new Span("Remove repository \"" + selected.getName() + "\"?"),
                new Span("Installed plugins will not be removed."));
        UISystem.getCurrent().getWindowManager().showModalWindow(confirmation);
    }

    private boolean deleteRepository(Long repositoryId) {
        if (!requireRepositoryManagementPermission()) {
            return false;
        }
        try {
            repositoryService.deleteRepository(repositoryId);
            PluginRepository newSelected = repositoryService.getSelectedRepository();
            repositorySelector.setItems(repositoryService.findAll());
            activeRepositoryId = null;
            repositorySelector.setValue(newSelected);
            return true;
        } catch (RuntimeException exception) {
            NotificationUtils.error(exception.getMessage());
            return false;
        }
    }

    private static boolean hasInstallPermission() {
        UserSession session = UserSession.getCurrent();
        return session != null && session.hasPermission(PluginPermissions.INSTALL_PLUGIN);
    }

    private static boolean requireRepositoryManagementPermission() {
        if (hasInstallPermission()) {
            return true;
        }
        NotificationUtils.info("You don't have permission to manage plugin repositories");
        return false;
    }
}
