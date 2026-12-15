package org.pacos.e2e;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.assertions.LocatorAssertions;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.WaitForSelectorState;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.parallel.Isolated;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

@Isolated("Browser acceptance against a dedicated deployed plugin fixture")
@EnabledIfSystemProperty(named = "pacos.e2e.browser", matches = "true")
@EnabledIfSystemProperty(named = "pacos.e2e.deployed.plugin.url", matches = "https?://.+")
class DeployedPluginLifecycleE2ETest {

    private static final long UI_TIMEOUT = Long.getLong("pacos.e2e.uiTimeoutMillis", 60_000L);
    private static final long PLUGIN_TIMEOUT = Long.getLong("pacos.e2e.pluginTimeoutMillis", 120_000L);
    private static final String BASE_URL = System.getProperty("pacos.e2e.deployed.plugin.url", "")
            .replaceAll("/+$", "");
    private static final String CATALOG_NAME = "Glogg - log reader";
    private static final String APPLICATION = "G-Logger";

    @Test
    void whenCatalogPluginIsInstalledStoppedStartedAndRemovedThenLauncherReflectsRuntimeState() {
        try (Playwright playwright = Playwright.create();
             Browser browser = playwright.chromium().launch(new BrowserType.LaunchOptions()
                     .setHeadless(!Boolean.getBoolean("pacos.e2e.headed")));
             BrowserContext context = browser.newContext()) {
            Page page = context.newPage();
            page.setDefaultTimeout(UI_TIMEOUT);
            page.navigate(BASE_URL + "/desktop");
            page.waitForURL("**/desktop");

            openApplication(page, "App center");
            Locator row = page.locator(".m-info").filter(new Locator.FilterOptions().setHasText(CATALOG_NAME));
            assertThat(row).containsText("3.1 · PacOS");
            assertThat(row.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions()
                    .setName("Install").setExact(true))).isEnabled();
            row.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Install").setExact(true)).click();
            assertThat(row.getByText("Installed", new Locator.GetByTextOptions().setExact(true)))
                    .isVisible(new LocatorAssertions.IsVisibleOptions().setTimeout(PLUGIN_TIMEOUT));
            closeWindow(page);
            verifyPluginWindow(page);

            openManagement(page);
            lifecycle(page, "Turn off", "Plugin is disabled");
            closeWindow(page);
            assertLauncherState(page, false);

            openManagement(page);
            lifecycle(page, "Turn on", "Plugin is running");
            closeWindow(page);
            verifyPluginWindow(page);

            openManagement(page);
            openActions(page);
            exactText(page, "Uninstall plugin").click();
            assertThat(page.locator("body")).containsText("The plugin will be disabled and removed (only the library)");
            button(page, "Ok").click();
            assertThat(exactText(page, CATALOG_NAME)).hasCount(0,
                    new LocatorAssertions.HasCountOptions().setTimeout(PLUGIN_TIMEOUT));
            closeWindow(page);
            assertLauncherState(page, false);
        }
    }

    private static void verifyPluginWindow(Page page) {
        openApplication(page, APPLICATION);
        assertThat(exactText(page, "No log files open")).isVisible();
        closeWindow(page);
    }

    private static void openManagement(Page page) {
        openApplication(page, "Settings");
        exactText(page, "Plugin management").click();
        assertThat(exactText(page, CATALOG_NAME)).isVisible();
        assertThat(page.locator("vaadin-menu-bar-item").filter(new Locator.FilterOptions()
                .setHasText("Actions"))).hasCount(1);
    }

    private static void lifecycle(Page page, String action, String status) {
        openActions(page);
        exactText(page, action).click();
        assertThat(page.locator("vaadin-grid-cell-content:visible").filter(new Locator.FilterOptions()
                .setHasText(status))).isVisible(new LocatorAssertions.IsVisibleOptions().setTimeout(PLUGIN_TIMEOUT));
    }

    private static void openActions(Page page) {
        page.locator("vaadin-menu-bar-item").filter(new Locator.FilterOptions().setHasText("Actions")).click();
    }

    private static void assertLauncherState(Page page, boolean available) {
        button(page, "Applications").click();
        assertThat(application(page, "Variables")).isVisible();
        assertThat(application(page, APPLICATION)).hasCount(available ? 1 : 0);
        button(page, "Applications").click();
        application(page, "Variables").waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.HIDDEN));
    }

    private static void openApplication(Page page, String name) {
        button(page, "Applications").click();
        application(page, name).click();
        button(page, "Close window").waitFor();
    }

    private static Locator application(Page page, String name) {
        return page.locator(".applications-modal span.title")
                .filter(new Locator.FilterOptions().setHasText(name));
    }

    private static void closeWindow(Page page) {
        Locator close = button(page, "Close window");
        close.click();
        close.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.HIDDEN));
    }

    private static Locator button(Page page, String name) {
        return page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName(name).setExact(true))
                .filter(new Locator.FilterOptions().setVisible(true));
    }

    private static Locator exactText(Page page, String text) {
        return page.getByText(text, new Page.GetByTextOptions().setExact(true))
                .filter(new Locator.FilterOptions().setVisible(true));
    }
}
