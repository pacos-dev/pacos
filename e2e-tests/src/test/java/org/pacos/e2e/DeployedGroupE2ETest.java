package org.pacos.e2e;

import java.util.ArrayList;
import java.util.List;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.WaitForSelectorState;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.parallel.Isolated;

import static org.junit.jupiter.api.Assertions.assertTrue;

@Isolated("Browser acceptance against a dedicated deployed Group fixture")
@EnabledIfSystemProperty(named = "pacos.e2e.browser", matches = "true")
@EnabledIfSystemProperty(named = "pacos.e2e.deployed.group.url", matches = "https?://.+")
class DeployedGroupE2ETest {

    private static final long UI_TIMEOUT = Long.getLong("pacos.e2e.uiTimeoutMillis", 60_000L);
    private static final String BASE_URL = System.getProperty("pacos.e2e.deployed.group.url", "")
            .replaceAll("/+$", "");

    @Test
    void whenIndependentSessionsOpenWindowsAndLogOutThenDesktopAccessIsRevoked() {
        int cycles = Integer.getInteger("pacos.e2e.deployed.cycles", 12);
        assertTrue(cycles > 0, "At least one cycle is required");
        String login = requiredEnvironment("PACOS_E2E_LOGIN");
        String password = requiredEnvironment("PACOS_E2E_PASSWORD");

        try (Playwright playwright = Playwright.create();
             Browser browser = playwright.chromium().launch(new BrowserType.LaunchOptions()
                     .setHeadless(!Boolean.getBoolean("pacos.e2e.headed")))) {
            for (int cycle = 0; cycle < cycles; cycle++) {
                try (BrowserContext context = browser.newContext()) {
                    Page page = context.newPage();
                    page.setDefaultTimeout(UI_TIMEOUT);
                    List<String> pageErrors = new ArrayList<>();
                    page.onPageError(pageErrors::add);
                    page.navigate(BASE_URL + "/desktop");
                    page.waitForURL("**/login");
                    login(page, login, password);
                    for (String application : List.of("Settings", "Variables", "App center")) {
                        openAndCloseApplication(page, application);
                    }
                    logout(page);
                    page.navigate(BASE_URL + "/desktop");
                    page.waitForURL("**/login");
                    assertTrue(pageErrors.isEmpty(), "Unexpected browser JavaScript error in cycle " + (cycle + 1));
                }
            }
        }
    }

    private static String requiredEnvironment(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Missing required test environment variable " + name);
        }
        return value;
    }

    private static void login(Page page, String login, String password) {
        Locator username = page.locator("#login-username input");
        Locator passwordField = page.locator("#login-password input");
        username.fill(login);
        username.press("Tab");
        passwordField.fill(password);
        passwordField.press("Tab");
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Log in").setExact(true)).click();
        page.waitForURL("**/desktop");
    }

    private static void openAndCloseApplication(Page page, String application) {
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Applications").setExact(true)).click();
        page.locator(".applications-modal span.title")
                .filter(new Locator.FilterOptions().setHasText(application)).click();
        Locator closeButton = page.getByRole(AriaRole.BUTTON,
                new Page.GetByRoleOptions().setName("Close window").setExact(true))
                .filter(new Locator.FilterOptions().setVisible(true));
        closeButton.click();
        closeButton.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.HIDDEN));
    }

    private static void logout(Page page) {
        page.locator("#logout-button").click();
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Log out").setExact(true)).click();
        page.waitForURL("**/login");
    }
}
