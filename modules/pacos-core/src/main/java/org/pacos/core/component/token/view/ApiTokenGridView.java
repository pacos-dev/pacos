package org.pacos.core.component.token.view;

import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.FlexComponent.Alignment;
import com.vaadin.flow.data.renderer.ComponentRenderer;

import org.pacos.base.event.UISystem;
import org.pacos.base.utils.component.ButtonUtils;
import org.pacos.base.utils.component.VerticalLayoutUtils;
import org.pacos.base.window.config.impl.ConfirmationWindowConfig;
import org.pacos.core.component.token.ApiPermissions;
import org.pacos.core.component.token.dto.ApiTokenDTO;
import org.pacos.core.component.token.service.ApiTokenService;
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

    @SuppressWarnings("java:S1948")
    private final ApiTokenService tokenService;

    public ApiTokenGridView(ApiTokenService tokenService) {
        this.tokenService = tokenService;
        setSizeFull();
        addColumn(ApiTokenDTO::name).setHeader(HEADER_NAME);
        addColumn(ApiTokenDTO::getHashToken).setHeader(HEADER_TOKEN);
        addColumn(ApiTokenDTO::status).setHeader(HEADER_STATUS);
        addColumn(ApiTokenDTO::getExpiredValue).setHeader(HEADER_EXPIRED);

        addColumn(new ComponentRenderer<>(this::buildActions))
                .setHeader(HEADER_ACTIONS)
                .setWidth("90px")
                .setFlexGrow(0);

        refresh();
    }

    private HorizontalLayout buildActions(ApiTokenDTO apiTokenDTO) {
        ButtonUtils revokeButton = new ButtonUtils();
        ButtonUtils deleteButton = new ButtonUtils();

        buildRevokeBtn(revokeButton, apiTokenDTO);
        buildDeleteBtn(deleteButton, apiTokenDTO);

        HorizontalLayout actions = new HorizontalLayout(
                revokeButton,
                deleteButton
        );

        actions.setPadding(false);
        actions.setSpacing(false);
        actions.setAlignItems(Alignment.CENTER);

        return actions;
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
        tokenService.removeToken(apiTokenDTO.name());
        refresh();
        return true;
    }

    boolean revokeTokenEvent(ApiTokenDTO apiTokenDTO) {
        tokenService.revokeToken(apiTokenDTO.name());
        refresh();
        return true;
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
                BTN_DELETE
        );
    }
}