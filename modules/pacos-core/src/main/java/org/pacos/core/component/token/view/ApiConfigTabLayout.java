package org.pacos.core.component.token.view;

import com.vaadin.flow.component.Text;
import com.vaadin.flow.component.html.Anchor;
import org.pacos.base.component.setting.SettingPageLayout;
import org.pacos.base.utils.component.InfoBox;
import org.pacos.base.utils.component.TabSheetUtils;
import org.pacos.base.window.shortcut.ShortcutType;
import org.pacos.base.window.DesktopWindow;
import org.pacos.core.component.token.service.ApiTokenPermissionService;
import org.pacos.core.component.token.service.ApiTokenService;

public class ApiConfigTabLayout extends SettingPageLayout {

    private static final String DETAILS = "Create new token";
    private static final String TOKEN_LIST = "API Tokens";
    private static final String INFO = """
            The token is used by the API provided by the current system configuration.
            Protected API operations require a valid token in the Authorization header and the corresponding permission.
            New tokens have no API permissions. Use Manage permissions in the token table to grant or revoke access.
            The API documentation is refreshed each time the configuration of running plugins is changed.
            API swagger documentation can be found here:
            """;

    private final ApiTokenGridView tokenListView;

    public ApiConfigTabLayout(ApiTokenService tokenService, ApiTokenPermissionService permissionService) {
        setSizeFull();
        configureInfoBox();

        tokenListView = new ApiTokenGridView(tokenService, permissionService);
        ApiTokenFormLayout tokenFormLayout = new ApiTokenFormLayout(tokenService, tokenListView);

        TabSheetUtils tabs = new TabSheetUtils()
                .withTab(TOKEN_LIST, tokenListView)
                .withTab(DETAILS, tokenFormLayout);
        tabs.getStyle().set("min-height", "0");
        add(tabs);
        setFlexGrow(1, tabs);
    }

    public static String getSearchIndex() {
        return String.join(" ", INFO, DETAILS, TOKEN_LIST, ApiTokenGridView.getSearchIndex(), ApiTokenFormLayout.getSearchIndex());
    }

    private void configureInfoBox() {
        Anchor anchor = new Anchor("/swagger-ui/index.html", "/swagger-ui/index.html");
        anchor.setRouterIgnore(true);
        anchor.setTarget("_blank");
        InfoBox infoBox = new InfoBox(new Text(
                INFO),
                anchor);

        add(infoBox);
        setFlexShrink(0, infoBox);
    }

    @Override
    public void setWindowOwner(DesktopWindow owner) {
        tokenListView.setWindowOwner(owner);
    }

    @Override
    public void onShortCutDetected(ShortcutType shortcutType) {
        //shortcut listener not implemented
    }
}
