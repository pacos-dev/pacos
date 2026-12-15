package org.pacos.e2e;

import java.util.List;
import java.util.Locale;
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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Isolated("Credential ACL acceptance against a dedicated deployed Group fixture")
@EnabledIfSystemProperty(named = "pacos.e2e.browser", matches = "true")
@EnabledIfSystemProperty(named = "pacos.e2e.deployed.vault.group.url", matches = "https?://.+")
class DeployedCredentialVaultAccessE2ETest {

    private static final String BASE_URL = System.getProperty("pacos.e2e.deployed.vault.group.url", "")
            .replaceAll("/+$", "");
    private static final long UI_TIMEOUT = Long.getLong("pacos.e2e.uiTimeoutMillis", 60_000L);

    @Test
    void whenCredentialGroupAccessChangesThenIndependentUserSeesOnlyAuthorizedActions() {
        Account admin = account("PACOS_E2E_LOGIN", "PACOS_E2E_PASSWORD");
        Account member = account("PACOS_E2E_MEMBER_LOGIN", "PACOS_E2E_MEMBER_PASSWORD");
        assertNotEquals(admin.login(), member.login());
        String suffix = UUID.randomUUID().toString();
        String role = "QA VAULT " + suffix.toUpperCase(Locale.ROOT);
        String credential = "QA credential " + suffix;

        try (Playwright playwright = Playwright.create();
             Browser browser = playwright.chromium().launch(new BrowserType.LaunchOptions()
                     .setHeadless(!Boolean.getBoolean("pacos.e2e.headed")));
             BrowserContext adminContext = context(browser)) {
            Page page = login(adminContext, admin);
            openSettings(page);
            try {
                createRole(page, role);
                assignRole(page, member.login(), role, true);
                openVault(page);
                createCredential(page, credential);
                verifyMember(browser, member, credential, false, false);
                changeGrant(page, credential, role, "ACCESS");
                verifyMember(browser, member, credential, true, false);
                changeGrant(page, credential, role, "MANAGE");
                verifyMember(browser, member, credential, true, true);
                changeGrant(page, credential, role, null);
                verifyMember(browser, member, credential, false, false);
                shareCredential(page, credential);
                verifyMember(browser, member, credential, true, false);
            } catch (RuntimeException | AssertionError failure) {
                try {
                    cleanup(browser, admin, member, role, credential);
                } catch (RuntimeException | AssertionError cleanupFailure) {
                    failure.addSuppressed(cleanupFailure);
                }
                throw failure;
            }
            cleanup(browser, admin, member, role, credential);
        }
    }

    private static BrowserContext context(Browser browser) {
        return browser.newContext(new Browser.NewContextOptions().setViewportSize(1600, 1000));
    }

    private static Page login(BrowserContext context, Account account) {
        Page page = context.newPage();
        page.setDefaultTimeout(UI_TIMEOUT);
        page.navigate(BASE_URL + "/login");
        page.locator("#login-username input").fill(account.login());
        page.locator("#login-password input").fill(account.password());
        button(page, "Log in").click();
        page.waitForURL("**/desktop");
        return page;
    }

    private static void openSettings(Page page) {
        button(page, "Applications").click();
        page.locator(".applications-modal span.title")
                .filter(new Locator.FilterOptions().setHasText("Settings")).click();
    }

    private static void accessTab(Page page, String tab) {
        Locator target = exact(page, tab);
        if (!target.isVisible()) {
            exact(page, "Access management").click();
        }
        target.click();
    }

    private static void createRole(Page page, String role) {
        accessTab(page, "Roles & Permissions");
        button(page, "Add new role").click();
        fill(page, "Name", role);
        fill(page, "Description", "Synthetic credential ACL regression");
        button(page, "Save").click();
        assertThat(exact(page, role)).isVisible();
        rowControl(page, role, "vaadin-button:has(vaadin-icon[src='icons/lock.svg'])").click();
        for (String key : new String[]{"setting.plugin.visible", "setting.tab.credentials.visible"}) {
            Locator checkbox = rowControl(page, key, "vaadin-checkbox");
            if (!checked(checkbox)) {
                checkbox.click();
            }
            assertTrue(checked(checkbox));
        }
        button(page, "Close window").last().click();
    }

    private static void assignRole(Page page, String member, String role, boolean assigned) {
        accessTab(page, "Users");
        rowControl(page, member, "vaadin-button").click();
        Locator checkbox = rowControl(page, role, "vaadin-checkbox");
        if (checked(checkbox) != assigned) {
            checkbox.click();
        }
        assertTrue(checked(checkbox) == assigned);
        button(page, "Close window").last().click();
    }

    private static boolean checked(Locator checkbox) {
        return Boolean.TRUE.equals(checkbox.evaluate("element => element.checked"));
    }

    private static Locator rowControl(Page page, String label, String selector) {
        Locator grid = page.locator("vaadin-grid:visible").last();
        for (int index = 0; index < 60; index++) {
            Object slot = grid.evaluate("""
                    (grid, args) => {
                        const [label, selector] = args;
                        const cell = [...grid.querySelectorAll('vaadin-grid-cell-content')]
                            .find(element => element.textContent.trim() === label && element.assignedSlot);
                        const row = cell?.assignedSlot?.closest('tr');
                        if (!row) return null;
                        for (const slot of row.querySelectorAll('slot')) {
                            for (const node of slot.assignedElements()) {
                                if (node.querySelector(selector)) return node.getAttribute('slot');
                            }
                        }
                        return null;
                    }
                    """, List.of(label, selector));
            if (slot instanceof String value) {
                Locator control = grid.locator("vaadin-grid-cell-content[slot='" + value + "']").locator(selector);
                if (control.isVisible()) {
                    return control;
                }
            }
            grid.evaluate("(grid, index) => grid.scrollToIndex(index)", index);
            page.waitForTimeout(120);
        }
        throw new IllegalStateException("Cannot locate control for grid row " + label);
    }

    private static void openVault(Page page) {
        exact(page, "Credentials").click();
        assertThat(button(page, "Create credential")).isVisible();
    }

    private static void createCredential(Page page, String name) {
        search(page, name);
        button(page, "Create credential").click();
        fill(page, "Name", name);
        fill(page, "Description", "Synthetic credential ACL regression");
        select(page, "Type", "Basic Auth");
        fill(page, "Username", "qa-only");
        fill(page, "Password", UUID.randomUUID().toString());
        button(page, "Create").click();
        assertThat(exact(page, name)).isVisible();
        assertThat(exact(page, "PRIVATE")).isVisible();
    }

    private static void changeGrant(Page page, String name, String role, String permission) {
        search(page, name);
        assertThat(exact(page, name)).isVisible();
        iconAction(page, "settings").click();
        assertThat(button(page, "Grant access")).isVisible();
        Locator revoke = button(page, "Revoke");
        if (revoke.count() == 1) {
            revoke.click();
            assertThat(revoke).hasCount(0);
        }
        if (permission != null) {
            select(page, "Group", role);
            select(page, "Permission", permission);
            button(page, "Grant access").click();
            assertThat(revoke).hasCount(1);
        }
        button(page, "Cancel").click();
        assertThat(button(page, "Grant access")).hasCount(0);
    }

    private static void shareCredential(Page page, String name) {
        search(page, name);
        iconAction(page, "pencil").click();
        assertThat(button(page, "Save")).isVisible();
        select(page, "Visibility", "Shared");
        button(page, "Save").click();
        assertThat(exact(page, "SHARED")).isVisible();
    }

    private static void verifyMember(Browser browser, Account member, String name, boolean visible, boolean manageable) {
        try (BrowserContext context = context(browser)) {
            Page page = login(context, member);
            openSettings(page);
            openVault(page);
            search(page, name);
            assertThat(exact(page, name)).hasCount(visible ? 1 : 0);
            assertThat(button(page, "Delete credential")).hasCount(manageable ? 1 : 0);
            assertThat(iconAction(page, "pencil")).hasCount(manageable ? 1 : 0);
            assertThat(iconAction(page, "settings")).hasCount(manageable ? 1 : 0);
        }
    }

    private static void cleanup(Browser browser, Account admin, Account member, String role, String name) {
        try (BrowserContext context = context(browser)) {
            Page page = login(context, admin);
            openSettings(page);
            openVault(page);
            search(page, name);
            if (exact(page, name).count() == 1) {
                button(page, "Delete credential").click();
                button(page, "Delete").click();
                exact(page, name).waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.HIDDEN));
            }
            accessTab(page, "Roles & Permissions");
            if (exact(page, role).count() == 1) {
                assignRole(page, member.login(), role, false);
                accessTab(page, "Roles & Permissions");
                rowControl(page, role, "vaadin-button:has(vaadin-icon[src='icons/trash.svg'])").click();
                button(page, "Yes, remove").click();
                exact(page, role).waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.HIDDEN));
            }
        }
    }

    private static Locator iconAction(Page page, String icon) {
        return page.locator("vaadin-grid-cell-content:visible vaadin-button:visible")
                .filter(new Locator.FilterOptions().setHas(page.locator("vaadin-icon[src='icons/" + icon + ".svg']")));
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

    private static void fill(Page page, String label, String value) {
        Locator field = page.getByLabel(label, new Page.GetByLabelOptions().setExact(true));
        field.fill(value);
        field.press("Tab");
    }

    private static void select(Page page, String label, String value) {
        page.getByLabel(label, new Page.GetByLabelOptions().setExact(true)).click();
        page.locator("vaadin-combo-box-item:visible")
                .filter(new Locator.FilterOptions().setHasText(value)).click();
    }

    private static Locator button(Page page, String name) {
        return page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName(name).setExact(true))
                .filter(new Locator.FilterOptions().setVisible(true));
    }

    private static Locator exact(Page page, String value) {
        return page.getByText(value, new Page.GetByTextOptions().setExact(true))
                .filter(new Locator.FilterOptions().setVisible(true));
    }

    private static Account account(String loginKey, String passwordKey) {
        return new Account(requiredEnvironment(loginKey), requiredEnvironment(passwordKey));
    }

    private static String requiredEnvironment(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Missing required test environment variable " + name);
        }
        return value;
    }

    private record Account(String login, String password) {
    }
}
