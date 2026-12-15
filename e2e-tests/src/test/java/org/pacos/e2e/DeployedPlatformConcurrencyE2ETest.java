package org.pacos.e2e;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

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
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Isolated("Concurrent browser acceptance against a dedicated deployed Personal fixture")
@EnabledIfSystemProperty(named = "pacos.e2e.browser", matches = "true")
@EnabledIfSystemProperty(named = "pacos.e2e.deployed.personal.url", matches = "https?://.+")
class DeployedPlatformConcurrencyE2ETest {

    private static final String BASE_URL = System.getProperty("pacos.e2e.deployed.personal.url", "")
            .replaceAll("/+$", "");
    private static final long UI_TIMEOUT = Long.getLong("pacos.e2e.uiTimeoutMillis", 60_000L);

    @Test
    void whenConcurrentPersonalSessionsOpenSettingsAndReloadThenDesktopRemainsAvailable() throws Exception {
        int workers = Integer.getInteger("pacos.e2e.deployed.workers", 2);
        int cycles = Integer.getInteger("pacos.e2e.deployed.cycles", 20);
        assertTrue(workers > 0 && cycles > 0, "Workers and cycles must be positive");

        List<Callable<Integer>> tasks = new ArrayList<>();
        for (int worker = 0; worker < workers; worker++) {
            tasks.add(() -> runSessions(cycles));
        }

        try (var executor = Executors.newFixedThreadPool(workers)) {
            long timeoutSeconds = Math.max(120, cycles * (UI_TIMEOUT / 1000 + 1) * 5);
            List<Future<Integer>> results = executor.invokeAll(tasks, timeoutSeconds, TimeUnit.SECONDS);
            int completed = 0;
            for (Future<Integer> result : results) {
                completed += result.get();
            }
            assertEquals(workers * cycles, completed);
        }
    }

    private static int runSessions(int cycles) {
        try (Playwright playwright = Playwright.create();
             Browser browser = playwright.chromium().launch(new BrowserType.LaunchOptions()
                     .setHeadless(!Boolean.getBoolean("pacos.e2e.headed")))) {
            for (int cycle = 0; cycle < cycles; cycle++) {
                try (BrowserContext context = browser.newContext(new Browser.NewContextOptions()
                        .setViewportSize(1280, 800))) {
                    verifyDesktopSession(context);
                }
            }
        }
        return cycles;
    }

    private static void verifyDesktopSession(BrowserContext context) {
        Page page = context.newPage();
        page.setDefaultTimeout(UI_TIMEOUT);
        List<String> errors = new ArrayList<>();
        page.onPageError(errors::add);
        page.navigate(BASE_URL + "/desktop");
        page.waitForURL("**/desktop");
        Locator settings = page.getByText("System settings", new Page.GetByTextOptions().setExact(true));
        settings.click();
        assertThat(page.getByText("Plugin management", new Page.GetByTextOptions().setExact(true))).isVisible();
        Locator close = page.getByRole(AriaRole.BUTTON,
                new Page.GetByRoleOptions().setName("Close window").setExact(true));
        close.click();
        assertThat(close).isHidden();
        page.reload();
        assertThat(settings).isVisible();
        assertTrue(errors.isEmpty(), () -> "Unexpected browser errors: " + errors);
    }
}
