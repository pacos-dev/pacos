package org.pacos.core.component.token.view;

import java.time.LocalDate;

import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.FlexComponent.Alignment;
import com.vaadin.flow.data.renderer.ComponentRenderer;

import org.pacos.base.event.UISystem;
import org.pacos.base.utils.component.ButtonUtils;
import org.pacos.base.utils.component.VerticalLayoutUtils;
import org.pacos.base.utils.notification.NotificationUtils;
import org.pacos.base.exception.PacosException;
import org.pacos.base.window.DesktopWindow;
import org.pacos.base.window.config.impl.ModalWindowConfig;
import org.pacos.base.window.config.impl.ConfirmationWindowConfig;
import org.pacos.core.component.token.ApiPermissions;
import org.pacos.core.component.token.dto.ApiTokenDTO;
import org.pacos.core.component.token.service.ApiTokenService;
import org.pacos.core.component.token.service.ApiTokenPermissionService;
import org.pacos.theme.PacosButtonVariant;
import org.pacos.theme.PacosColor;
import org.pacos.theme.PacosSvgIcon;

public class ApiTokenGridView extends Grid<ApiTokenDTO> {

    private static final String HEADER_NAME = "Name";
    private static final String HEADER_TOKEN = "Token";
    private static final String HEADER_STATUS = "Status";
    private static final String HEADER_EXPIRED = "Expires";
    private static final String HEADER_ACTIONS = "Actions";
    private static final String BTN_REVOKE = "Revoke";
    private static final String BTN_DELETE = "Delete";
    private static final String BTN_PERMISSIONS = "Manage permissions";

    @SuppressWarnings("java:S1948")
    private final ApiTokenService tokenService;

    private final transient ApiTokenPermissionService permissionService;
    private DesktopWindow windowOwner;

    public ApiTokenGridView(ApiTokenService tokenService, ApiTokenPermissionService permissionService) {
        this.tokenService = tokenService;
        this.permissionService = permissionService;
        setSizeFull();
        addColumn(ApiTokenDTO::name).setHeader(HEADER_NAME);
        addColumn(ApiTokenDTO::getHashToken).setHeader(HEADER_TOKEN);
        addColumn(ApiTokenDTO::status).setHeader(HEADER_STATUS);
        addColumn(ApiTokenDTO::getExpiredValue).setHeader(HEADER_EXPIRED);

        addColumn(new ComponentRenderer<>(this::buildActions))
                .setHeader(HEADER_ACTIONS)
                .setWidth("125px")
                .setFlexGrow(0);

        refresh();
    }

    private HorizontalLayout buildActions(ApiTokenDTO apiTokenDTO) {
        ButtonUtils permissionsButton = new ButtonUtils();
        ButtonUtils revokeButton = new ButtonUtils();
        ButtonUtils deleteButton = new ButtonUtils();

        buildPermissionsBtn(permissionsButton, apiTokenDTO);
        buildRevokeBtn(revokeButton, apiTokenDTO);
        buildDeleteBtn(deleteButton, apiTokenDTO);

        HorizontalLayout actions = new HorizontalLayout(
                permissionsButton,
                revokeButton,
                deleteButton
        );

        actions.setPadding(false);
        actions.setSpacing(false);
        actions.setAlignItems(Alignment.CENTER);

        return actions;
    }

    void setWindowOwner(DesktopWindow windowOwner) {
        this.windowOwner = windowOwner;
    }

    void buildPermissionsBtn(ButtonUtils button, ApiTokenDTO token) {
        button.setIcon(PacosSvgIcon.SHIELD.create());
        button.setTooltipText(BTN_PERMISSIONS);
        button.setAriaLabel(BTN_PERMISSIONS);
        button.addThemeName(PacosButtonVariant.GRID_ACTION.getVariantName());
        button.withEnabledForPermission(ApiPermissions.GENERATE_TOKEN);
        button.setEnabled(button.isEnabled() && token.status().isActive()
                && (token.expiredOn() == null || token.expiredOn().isAfter(LocalDate.now())));
        button.addClickListener(event -> openPermissions(token.name()));
    }

    private void openPermissions(String tokenName) {
        try {
            var dialog = new ApiTokenPermissionDialog(permissionService, tokenName, this::refresh);
            ModalWindowConfig config = dialog.toWindowConfig();
            DesktopWindow window = windowOwner != null
                    ? windowOwner.addWindow(config)
                    : UISystem.getCurrent().getWindowManager().showModalWindow(config);
            dialog.bindWindow(window);
        } catch (PacosException exception) {
            NotificationUtils.error(exception.getMessage());
        }
    }

    void buildDeleteBtn(ButtonUtils btn, ApiTokenDTO apiTokenDTO) {
        btn.setIcon(PacosSvgIcon.TRASH.create(PacosColor.ERROR));
        btn.setTooltipText(BTN_DELETE);
        btn.setAriaLabel(BTN_DELETE);

        btn.addThemeNames(
                PacosButtonVariant.GRID_ACTION.getVariantName(),
                PacosButtonVariant.DANGER.getVariantName()
        );

        btn.withEnabledForPermission(ApiPermissions.REMOVE_TOKEN);

        btn.addClickListener(event -> {
            final ConfirmationWindowConfig config =
                    new ConfirmationWindowConfig(
                            () -> removeTokenEvent(apiTokenDTO)
                    );

            config.setTitle("Remove token " + apiTokenDTO.name());
            config.getWindowState().withClosable(false);
            config.setWarning(true);
            config.getWindowState().withHeight(180);
            config.getWindowState().withConfirmationBtnLabel("Yes, remove");
            config.getWindowState().withWarningMode(true);
            config.setContent(VerticalLayoutUtils.defaults(
                    new Span("This token will be removed.")
            ));

            UISystem.getCurrent()
                    .getWindowManager()
                    .showModalWindow(config);
        });
    }

    void buildRevokeBtn(ButtonUtils btn, ApiTokenDTO apiTokenDTO) {
        btn.setIcon(PacosSvgIcon.ARROW_CIRCLE_LEFT.create(PacosColor.WARNING));
        btn.setTooltipText(BTN_REVOKE);
        btn.setAriaLabel(BTN_REVOKE);

        btn.addThemeName(
                PacosButtonVariant.GRID_ACTION.getVariantName()
        );

        btn.withEnabledForPermission(ApiPermissions.REVOKE_TOKEN);
        btn.setEnabled(btn.isEnabled() && apiTokenDTO.status().isActive());

        btn.addClickListener(event -> {
            final ConfirmationWindowConfig config =
                    new ConfirmationWindowConfig(
                            () -> revokeTokenEvent(apiTokenDTO)
                    );

            config.setTitle("Revoke token " + apiTokenDTO.name());
            config.getWindowState().withClosable(false);
            config.setWarning(true);
            config.getWindowState().withHeight(180);
            config.getWindowState().withConfirmationBtnLabel("Yes, revoke");
            config.setContent(VerticalLayoutUtils.defaults(
                    new Span("Are you sure? This operation can't be undone.")
            ));

            UISystem.getCurrent()
                    .getWindowManager()
                    .showModalWindow(config);
        });
    }

    boolean removeTokenEvent(ApiTokenDTO apiTokenDTO) {
        try {
            tokenService.removeManagedToken(apiTokenDTO.name());
            refresh();
            return true;
        } catch (PacosException exception) {
            NotificationUtils.error(exception.getMessage());
            return false;
        }
    }

    boolean revokeTokenEvent(ApiTokenDTO apiTokenDTO) {
        try {
            tokenService.revokeManagedToken(apiTokenDTO.name());
            refresh();
            return true;
        } catch (PacosException exception) {
            NotificationUtils.error(exception.getMessage());
            return false;
        }
    }

    public void refresh() {
        setItems(tokenService.findAll());
    }

    static String getSearchIndex() {
        return String.join(
                " ",
                HEADER_NAME,
                HEADER_STATUS,
                HEADER_TOKEN,
                HEADER_EXPIRED,
                HEADER_ACTIONS,
                BTN_REVOKE,
                BTN_DELETE,
                BTN_PERMISSIONS
        );
    }
}