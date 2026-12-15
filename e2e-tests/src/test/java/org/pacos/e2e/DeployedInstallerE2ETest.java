package org.pacos.e2e;

import java.util.UUID;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.options.AriaRole;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.parallel.Isolated;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

@Isolated("Browser acceptance against a fresh uninstalled Group fixture")
@EnabledIfSystemProperty(named = "pacos.e2e.browser", matches = "true")
@EnabledIfSystemProperty(named = "pacos.e2e.deployed.installer.url", matches = "https?://.+")
class DeployedInstallerE2ETest {

    private static final long UI_TIMEOUT = Long.getLong("pacos.e2e.uiTimeoutMillis", 60_000L);
    private static final String BASE_URL = System.getProperty("pacos.e2e.deployed.installer.url", "")
            .replaceAll("/+$", "");

    @Test
    void whenInstallerPasswordMismatchIsCorrectedThenNewAdministratorCanLogIn() {
        String username = "e2e-admin-" + UUID.randomUUID().toString().substring(0, 8);
        String password = "E2e!" + UUID.randomUUID() + "9";

        try (Playwright playwright = Playwright.create();
             Browser browser = playwright.chromium().launch(new BrowserType.LaunchOptions()
                     .setHeadless(!Boolean.getBoolean("pacos.e2e.headed")))) {
            try (BrowserContext context = browser.newContext()) {
                Page page = newPage(context);
                page.navigate(BASE_URL + "/install");
                page.waitForURL("**/install");
                button(page, "Next").click();
                page.getByText("Group", new Page.GetByTextOptions().setExact(true)).click();
                button(page, "Next").click();

                Locator login = page.getByLabel("Login", new Page.GetByLabelOptions().setExact(true));
                Locator secret = page.getByLabel("Password", new Page.GetByLabelOptions().setExact(true));
                Locator confirmation = page.getByLabel("Repeat password", new Page.GetByLabelOptions().setExact(true));
                fillAndCommit(login, username);
                fillAndCommit(secret, password);
                fillAndCommit(confirmation, "Different!" + UUID.randomUUID());
                assertThat(button(page, "Next")).isDisabled();
                fillAndCommit(confirmation, password);
                assertThat(button(page, "Next")).isEnabled();
                button(page, "Next").click();
                button(page, "Finish configuration").click();
                page.waitForURL("**/login");
            }

            try (BrowserContext context = browser.newContext()) {
                Page page = newPage(context);
                page.navigate(BASE_URL + "/desktop");
                page.waitForURL("**/login");
                fillAndCommit(page.locator("#login-username input"), username);
                fillAndCommit(page.locator("#login-password input"), password);
                button(page, "Log in").click();
                page.waitForURL("**/desktop");
                assertThat(button(page, "Applications")).isVisible();
            }
        }
    }

    private static Page newPage(BrowserContext context) {
        Page page = context.newPage();
        page.setDefaultTimeout(UI_TIMEOUT);
        return page;
    }

    private static Locator button(Page page, String name) {
        return page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName(name).setExact(true));
    }

    private static void fillAndCommit(Locator field, String value) {
        field.fill(value);
        field.press("Tab");
    }
}
