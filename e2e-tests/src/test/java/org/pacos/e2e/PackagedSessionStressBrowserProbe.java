package org.pacos.e2e;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.options.WaitForSelectorState;

import static org.pacos.e2e.PackagedProxyBrowserProbe.applications;
import static org.pacos.e2e.PackagedProxyBrowserProbe.await;
import static org.pacos.e2e.PackagedProxyBrowserProbe.awaitWindowRemoved;
import static org.pacos.e2e.PackagedProxyBrowserProbe.closeWindow;
import static org.pacos.e2e.PackagedProxyBrowserProbe.configure;
import static org.pacos.e2e.PackagedProxyBrowserProbe.findApplication;
import static org.pacos.e2e.PackagedProxyBrowserProbe.header;
import static org.pacos.e2e.PackagedProxyBrowserProbe.openPlugin;
import static org.pacos.e2e.PackagedProxyBrowserProbe.requireNoErrors;

public final class PackagedSessionStressBrowserProbe {

    private static final String DATABASE = "Database";
    private static final String PROXY = "Proxy";
    private static final int DISCONNECTED_CONTEXTS = 24;
    private static final int LIVE_CONTEXTS = 8;

    private PackagedSessionStressBrowserProbe() {
    }

    public static void main(String[] args) throws Exception {
        Path exchange = Path.of(args[0]);
        try (var playwright = Playwright.create();
             var browser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true))) {
            await(exchange.resolve("1-ready"));
            String url = "http://127.0.0.1:" + Files.readString(exchange.resolve("port")).strip();
            List<String> errors = new ArrayList<>();
            for (int i = 0; i < DISCONNECTED_CONTEXTS; i++) {
                try (var context = browser.newContext()) {
                    Page page = context.newPage();
                    configure(page, errors);
                    page.navigate(url + "/desktop");
                    applications(page).waitFor();
                    if (i % 6 == 0) {
                        openPlugin(page, DATABASE, exchange);
                    }
                }
            }
            System.out.println("DISCONNECTED CONTEXTS: " + DISCONNECTED_CONTEXTS);
            List<BrowserContext> contexts = new ArrayList<>();
            try {
                for (int i = 0; i < LIVE_CONTEXTS; i++) {
                    var context = browser.newContext();
                    contexts.add(context);
                    Page page = context.newPage();
                    configure(page, errors);
                    page.navigate(url + "/desktop");
                    applications(page).waitFor();
                    openPlugin(page, DATABASE, exchange);
                }
                List<Page> pages = contexts.stream().map(context -> context.pages().getFirst()).toList();
                for (int cycle = 1; cycle <= 3; cycle++) {
                    await(exchange.resolve(cycle + "-ready"));
                    for (int i = 0; i < pages.size(); i++) {
                        Page page = pages.get(i);
                        if (cycle > 1) {
                            tile(page, DATABASE).click();
                            header(page, DATABASE).waitFor();
                        }
                        if (i % 2 == 0) {
                            header(page, DATABASE).locator(".btn-minimize").click();
                        }
                        findApplication(page, DATABASE).waitFor();
                    }
                    Files.createFile(exchange.resolve(cycle + "-opened"));
                    await(exchange.resolve(cycle + "-removed"));
                    for (Page page : pages) {
                        tile(page, DATABASE).waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.HIDDEN));
                        awaitWindowRemoved(page, DATABASE);
                    }
                    Page survivor = pages.getFirst();
                    search(survivor, PROXY);
                    tile(survivor, PROXY).click();
                    header(survivor, PROXY).waitFor();
                    closeWindow(survivor, PROXY);
                    findApplication(survivor, DATABASE).waitFor(
                            new Locator.WaitForOptions().setState(WaitForSelectorState.HIDDEN));
                    requireNoErrors(errors);
                    Files.createFile(exchange.resolve(cycle + "-confirmed"));
                    if (cycle < 3) {
                        await(exchange.resolve(cycle + "-started"));
                        for (Page page : pages) {
                            tile(page, DATABASE).waitFor();
                        }
                        Files.createFile(exchange.resolve(cycle + "-restored"));
                    }
                    System.out.println("BROWSER STRESS CYCLE " + cycle + " CLIENTS " + pages.size() + " COMPLETE");
                }
                await(exchange.resolve("3-done"));
                requireNoErrors(errors);
                Files.createFile(exchange.resolve("3-done-confirmed"));
                System.out.println("BROWSER SESSION STRESS SUCCESS");
            } finally {
                contexts.forEach(BrowserContext::close);
            }
        } catch (Exception | AssertionError failure) {
            Files.writeString(exchange.resolve("failed"), failure.toString());
            throw failure;
        }
    }

    private static void search(Page page, String title) {
        page.locator(".applications-modal vaadin-text-field.search-filter input").fill(title);
    }

    private static Locator tile(Page page, String title) {
        return page.locator(".applications-modal span.title").filter(
                new Locator.FilterOptions().setHasText(title));
    }
}
