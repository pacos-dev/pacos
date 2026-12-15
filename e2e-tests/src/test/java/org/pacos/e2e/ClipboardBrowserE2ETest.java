package org.pacos.e2e;

import java.util.List;
import java.util.Map;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.Route;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.pacos.core.system.manager.ClipboardManagerImpl;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@EnabledIfSystemProperty(named = "pacos.e2e.browser", matches = "true")
class ClipboardBrowserE2ETest {

    private static final String ORIGIN = "https://clipboard.pacos.test";
    private static final String WRITE = (String) ReflectionTestUtils.getField(ClipboardManagerImpl.class, "WRITE_SCRIPT");
    private static final String READ = (String) ReflectionTestUtils.getField(ClipboardManagerImpl.class, "READ_SCRIPT");

    @Test
    void whenClipboardAccessAllowedThenWriteLiteralTextAndReadItBack() {
        try (var playwright = Playwright.create();
             var browser = playwright.chromium().launch();
             var context = permittedContext(browser)) {
            Page page = clipboardPage(context, false);
            String literal = "Literal ' \" <tag> ąłó\nsecond line";

            assertEquals("success", runFromClick(page, WRITE, literal));
            assertEquals(Boolean.TRUE, page.evaluate("window.clipboardValue"));
            assertEquals("success", runFromClick(page, READ, 2000));
            assertEquals(literal, page.evaluate("window.clipboardValue"));
        }
    }

    @Test
    void whenClipboardPolicyDeniesAccessThenBrowserRejectsBothOperations() {
        try (var playwright = Playwright.create();
             var browser = playwright.chromium().launch();
             var context = permittedContext(browser)) {
            Page page = clipboardPage(context, true);

            assertEquals("failure", runFromClick(page, WRITE, "blocked"));
            assertEquals("failure", runFromClick(page, READ, 2000));
        }
    }

    @Test
    void whenClipboardTextExceedsReadLimitThenWriteSucceedsButReadRejects() {
        try (var playwright = Playwright.create();
             var browser = playwright.chromium().launch();
             var context = permittedContext(browser)) {
            Page page = clipboardPage(context, false);
            String literal = "a".repeat(3000);

            assertEquals("success", runFromClick(page, WRITE, literal));
            assertEquals(literal, page.evaluate("() => navigator.clipboard.readText()"));
            assertEquals("failure", runFromClick(page, READ, 2000));
        }
    }

    private static BrowserContext permittedContext(Browser browser) {
        BrowserContext context = browser.newContext();
        context.grantPermissions(List.of("clipboard-read", "clipboard-write"),
                new BrowserContext.GrantPermissionsOptions().setOrigin(ORIGIN));
        return context;
    }

    private static Page clipboardPage(BrowserContext context, boolean denied) {
        Page page = context.newPage();
        page.route(ORIGIN + "/**", route -> {
            var response = new Route.FulfillOptions()
                    .setContentType("text/html")
                    .setBody("<button id='clipboard'>Clipboard</button>");
            if (denied) {
                response.setHeaders(Map.of("Permissions-Policy", "clipboard-read=(), clipboard-write=()"));
            }
            route.fulfill(response);
        });
        page.navigate(ORIGIN + "/");
        assertTrue((Boolean) page.evaluate("window.isSecureContext"));
        return page;
    }

    private static String runFromClick(Page page, String script, Object value) {
        page.evaluate("""
                args => {
                    window.clipboardStatus = 'pending';
                    window.clipboardValue = null;
                    document.querySelector('#clipboard').onclick = async () => {
                        try {
                            window.clipboardValue = await new Function('$0', args.script)(args.value);
                            window.clipboardStatus = 'success';
                        } catch (error) {
                            window.clipboardStatus = 'failure';
                        }
                    };
                }
                """, Map.of("script", script, "value", value));
        page.locator("#clipboard").click();
        page.waitForFunction("() => window.clipboardStatus !== 'pending'");
        return (String) page.evaluate("window.clipboardStatus");
    }
}
