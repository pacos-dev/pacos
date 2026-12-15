package org.pacos.e2e;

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
import static org.junit.jupiter.api.Assertions.assertEquals;

@Isolated("Browser acceptance against a dedicated deployed editor fixture")
@EnabledIfSystemProperty(named = "pacos.e2e.browser", matches = "true")
@EnabledIfSystemProperty(named = "pacos.e2e.deployed.editor.url", matches = "https?://.+")
class DeployedEditorE2ETest {

    private static final long UI_TIMEOUT = Long.getLong("pacos.e2e.uiTimeoutMillis", 60_000L);
    private static final String BASE_URL = System.getProperty("pacos.e2e.deployed.editor.url", "")
            .replaceAll("/+$", "");
    private static final String GLOBAL = "Global";
    private static final String EXAMPLE = "Example collection";
    private static final String CLONE = "Clone Example collection";

    @Test
    void whenSettingsSearchMatchesNestedItemThenClearRestoresNavigation() {
        try (Playwright playwright = Playwright.create();
             Browser browser = launchBrowser(playwright);
             BrowserContext context = browser.newContext()) {
            Page page = desktop(context);
            openApplication(page, "Settings");
            assertThat(exactText(page, "API access")).isVisible();
            Locator search = page.locator("vaadin-text-field.pacos-search-field:visible input");
            search.click();
            page.keyboard().insertText("Resource Management");
            assertThat(exactText(page, "Resource Management")).isVisible();
            assertThat(exactText(page, "API access")).hasCount(0);
            exactText(page, "Resource Management").click();
            assertThat(exactText(page, "Maximum open tabs").first()).isVisible();

            search.click();
            search.press("ControlOrMeta+a");
            page.keyboard().insertText("no-matching-qa-regression");
            assertThat(exactText(page, "Resource Management")).hasCount(0);
            assertThat(exactText(page, "API access")).hasCount(0);

            search.press("ControlOrMeta+a");
            search.press("Backspace");
            assertThat(search).hasValue("");
            assertThat(exactText(page, "API access")).isVisible();
            closeWindow(page);
        }
    }

    @Test
    void whenTabLimitIsReachedThenLeastRecentlyUsedCleanTabIsEvicted() {
        try (Playwright playwright = Playwright.create();
             Browser browser = launchBrowser(playwright)) {
            int originalLimit = readLimit(browser);
            try {
                setLimit(browser, 2);
                try (BrowserContext context = browser.newContext()) {
                    Page page = desktop(context);
                    openApplication(page, "Variables");
                    closeAllTabs(page);
                    openCollection(page, GLOBAL);
                    openCollection(page, EXAMPLE);
                    openCollection(page, CLONE);
                    assertTabs(page, EXAMPLE, CLONE);
                    tab(page, EXAMPLE).click();
                    assertThat(tab(page, EXAMPLE)).hasAttribute("selected", "");
                    openCollection(page, GLOBAL);
                    assertTabs(page, EXAMPLE, GLOBAL);
                    closeAllTabs(page);
                    closeWindow(page);
                }
            } finally {
                setLimit(browser, originalLimit);
            }
        }
    }

    @Test
    void whenTabLimitIsLoweredThenExistingTabsAndSelectionAreRestoredAcrossSessions() {
        try (Playwright playwright = Playwright.create();
             Browser browser = launchBrowser(playwright)) {
            int originalLimit = readLimit(browser);
            try {
                setLimit(browser, 3);
                try (BrowserContext context = browser.newContext()) {
                    Page page = desktop(context);
                    openApplication(page, "Variables");
                    closeAllTabs(page);
                    for (String collection : List.of(GLOBAL, EXAMPLE, CLONE)) {
                        openCollection(page, collection);
                    }
                    tab(page, EXAMPLE).click();
                    assertThat(tab(page, EXAMPLE)).hasAttribute("selected", "");
                    assertTabs(page, GLOBAL, EXAMPLE, CLONE);
                    closeWindow(page);
                }
                setLimit(browser, 2);
                try (BrowserContext context = browser.newContext()) {
                    Page page = desktop(context);
                    openApplication(page, "Variables");
                    assertTabs(page, GLOBAL, EXAMPLE, CLONE);
                    assertThat(tab(page, EXAMPLE)).hasAttribute("selected", "");
                    closeAllTabs(page);
                    closeWindow(page);
                }
            } finally {
                setLimit(browser, originalLimit);
            }
        }
    }

    @Test
    void whenAllOpenTabsAreDirtyThenNewAdmissionIsRejectedWithoutDiscardingEdits() {
        try (Playwright playwright = Playwright.create();
             Browser browser = launchBrowser(playwright)) {
            int originalLimit = readLimit(browser);
            try {
                setLimit(browser, 2);
                try (BrowserContext context = browser.newContext()) {
                    Page page = desktop(context);
                    openApplication(page, "Variables");
                    closeAllTabs(page);
                    String firstVariable = "qaDirty" + UUID.randomUUID().toString().replace("-", "");
                    String secondVariable = "qaDirty" + UUID.randomUUID().toString().replace("-", "");
                    openCollection(page, EXAMPLE);
                    addUnsavedVariable(page, firstVariable);
                    openCollection(page, GLOBAL);
                    openCollection(page, CLONE);
                    assertDirtyTabs(page, EXAMPLE, CLONE);
                    addUnsavedVariable(page, secondVariable);
                    requestCollection(page, GLOBAL);
                    assertDirtyTabs(page, EXAMPLE, CLONE);
                    dirtyTab(page, EXAMPLE).click();
                    assertThat(exactText(page, firstVariable)).isVisible();
                    dirtyTab(page, CLONE).click();
                    assertThat(exactText(page, secondVariable)).isVisible();
                    page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions()
                            .setName("More actions").setExact(true))
                            .filter(new Locator.FilterOptions().setVisible(true)).click();
                    exactText(page, "Close all tabs").click();
                    page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions()
                            .setName("Discard").setExact(true)).click();
                    assertThat(tabs(page)).hasCount(0);
                    closeWindow(page);
                    openApplication(page, "Variables");
                    openCollection(page, EXAMPLE);
                    assertThat(exactText(page, firstVariable)).hasCount(0);
                    openCollection(page, CLONE);
                    assertThat(exactText(page, secondVariable)).hasCount(0);
                    closeAllTabs(page);
                    closeWindow(page);
                }
            } finally {
                setLimit(browser, originalLimit);
            }
        }
    }

    private static void addUnsavedVariable(Page page, String name) {
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Add new row").setExact(true))
                .filter(new Locator.FilterOptions().setVisible(true)).click();
        Locator fields = page.locator("vaadin-grid-cell-content vaadin-text-field:not(.search-filter) input:visible");
        assertThat(fields).hasCount(3);
        List<String> values = List.of(name, "initial", "current");
        for (int index = 0; index < values.size(); index++) {
            fields.nth(index).fill(values.get(index));
            fields.nth(index).press("Tab");
        }
        fields.last().press("Enter");
        assertThat(exactText(page, name)).isVisible();
    }

    private static Locator dirtyTab(Page page, String name) {
        return page.locator("vaadin-tab[aria-label='" + name + " — Unsaved changes']:visible");
    }

    private static void assertDirtyTabs(Page page, String first, String second) {
        assertThat(tabs(page)).hasCount(2);
        assertThat(dirtyTab(page, first)).isVisible();
        assertThat(page.locator("vaadin-tab[aria-label^='" + second + "']:visible")).isVisible();
        assertThat(tab(page, GLOBAL)).hasCount(0);
    }

    private static Browser launchBrowser(Playwright playwright) {
        return playwright.chromium().launch(new BrowserType.LaunchOptions()
                .setHeadless(!Boolean.getBoolean("pacos.e2e.headed")));
    }

    private static Page desktop(BrowserContext context) {
        Page page = context.newPage();
        page.setDefaultTimeout(UI_TIMEOUT);
        page.navigate(BASE_URL + "/desktop");
        page.waitForURL("**/desktop");
        return page;
    }

    private static void openApplication(Page page, String name) {
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Applications").setExact(true)).click();
        page.locator(".applications-modal span.title").filter(new Locator.FilterOptions().setHasText(name)).click();
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Close window").setExact(true))
                .filter(new Locator.FilterOptions().setVisible(true)).waitFor();
    }

    private static void closeWindow(Page page) {
        Locator close = page.getByRole(AriaRole.BUTTON,
                new Page.GetByRoleOptions().setName("Close window").setExact(true))
                .filter(new Locator.FilterOptions().setVisible(true));
        close.click();
        close.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.HIDDEN));
    }

    private static Locator openResourceManagement(Page page) {
        openApplication(page, "Settings");
        exactText(page, "System").first().click();
        exactText(page, "Resource Management").click();
        Locator field = page.locator("vaadin-integer-field input:visible");
        field.waitFor();
        return field;
    }

    private static int readLimit(Browser browser) {
        try (BrowserContext context = browser.newContext()) {
            Page page = desktop(context);
            int limit = Integer.parseInt(openResourceManagement(page).inputValue());
            closeWindow(page);
            return limit;
        }
    }

    private static void setLimit(Browser browser, int value) {
        try (BrowserContext context = browser.newContext()) {
            Page page = desktop(context);
            Locator field = openResourceManagement(page);
            field.fill(Integer.toString(value));
            field.press("Tab");
            page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Save").setExact(true)).click();
            closeWindow(page);
        }
        assertEquals(value, readLimit(browser));
    }

    private static Locator exactText(Page page, String text) {
        return page.getByText(text, new Page.GetByTextOptions().setExact(true))
                .filter(new Locator.FilterOptions().setVisible(true));
    }

    private static Locator tab(Page page, String name) {
        return page.locator("vaadin-tab[aria-label='" + name + "']:visible");
    }

    private static Locator tabs(Page page) {
        return page.locator("vaadin-tab[aria-label]:visible");
    }

    private static void openCollection(Page page, String name) {
        requestCollection(page, name);
        assertThat(tab(page, name)).isVisible();
    }

    private static void requestCollection(Page page, String name) {
        page.locator("vaadin-grid-cell-content:visible")
                .filter(new Locator.FilterOptions().setHas(page.locator("span")
                        .getByText(name, new Locator.GetByTextOptions().setExact(true))))
                .first().dblclick();
    }

    private static void closeAllTabs(Page page) {
        if (tabs(page).count() == 0) {
            return;
        }
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("More actions").setExact(true))
                .filter(new Locator.FilterOptions().setVisible(true)).click();
        exactText(page, "Close all tabs").click();
        assertThat(tabs(page)).hasCount(0);
    }

    private static void assertTabs(Page page, String... names) {
        assertThat(tabs(page)).hasCount(names.length);
        for (String name : names) {
            assertThat(tab(page, name)).isVisible();
        }
    }
}
