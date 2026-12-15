package org.pacos.core.component.token.view;

import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.textfield.Autocomplete;
import com.vaadin.flow.component.textfield.TextField;
import org.pacos.base.api.AccessToken;
import org.pacos.base.utils.component.ButtonUtils;
import org.pacos.base.utils.notification.NotificationUtils;
import org.pacos.core.component.token.ApiPermissions;
import org.pacos.core.component.token.dto.ApiTokenForm;
import org.pacos.core.component.token.service.ApiTokenService;
import org.pacos.theme.PacosLayoutVariant;
import org.pacos.theme.PacosSvgIcon;

public class ApiTokenFormLayout extends HorizontalLayout {

    private static final String TOKEN = "Token";
    private static final String TOKEN_HELP = "Save this access token. You won't be able to view it again.";
    private static final String BTN_GENERATE = "Generate token";

    private final ApiTokenFormBinder formBinder;

    @SuppressWarnings("java:S1948")
    private final ApiTokenService tokenService;

    private final ApiTokenGridView tokenListView;
    private final TextField tokenField;

    public ApiTokenFormLayout(ApiTokenService tokenService,
                              ApiTokenGridView tokenListView) {
        this.tokenService = tokenService;
        this.tokenListView = tokenListView;
        this.formBinder = new ApiTokenFormBinder();

        addThemeName(PacosLayoutVariant.INLINE_FORM.getVariantName());
        setWidthFull();

        formBinder.getTokenName().setHelperText(null);
        formBinder.getTokenName().setPlaceholder("e.g. Jenkins");
        formBinder.getTokenName().setAutocomplete(Autocomplete.OFF);

        ButtonUtils generateButton =
                new ButtonUtils(BTN_GENERATE, e -> saveTokenEvent())
                        .withEnabledForPermission(ApiPermissions.GENERATE_TOKEN)
                        .asPrimary();

        generateButton.setIcon(PacosSvgIcon.KEY.create());

        this.tokenField = createTokenField();

        add(
                formBinder.getTokenName(),
                formBinder.getExpires(),
                formBinder.getNeverExpires(),
                generateButton,
                tokenField
        );
    }

    private TextField createTokenField() {
        TextField field = new TextField(TOKEN);
        field.setVisible(false);
        field.setWidthFull();
        field.setReadOnly(true);
        field.setHelperText(TOKEN_HELP);
        field.setAutocomplete(Autocomplete.OFF);
        field.getStyle().set("flex", "0 0 100%");
        return field;
    }

    void saveTokenEvent() {
        if (!formBinder.validate().hasErrors()) {
            try {
                ApiTokenForm tokenForm = formBinder.writeRecord();
                AccessToken accessToken = tokenService.createManagedToken(tokenForm);

                tokenField.setValue(accessToken.token());
                tokenField.setVisible(true);

                tokenListView.refresh();
            } catch (Exception e) {
                NotificationUtils.error(e.getMessage());
            }
        }
    }

    ApiTokenFormBinder getFormBinder() {
        return formBinder;
    }

    static String getSearchIndex() {
        return String.join(" ", TOKEN, TOKEN_HELP, BTN_GENERATE,
                ApiTokenFormBinder.getSearchIndex());
    }
}