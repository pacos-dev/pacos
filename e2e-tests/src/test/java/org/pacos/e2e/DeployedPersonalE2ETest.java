package org.pacos.e2e;

import java.util.ArrayList;
import java.util.List;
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
import static org.junit.jupiter.api.Assertions.assertTrue;

@Isolated("Browser acceptance against a dedicated deployed Personal fixture")
@EnabledIfSystemProperty(named = "pacos.e2e.browser", matches = "true")
@EnabledIfSystemProperty(named = "pacos.e2e.deployed.personal.url", matches = "https?://.+")
class DeployedPersonalE2ETest {

    private static final long UI_TIMEOUT = Long.getLong("pacos.e2e.uiTimeoutMillis", 60_000L);
    private static final String BASE_URL = System.getProperty("pacos.e2e.deployed.personal.url", "")
            .replaceAll("/+$", "");
    private static final String COLLECTION = "Example collection";
    private static final String FIELD_SELECTOR = "vaadin-grid-cell-content vaadin-text-field:not(.search-filter) input:visible";

    @Test
    void whenIndependentPersonalSessionsOpenDesktopThenApplicationsAreAvailable() {
        int cycles = Integer.getInteger("pacos.e2e.deployed.cycles", 20);
        assertTrue(cycles > 0, "At least one cycle is required");

        try (Playwright playwright = Playwright.create();
             Browser browser = launchBrowser(playwright)) {
            for (int cycle = 0; cycle < cycles; cycle++) {
                try (BrowserContext context = browser.newContext()) {
                    Page page = context.newPage();
                    page.setDefaultTimeout(UI_TIMEOUT);
                    List<String> pageErrors = new ArrayList<>();
                    page.onPageError(pageErrors::add);
                    page.navigate(BASE_URL + "/desktop");
                    page.waitForURL("**/desktop");
                    page.getByRole(AriaRole.BUTTON,
                            new Page.GetByRoleOptions().setName("Applications").setExact(true)).click();
                    for (String application : List.of("Settings", "Variables", "App center")) {
                        assertThat(page.locator(".applications-modal span.title")
                                .filter(new Locator.FilterOptions().setHasText(application))).isVisible();
                    }
                    assertTrue(pageErrors.isEmpty(), "Unexpected browser JavaScript error in cycle " + (cycle + 1));
                }
            }
        }
    }

    @Test
    void whenPersonalVariableIsCreatedUpdatedAndDeletedThenExplicitSavePersistsAcrossSessions() {
        String variable = "qaE2e" + UUID.randomUUID().toString().replace("-", "");

        try (Playwright playwright = Playwright.create();
             Browser browser = launchBrowser(playwright)) {
            try {
                createVariable(browser, variable);
                updateVariable(browser, variable);
                deleteVariable(browser, variable);
                try (BrowserContext context = browser.newContext()) {
                    Page page = openCollection(context);
                    assertThat(exactText(page, variable)).hasCount(0);
                    assertThat(exactText(page, "exampleVariable")).isVisible();
                    assertThat(exactText(page, "exampleNumber")).isVisible();
                }
            } finally {
                removeVariableIfPresent(browser, variable);
            }
        }
    }

    private static Browser launchBrowser(Playwright playwright) {
        return playwright.chromium().launch(new BrowserType.LaunchOptions()
                .setHeadless(!Boolean.getBoolean("pacos.e2e.headed")));
    }

    private static void createVariable(Browser browser, String variable) {
        try (BrowserContext context = browser.newContext()) {
            Page page = openCollection(context);
            page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Add new row").setExact(true))
                    .filter(new Locator.FilterOptions().setVisible(true)).click();
            Locator fields = page.locator(FIELD_SELECTOR);
            assertThat(fields).hasCount(3);
            List<String> values = List.of(variable, "initial-qa", "current-qa");
            for (int index = 0; index < values.size(); index++) {
                fields.nth(index).fill(values.get(index));
                fields.nth(index).press("Tab");
            }
            fields.last().press("Enter");
            assertThat(exactText(page, variable)).isVisible();
            save(page);
        }
    }

    private static void updateVariable(Browser browser, String variable) {
        try (BrowserContext context = browser.newContext()) {
            Page page = openCollection(context);
            assertThat(exactText(page, variable)).isVisible();
            exactText(page, variable).dblclick();
            Locator fields = page.locator(FIELD_SELECTOR);
            assertThat(fields).hasCount(3);
            fields.nth(2).fill("updated-qa");
            fields.nth(2).press("Tab");
            fields.nth(2).press("Enter");
            assertThat(exactText(page, "updated-qa")).isVisible();
            save(page);
        }
    }

    private static void deleteVariable(Browser browser, String variable) {
        try (BrowserContext context = browser.newContext()) {
            Page page = openCollection(context);
            assertThat(exactText(page, variable)).isVisible();
            assertThat(exactText(page, "updated-qa")).isVisible();
            removeRow(page, variable);
            save(page);
        }
    }

    private static void removeVariableIfPresent(Browser browser, String variable) {
        try (BrowserContext context = browser.newContext()) {
            Page page = openCollection(context);
            if (exactText(page, variable).count() == 1) {
                removeRow(page, variable);
                save(page);
            }
        }
    }

    private static void removeRow(Page page, String variable) {
        Locator cells = page.locator("vaadin-grid-cell-content:visible");
        Object removeIndex = cells.evaluateAll("""
                (cells, name) => {
                    const index = cells.findIndex(cell => cell.textContent.trim() === name);
                    if (index < 0 || !cells.slice(index, index + 5)
                            .some(cell => cell.querySelector('[aria-label="Remove variable"]'))) {
                        throw new Error('Cannot identify the synthetic variable row');
                    }
                    return cells.slice(0, index)
                        .filter(cell => cell.querySelector('[aria-label="Remove variable"]')).length;
                }
                """, variable);
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Remove variable").setExact(true))
                .filter(new Locator.FilterOptions().setVisible(true)).nth(((Number) removeIndex).intValue()).click();
        Locator confirmation = page.getByRole(AriaRole.BUTTON,
                new Page.GetByRoleOptions().setName("Delete").setExact(true))
                .filter(new Locator.FilterOptions().setVisible(true));
        if (confirmation.count() == 1) {
            confirmation.click();
        }
        exactText(page, variable).waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.HIDDEN));
    }

    private static Page openCollection(BrowserContext context) {
        Page page = context.newPage();
        page.setDefaultTimeout(UI_TIMEOUT);
        page.navigate(BASE_URL + "/desktop");
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Applications").setExact(true)).click();
        page.locator(".applications-modal span.title").filter(new Locator.FilterOptions().setHasText("Variables")).click();
        page.locator("vaadin-grid-cell-content").filter(new Locator.FilterOptions().setHasText(COLLECTION)).first().dblclick();
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Add new row").setExact(true))
                .filter(new Locator.FilterOptions().setVisible(true)).waitFor();
        return page;
    }

    private static Locator exactText(Page page, String text) {
        return page.getByText(text, new Page.GetByTextOptions().setExact(true))
                .filter(new Locator.FilterOptions().setVisible(true));
    }

    private static void save(Page page) {
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("More actions").setExact(true))
                .filter(new Locator.FilterOptions().setVisible(true)).click();
        exactText(page, "Save").click();
        exactText(page, "Save").waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.HIDDEN));
    }
}
