package org.pacos.e2e;

import java.util.UUID;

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

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

@Isolated("Browser acceptance against a dedicated deployed Personal fixture")
@EnabledIfSystemProperty(named = "pacos.e2e.browser", matches = "true")
@EnabledIfSystemProperty(named = "pacos.e2e.deployed.vault.url", matches = "https?://.+")
class DeployedCredentialVaultE2ETest {

    private static final long UI_TIMEOUT = Long.getLong("pacos.e2e.uiTimeoutMillis", 60_000L);
    private static final String BASE_URL = System.getProperty("pacos.e2e.deployed.vault.url", "")
            .replaceAll("/+$", "");

    @Test
    void whenPrivateCredentialIsCreatedUpdatedAndDeletedThenMetadataPersistsWithoutPrefillingSecret() {
        String suffix = UUID.randomUUID().toString();
        String name = "E2E credential " + suffix;
        String username = "e2e-user-" + suffix;
        String secret = UUID.randomUUID().toString();
        String description = "Initial metadata " + suffix;
        String updated = "Updated metadata " + suffix;

        try (Playwright playwright = Playwright.create();
             Browser browser = playwright.chromium().launch(new BrowserType.LaunchOptions()
                     .setHeadless(!Boolean.getBoolean("pacos.e2e.headed")))) {
            try {
                create(browser, name, username, secret, description);
                update(browser, name, username, description, updated);
                try (BrowserContext context = browser.newContext()) {
                    Page page = vault(context);
                    findCredential(page, name);
                    assertThat(exactText(page, updated)).isVisible();
                    deleteCredential(page, name);
                }
                try (BrowserContext context = browser.newContext()) {
                    Page page = vault(context);
                    search(page, name);
                    assertThat(exactText(page, name)).hasCount(0);
                }
            } catch (RuntimeException | AssertionError failure) {
                try (BrowserContext context = browser.newContext()) {
                    Page page = vault(context);
                    search(page, name);
                    if (exactText(page, name).count() == 1) {
                        deleteCredential(page, name);
                    }
                } catch (RuntimeException | AssertionError cleanupFailure) {
                    failure.addSuppressed(cleanupFailure);
                }
                throw failure;
            }
        }
    }

    private static void create(Browser browser, String name, String username, String secret, String description) {
        try (BrowserContext context = browser.newContext()) {
            Page page = vault(context);
            search(page, name);
            button(page, "Create credential").click();
            fill(page, "Name", name);
            fill(page, "Description", description);
            page.getByLabel("Type", new Page.GetByLabelOptions().setExact(true)).click();
            page.locator("vaadin-combo-box-item:visible").filter(new Locator.FilterOptions().setHasText("Basic Auth")).click();
            fill(page, "Username", username);
            fill(page, "Password", secret);
            button(page, "Create").click();
            findCredential(page, name);
            assertThat(exactText(page, description)).isVisible();
            assertThat(exactText(page, "PRIVATE")).isVisible();
        }
    }

    private static void update(Browser browser, String name, String username, String original, String updated) {
        try (BrowserContext context = browser.newContext()) {
            Page page = vault(context);
            findCredential(page, name);
            assertThat(exactText(page, original)).isVisible();
            Locator edit = page.locator("vaadin-grid-cell-content:visible vaadin-button:visible")
                    .filter(new Locator.FilterOptions().setHas(page.locator("vaadin-icon[src='icons/pencil.svg']")));
            assertThat(edit).hasCount(1);
            edit.click();
            assertThat(button(page, "Save")).isVisible();
            assertThat(page.getByLabel("Password", new Page.GetByLabelOptions().setExact(true))).hasValue("");
            assertThat(page.getByLabel("Username", new Page.GetByLabelOptions().setExact(true))).hasValue(username);
            fill(page, "Description", updated);
            button(page, "Save").click();
            assertThat(exactText(page, updated)).isVisible();
        }
    }

    private static Page vault(BrowserContext context) {
        Page page = context.newPage();
        page.setDefaultTimeout(UI_TIMEOUT);
        page.navigate(BASE_URL + "/desktop");
        page.waitForURL("**/desktop");
        button(page, "Applications").click();
        page.locator(".applications-modal span.title").filter(new Locator.FilterOptions().setHasText("Settings")).click();
        exactText(page, "Credentials").click();
        assertThat(button(page, "Create credential")).isVisible();
        return page;
    }

    private static void findCredential(Page page, String name) {
        search(page, name);
        assertThat(exactText(page, name)).isVisible();
        assertThat(button(page, "Delete credential")).hasCount(1);
    }

    private static void search(Page page, String name) {
        Locator field = page.locator("vaadin-text-field[placeholder='Search credentials'] input:visible");
        if (!name.equals(field.inputValue())) {
            page.waitForResponse(response -> response.url().contains("v-r=uidl")
                    && response.request().postData() != null
                    && response.request().postData().contains(name), () -> {
                        field.fill(name);
                        field.press("Tab");
                    }).finished();
        }
        assertThat(field).hasValue(name);
    }

    private static void deleteCredential(Page page, String name) {
        assertThat(exactText(page, name)).isVisible();
        assertThat(button(page, "Delete credential")).hasCount(1);
        button(page, "Delete credential").click();
        button(page, "Delete").waitFor();
        assertThat(page.locator("body")).containsText("Delete credential '" + name + "'?");
        button(page, "Delete").click();
        exactText(page, name).waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.HIDDEN));
    }

    private static void fill(Page page, String label, String value) {
        Locator field = page.getByLabel(label, new Page.GetByLabelOptions().setExact(true));
        field.fill(value);
        field.press("Tab");
    }

    private static Locator button(Page page, String name) {
        return page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName(name).setExact(true))
                .filter(new Locator.FilterOptions().setVisible(true));
    }

    private static Locator exactText(Page page, String value) {
        return page.getByText(value, new Page.GetByTextOptions().setExact(true))
                .filter(new Locator.FilterOptions().setVisible(true));
    }
}
