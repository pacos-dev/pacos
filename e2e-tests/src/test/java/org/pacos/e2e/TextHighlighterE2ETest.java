package org.pacos.e2e;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.assertions.LocatorAssertions;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;

@EnabledIfSystemProperty(named = "pacos.e2e.browser", matches = "true")
class TextHighlighterE2ETest {
    private static final long UI_TIMEOUT_MILLIS = Long.getLong("pacos.e2e.uiTimeoutMillis", 60_000L);

    @Test
    void whenQueryContainsRegexCharactersThenHighlightLiteralMatchesAndActiveResult() throws IOException {
        try (Playwright playwright = Playwright.create()) {
            Browser browser = playwright.chromium().launch();
            try {
                Page page = browser.newPage();
                page.setContent("<div id='target'></div>");
                page.addScriptTag(new Page.AddScriptTagOptions().setContent(loadSystemScript()));

                page.evaluate("() => {"
                        + " const target = document.querySelector('#target');"
                        + " target.textContent = 'Before [.*] after [.*] <img src=x>';"
                        + " window.pacos.textHighlighter.highlight(target, '[.*]', 1);"
                        + "}");

                assertEquals(2, page.locator("#target mark.search-highlight").count());
                assertEquals(1, page.locator("#target mark.search-highlight-active").count());
                assertEquals("[.*]", page.locator("#target mark.search-highlight-active").textContent());
                assertEquals(0, page.locator("#target img").count());
                assertEquals("Before [.*] after [.*] <img src=x>", page.locator("#target").textContent());
            } finally {
                browser.close();
            }
        }
    }

    @Test
    void whenTargetDomChangesThenHighlightNewLightDomAndShadowDomText() throws IOException {
        try (Playwright playwright = Playwright.create()) {
            Browser browser = playwright.chromium().launch();
            try {
                Page page = browser.newPage();
                page.setContent("<div id='target'>initial token</div>");
                page.addScriptTag(new Page.AddScriptTagOptions().setContent(loadSystemScript()));

                page.evaluate("() => {"
                        + " const target = document.querySelector('#target');"
                        + " window.pacos.textHighlighter.highlight(target, 'token');"
                        + " const light = document.createElement('span');"
                        + " light.textContent = ' later token';"
                        + " target.append(light);"
                        + " const host = document.createElement('div');"
                        + " host.id = 'shadow-host';"
                        + " const shadow = host.attachShadow({mode: 'open'});"
                        + " const shadowText = document.createElement('span');"
                        + " shadowText.textContent = ' shadow token';"
                        + " shadow.append(shadowText);"
                        + " target.append(host);"
                        + "}");

                expectHighlightCount(page, 3, "initial text plus new light DOM and shadow DOM text");

                page.evaluate("() => {"
                        + " const shadow = document.querySelector('#shadow-host').shadowRoot;"
                        + " shadow.querySelector('span').append(document.createTextNode(' token'));"
                        + "}");
                expectHighlightCount(page, 4, "new matching text appended to the shadow DOM");
            } finally {
                browser.close();
            }
        }
    }

    @Test
    void whenClearIsCalledRepeatedlyThenOriginalTextIsRestoredWithoutWrappers() throws IOException {
        try (Playwright playwright = Playwright.create()) {
            Browser browser = playwright.chromium().launch();
            try {
                Page page = browser.newPage();
                page.setContent("<div id='target'></div>");
                page.addScriptTag(new Page.AddScriptTagOptions().setContent(loadSystemScript()));

                page.evaluate("() => {"
                        + " const target = document.querySelector('#target');"
                        + " target.textContent = 'literal <tag> & token';"
                        + " window.pacos.textHighlighter.highlight(target, 'token');"
                        + " window.pacos.textHighlighter.clear(target);"
                        + " window.pacos.textHighlighter.clear(target);"
                        + "}");

                assertEquals("literal <tag> & token", page.locator("#target").textContent());
                assertEquals(0, page.locator("#target mark.search-highlight").count());
                assertEquals(0, page.locator("#target span").count());
            } finally {
                browser.close();
            }
        }
    }

    @Test
    void whenRapidLongQueriesAreClearedThenNoStaleHighlightIsApplied() throws IOException {
        try (Playwright playwright = Playwright.create()) {
            Browser browser = playwright.chromium().launch();
            try {
                Page page = browser.newPage();
                page.clock().install();
                page.setContent("<div id='target'>token remains visible</div>");
                page.addScriptTag(new Page.AddScriptTagOptions().setContent(loadSystemScript()));

                page.evaluate("() => {"
                        + " const target = document.querySelector('#target');"
                        + " for (let index = 0; index < 300; index++) {"
                        + "   window.pacos.textHighlighter.highlight(target, 'x'.repeat(index + 1));"
                        + " }"
                        + " window.pacos.textHighlighter.clear(target);"
                        + "}");

                System.out.println("[E2E] Advance browser timers and expect no highlights after clearing the query");
                page.clock().runFor(250);
                assertEquals("token remains visible", page.locator("#target").textContent());
                assertEquals(0, page.locator("#target mark.search-highlight").count());
            } finally {
                browser.close();
            }
        }
    }

    @Test
    void whenQueryIsExtendedThenReplaceExistingMarksOnSamePage() throws IOException {
        try (Playwright playwright = Playwright.create()) {
            Browser browser = playwright.chromium().launch();
            try {
                Page page = browser.newPage();
                page.setContent("<div id='target'><span>System variables</span><button>Variable help</button></div>");
                page.addScriptTag(new Page.AddScriptTagOptions().setContent(loadSystemScript()));

                page.evaluate("() => window.pacos.textHighlighter.highlight(document.querySelector('#target'), 'var')");
                expectHighlightCount(page, 2, "initial query across the span and button");

                page.evaluate("() => window.pacos.textHighlighter.highlight(document.querySelector('#target'), 'vari')");
                assertEquals(2, page.locator("#target mark.search-highlight").count());
                assertEquals("vari", page.locator("#target span mark").textContent());
                assertEquals("Vari", page.locator("#target button mark").textContent());

                page.evaluate("() => window.pacos.textHighlighter.highlight(document.querySelector(\'#target\'), \'var\')");
                assertEquals("var", page.locator("#target span mark").textContent());

                page.evaluate("() => window.pacos.textHighlighter.clear(document.querySelector('#target'))");
                assertEquals(0, page.locator("#target mark.search-highlight").count());
                assertEquals("System variables", page.locator("#target span").textContent());
            } finally {
                browser.close();
            }
        }
    }

    private static void expectHighlightCount(Page page, int count, String step) {
        Locator marks = page.locator("#target mark.search-highlight");
        System.out.printf("[E2E] Expect %d matches for %s after %s%n", count, marks, step);
        assertThat(marks).hasCount(count, new LocatorAssertions.HasCountOptions().setTimeout(UI_TIMEOUT_MILLIS));
    }

    private static String loadSystemScript() throws IOException {
        try (InputStream input = TextHighlighterE2ETest.class.getResourceAsStream(
                "/META-INF/resources/js/system.js")) {
            if (input == null) {
                throw new IllegalStateException("PacOS system.js was not found on the test classpath");
            }
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
