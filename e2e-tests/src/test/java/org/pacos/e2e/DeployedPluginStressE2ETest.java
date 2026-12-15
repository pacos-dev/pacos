package org.pacos.e2e;

import java.util.ArrayList;
import java.util.List;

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
import static org.junit.jupiter.api.Assertions.assertTrue;

@Isolated("Lifecycle stress against a disposable Personal fixture")
@EnabledIfSystemProperty(named = "pacos.e2e.browser", matches = "true")
@EnabledIfSystemProperty(named = "pacos.e2e.deployed.stress.url", matches = "https?://.+")
class DeployedPluginStressE2ETest {

    private static final String BASE_URL = System.getProperty("pacos.e2e.deployed.stress.url", "").replaceAll("/+$", "");
    private static final long TIMEOUT = Long.getLong("pacos.e2e.uiTimeoutMillis", 20_000L);
    private static final String TARGET = "Database";
    private static final String OTHER = "G-Logger";

    @Test
    void whenManySessionsDisconnectAndPluginRestartsThenActiveClientsConverge() {
        int disconnected = Integer.getInteger("pacos.e2e.deployed.disconnected", 90);
        int active = Integer.getInteger("pacos.e2e.deployed.active", 8);
        assertTrue(disconnected > 20 && active > 0);
        List<String> errors = new ArrayList<>();
        try (Playwright playwright = Playwright.create();
             Browser browser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));
             BrowserContext administration = browser.newContext()) {
            List<BrowserContext> clients = new ArrayList<>();
            try {
                for (int i = 0; i < disconnected; i++) {
                    try (BrowserContext context = browser.newContext()) {
                        desktop(context, errors);
                    }
                }
                List<Page> pages = new ArrayList<>();
                for (int i = 0; i < active; i++) {
                    BrowserContext context = browser.newContext();
                    clients.add(context);
                    Page page = desktop(context, errors);
                    openApplication(page, TARGET);
                    assertThat(button(page, "New SQL document")).isVisible(new LocatorAssertions.IsVisibleOptions().setTimeout(TIMEOUT));
                    pages.add(page);
                }

                Page admin = desktop(administration, errors);
                openApplication(admin, "Settings");
                exact(admin, "Plugin management").click();
                Locator cells = admin.locator("vaadin-grid-cell-content:visible");
                assertThat(cells.filter(new Locator.FilterOptions().setHasText("Database viewer"))).isVisible();
                int running = cells.filter(new Locator.FilterOptions().setHasText("Plugin is running")).count();
                assertTrue(running >= 2);
                List<String> entries = cells.allTextContents();
                int actionIndex = actionIndex(entries, "Database viewer");
                Locator action = admin.locator("vaadin-menu-bar-item:visible")
                        .filter(new Locator.FilterOptions().setHasText("Actions")).nth(actionIndex);

                action.click();
                exact(admin, "Turn off").click();
                assertThat(cells.filter(new Locator.FilterOptions().setHasText("Plugin is disabled")))
                        .isVisible(new LocatorAssertions.IsVisibleOptions().setTimeout(45_000));

                for (Page page : pages) {
                    button(page, "New SQL document").waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.HIDDEN));
                    button(page, "Applications").click();
                    assertThat(application(page, OTHER)).isVisible();
                    assertThat(application(page, TARGET)).hasCount(0);
                }

                action.click();
                exact(admin, "Turn on").click();
                assertThat(cells.filter(new Locator.FilterOptions().setHasText("Plugin is running")))
                        .hasCount(running, new LocatorAssertions.HasCountOptions().setTimeout(45_000));

                for (Page page : pages) {
                    if (!application(page, OTHER).isVisible()) {
                        button(page, "Applications").click();
                    }
                    assertThat(application(page, TARGET)).isVisible();
                    application(page, TARGET).click();
                    assertThat(button(page, "New SQL document")).isVisible(new LocatorAssertions.IsVisibleOptions().setTimeout(TIMEOUT));
                }
                assertTrue(errors.isEmpty(), "Unexpected browser JavaScript errors");
            } finally {
                clients.forEach(BrowserContext::close);
            }
        }
    }

    private static int actionIndex(List<String> cells, String target) {
        int index = 0;
        boolean found = false;
        for (String cell : cells) {
            String text = cell.trim();
            if (text.startsWith(target)) {
                found = true;
            }
            if (text.startsWith("Actions") && text.contains("···")) {
                if (found) {
                    return index;
                }
                index++;
            }
        }
        throw new IllegalStateException("Cannot locate plugin actions for " + target);
    }

    private static Page desktop(BrowserContext context, List<String> errors) {
        Page page = context.newPage();
        page.setDefaultTimeout(TIMEOUT);
        page.onPageError(errors::add);
        page.navigate(BASE_URL + "/desktop");
        button(page, "Applications").waitFor();
        return page;
    }

    private static void openApplication(Page page, String name) {
        button(page, "Applications").click();
        application(page, name).click();
    }

    private static Locator application(Page page, String name) {
        return page.locator(".applications-modal span.title")
                .filter(new Locator.FilterOptions().setHasText(name));
    }

    private static Locator button(Page page, String name) {
        return page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName(name).setExact(true));
    }

    private static Locator exact(Page page, String text) {
        return page.getByText(text, new Page.GetByTextOptions().setExact(true));
    }
}
