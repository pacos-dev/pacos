package org.pacos.core.component.credential.view;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.orderedlayout.FlexComponent;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.data.value.ValueChangeMode;
import java.util.Collections;
import java.util.List;

import org.pacos.base.component.icon.PacosIcon;
import org.pacos.base.component.setting.SettingPageLayout;
import org.pacos.base.credential.CredentialQuery;
import org.pacos.base.credential.CredentialReference;
import org.pacos.base.session.UserDTO;
import org.pacos.base.session.UserSession;
import org.pacos.base.utils.component.ButtonUtils;
import org.pacos.base.utils.component.InfoBox;
import org.pacos.base.utils.notification.NotificationUtils;
import org.pacos.base.window.config.impl.ConfirmationWindowConfig;
import org.pacos.base.window.config.impl.ModalWindowConfig;
import org.pacos.base.window.shortcut.ShortcutType;
import org.pacos.core.component.credential.service.CredentialAccessContext;
import org.pacos.core.component.credential.service.CredentialAdminDescriptor;
import org.pacos.core.component.credential.service.CredentialTypeDefinition;
import org.pacos.core.component.credential.service.CredentialVaultService;
import org.pacos.core.component.plugin.proxy.PluginProxy;
import org.pacos.core.component.security.service.RoleService;
import org.pacos.theme.PacosButtonVariant;
import org.pacos.theme.PacosColor;
import org.pacos.theme.PacosSvgIcon;

/**
 * Displays credentials visible to the current session and exposes only actions allowed by each descriptor.
 *
 * <p>Visibility and manageability are calculated by {@link CredentialVaultService}; this view does not replace
 * the service's authorization checks.</p>
 */
public class CredentialsTabLayout extends SettingPageLayout {

    private static final String SEARCH = "Search credentials";
    private static final String TYPE = "Credential type";
    private static final String NAME = "Name";
    private static final String DESCRIPTION = "Description";
    private static final String OWNER = "Owner ID";
    private static final String VISIBILITY = "Visibility";
    private static final String ACTIONS = "Actions";
    private static final String INFO = "Manage your credentials in one central place. Add, edit, and organize authentication details used by your applications "
            + "and integrations without having to configure them separately.";
    public static final String SEARCH_INDEX = "Credentials Name Credential type Owner ID Description Visibility Actions Create credential " + INFO;
    private static final String DELETE_CREDENTIAL = "Delete credential";

    private final transient CredentialVaultService credentialService;
    private final transient RoleService roleService;
    private final transient PluginProxy pluginProxy;
    private final CredentialAccessContext accessContext;
    private final UserSession userSession;
    private final long maxFileSizeBytes;
    private final List<CredentialTypeDefinition> credentialTypes;
    private final Grid<CredentialAdminDescriptor> grid = new Grid<>(CredentialAdminDescriptor.class, false);
    private final TextField searchField = new TextField();
    private final ComboBox<CredentialTypeDefinition> typeFilter = new ComboBox<>();
    private final HorizontalLayout toolbar = new HorizontalLayout();

    public CredentialsTabLayout(
            CredentialVaultService credentialService, RoleService roleService, PluginProxy pluginProxy,
            UserSession userSession, long maxFileSizeBytes) {
        this.credentialService = credentialService;
        this.roleService = roleService;
        this.pluginProxy = pluginProxy;
        this.userSession = userSession;
        this.maxFileSizeBytes = maxFileSizeBytes;
        this.credentialTypes = credentialService.getAvailableTypes();
        this.accessContext = CredentialAccessContext.forUser(userSession.getUserId());

        setSizeFull();
        add(new InfoBox(INFO));
        configureFilters();
        configureGrid();

        Button createButton = new Button("Create credential", event -> openEditor(null));
        createButton.addThemeVariants(ButtonVariant.PRIMARY);

        toolbar.add(searchField, typeFilter);
        if (userSession.getUserId() != UserDTO.GUEST_ID) {
            toolbar.add(createButton);
        }
        toolbar.setWidthFull();
        toolbar.setAlignItems(FlexComponent.Alignment.END);
        searchField.setWidth("24em");
        typeFilter.setWidth("18em");

        add(toolbar, grid);
        refresh();
    }

    private void configureFilters() {
        searchField.setPlaceholder(SEARCH);
        searchField.setClearButtonVisible(true);
        searchField.setValueChangeMode(ValueChangeMode.LAZY);
        searchField.addValueChangeListener(event -> refresh());

        typeFilter.setLabel(TYPE);
        typeFilter.setClearButtonVisible(true);
        typeFilter.setItems(credentialTypes);
        typeFilter.setItemLabelGenerator(CredentialTypeDefinition::label);
        typeFilter.addValueChangeListener(event -> refresh());
    }

    private void configureGrid() {
        grid.addColumn(CredentialAdminDescriptor::name).setHeader(NAME).setAutoWidth(true).setFlexGrow(1);
        grid.addColumn(descriptor -> credentialTypes.stream()
                .filter(type -> type.key().equals(descriptor.type()))
                .map(CredentialTypeDefinition::label)
                .findFirst()
                .orElse(descriptor.type())).setHeader(TYPE).setAutoWidth(true);
        grid.addColumn(CredentialAdminDescriptor::ownerUserId).setHeader(OWNER).setAutoWidth(true);
        grid.addColumn(CredentialAdminDescriptor::description).setHeader(DESCRIPTION).setFlexGrow(2);
        grid.addColumn(descriptor -> descriptor.visibility().name()).setHeader(VISIBILITY).setAutoWidth(true);
        grid.addComponentColumn(this::createActions).setHeader(ACTIONS).setAutoWidth(true);
        grid.setSizeFull();
    }

    HorizontalLayout createActions(CredentialAdminDescriptor descriptor) {
        HorizontalLayout actions = new HorizontalLayout();
        if (!descriptor.manageable()) {
            return actions;
        }
        actions.add(new ButtonUtils(PacosSvgIcon.SETTINGS.create(PacosColor.INFO), event -> openAccess(descriptor)).withThemes(PacosButtonVariant.GRID_ACTION.getVariantName()));
        actions.add(new ButtonUtils(PacosSvgIcon.EDIT.create(PacosColor.SECONDARY), event -> openEditor(descriptor)).withThemes(PacosButtonVariant.GRID_ACTION.getVariantName()));
        Button delete = new ButtonUtils(PacosSvgIcon.TRASH.create(PacosColor.ERROR),
                event -> confirmDelete(descriptor)).withThemes(PacosButtonVariant.GRID_ACTION.getVariantName(), PacosButtonVariant.DANGER.getVariantName())
                .withTooltip(DELETE_CREDENTIAL);
        delete.getElement().setAttribute("aria-label", DELETE_CREDENTIAL);
        actions.add(delete);
        return actions;
    }

    private void openEditor(CredentialAdminDescriptor descriptor) {
        try {
            CredentialEditorDialog editor = new CredentialEditorDialog(
                    credentialService, accessContext, descriptor,
                    descriptor == null || descriptor.manageable(), maxFileSizeBytes, this::refresh);
            ModalWindowConfig config = editor.toWindowConfig();
            config.getWindowState().withHeight(600);
            config.setIcon(PacosIcon.ADD_CREDENTIAL.getUrl());
            userSession.getUISystem().getWindowManager().showModalWindow(config);
        } catch (RuntimeException exception) {
            NotificationUtils.error(exception.getMessage());
        }
    }

    private void openAccess(CredentialAdminDescriptor descriptor) {
        try {
            CredentialAccessDialog accessDialog = new CredentialAccessDialog(
                    credentialService, roleService, pluginProxy, accessContext, descriptor);
            ModalWindowConfig config = accessDialog.toWindowConfig(descriptor.name());
            userSession.getUISystem().getWindowManager().showModalWindow(config);
        } catch (RuntimeException exception) {
            NotificationUtils.error(exception.getMessage());
        }
    }

    private void confirmDelete(CredentialAdminDescriptor descriptor) {
        try {
            ConfirmationWindowConfig config = createDeleteConfirmationConfig(descriptor);
            userSession.getUISystem().getWindowManager().showModalWindow(config);
        } catch (RuntimeException exception) {
            NotificationUtils.error(exception.getMessage());
        }
    }

    ConfirmationWindowConfig createDeleteConfirmationConfig(CredentialAdminDescriptor descriptor) {
        ConfirmationWindowConfig config = new ConfirmationWindowConfig(() -> {
            try {
                credentialService.delete(new CredentialReference(descriptor.id()), accessContext);
                refresh();
                return true;
            } catch (RuntimeException exception) {
                NotificationUtils.error(exception.getMessage());
                return false;
            }
        });
        config.setWarning(true);
        config.setTitle(DELETE_CREDENTIAL);
        config.setContent(new VerticalLayout(
                new Span("Delete credential '" + descriptor.name() + "'?"), new Span("This action cannot be undone.")));
        config.getWindowState()
                .withWidth(440)
                .withHeight(180)
                .setCancellable(true)
                .withWarningMode(true);
        config.getWindowState().withConfirmationBtnLabel("Delete");
        return config;
    }

    void refresh() {
        try {
            CredentialTypeDefinition selectedType = typeFilter.getValue();
            String type = selectedType == null ? null : selectedType.key();
            grid.setItems(credentialService.findAvailable(
                    new CredentialQuery(type, searchField.getValue()), accessContext));
        } catch (RuntimeException exception) {
            NotificationUtils.error(exception.getMessage());
            grid.setItems(Collections.emptyList());
        }
    }

    @Override
    public void onShortCutDetected(ShortcutType shortcutType) {
        // This settings view does not define keyboard shortcuts.
    }
}
