package org.pacos.e2e;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.options.WaitForSelectorState;

public final class PackagedProxyBrowserProbe {

    private static final Duration TIMEOUT = Duration.ofSeconds(20);

    private PackagedProxyBrowserProbe() {
    }

    public static void main(String[] args) throws Exception {
        Path exchange = Path.of(args[0]);
        try (var playwright = Playwright.create();
             var browser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));
             var first = browser.newContext();
             var second = browser.newContext()) {
            await(exchange.resolve("port"));
            String url = "http://127.0.0.1:" + Files.readString(exchange.resolve("port")).strip();
            var firstPage = first.newPage();
            var secondPage = second.newPage();
            List<String> errors = new ArrayList<>();
            configure(firstPage, errors);
            configure(secondPage, errors);
            List<String> titles = Files.exists(exchange.resolve("titles"))
                    ? Files.readAllLines(exchange.resolve("titles")) : Collections.nCopies(4, "Proxy");
            for (int cycle = 1; cycle <= titles.size(); cycle++) {
                String title = titles.get(cycle - 1);
                await(exchange.resolve(cycle + "-ready"));
                if (cycle == 1) {
                    firstPage.navigate(url + "/desktop");
                    secondPage.navigate(url + "/desktop");
                }
                System.out.println("START CYCLE " + cycle);
                Path workspace = Files.createDirectories(exchange.resolve("workspace-" + cycle)).toRealPath();
                openPlugin(firstPage, title, workspace);
                closeWindow(firstPage, title);
                System.out.println("PLUGIN WINDOW CLOSED: " + title);
                openPlugin(firstPage, title, workspace);
                openPlugin(secondPage, title, workspace);
                Files.createFile(exchange.resolve(cycle + "-opened"));
                await(exchange.resolve(cycle + "-removed"));
                awaitWindowRemoved(firstPage, title);
                awaitWindowRemoved(secondPage, title);
                if (cycle < titles.size() && cycle != titles.size() / 2) {
                    verifyRemoved(firstPage, title);
                    verifyRemoved(secondPage, title);
                    Path survivor = exchange.resolve(cycle + "-survivor");
                    if (Files.exists(survivor)) {
                        String survivorTitle = Files.readString(survivor).strip();
                        openPlugin(firstPage, survivorTitle, workspace);
                        closeWindow(firstPage, survivorTitle);
                    }
                }
                requireNoErrors(errors);
                Files.createFile(exchange.resolve(cycle + "-confirmed"));
                System.out.println("BROWSER CYCLE " + cycle + " " + title + " COMPLETE");
            }
            await(exchange.resolve(titles.size() + "-done"));
            verifyRemoved(firstPage, titles.getLast());
            verifyRemoved(secondPage, titles.getLast());
            requireNoErrors(errors);
            Files.createFile(exchange.resolve(titles.size() + "-done-confirmed"));
            System.out.println("BROWSER MATRIX SUCCESS");
        } catch (Exception | AssertionError failure) {
            Files.writeString(exchange.resolve("failed"), failure.toString());
            throw failure;
        }
    }

    private static void configure(Page page, List<String> errors) {
        page.setDefaultTimeout(TIMEOUT.toMillis());
        page.setViewportSize(1440, 1000);
        page.onPageError(error -> {
            errors.add(error);
            System.err.println("PAGE ERROR: " + error);
        });
        page.onResponse(response -> {
            if (response.status() >= 400) {
                String failure = "HTTP " + response.status() + ": " + response.url();
                System.err.println(failure);
                if (response.status() >= 500 || (response.url().contains("/frontend/css/") || response.url().contains("/frontend/bpmn/") || response.url().contains("/frontend/pacos/"))) {
                    errors.add(failure);
                }
            }
        });
        page.onConsoleMessage(message -> {
            if ("error".equals(message.type())) {
                System.err.println("CONSOLE ERROR: " + message.text());
            }
        });
    }

    private static Locator applications(Page page) {
        return page.locator(".menu-system vaadin-button").filter(new Locator.FilterOptions().setHasText("Applications"));
    }

    private static Locator header(Page page, String title) {
        var headers = page.locator(".pacos-window-header");
        if ("Explorer".equals(title)) {
            return headers.filter(new Locator.FilterOptions().setHas(page.locator(".header-address")));
        }
        String text = "Automata".equals(title) ? "Automata - Isolation workspace" : title;
        return headers.filter(new Locator.FilterOptions().setHas(
                page.locator(".header-label").filter(new Locator.FilterOptions().setHasText(text))));
    }

    private static Locator findApplication(Page page, String title) {
        applications(page).click();
        page.locator(".applications-modal vaadin-text-field.search-filter input").fill(title);
        return page.locator(".applications-modal span.title").filter(new Locator.FilterOptions().setHasText(title));
    }

    private static void openPlugin(Page page, String title, Path workspace) {
        findApplication(page, title).click();
        if ("Automata".equals(title)) {
            page.locator(".w-menu-bar:visible, .pacos-workbench:visible").first().waitFor();
            openAutomataWorkspace(page, workspace);
        }
        try {
            header(page, title).waitFor();
        } catch (RuntimeException failure) {
            System.err.println("VISIBLE HEADERS: " + page.locator(".header-label").allTextContents());
            System.err.println("WINDOW COUNT: " + page.locator(".app-window").count());
            throw failure;
        }
        switch (title) {
            case "Proxy" -> page.locator(".pacos-workbench vaadin-grid:visible").first().waitFor();
            case "API-nity" -> page.locator(".apinity-explorer-empty:visible, .apinity-tree:visible").first().waitFor();
            case "Database" -> page.locator(".database-explorer:visible").waitFor();
            case "Mock servers" -> page.locator(".mockserver-explorer-toolbar:visible").waitFor();
            case "Explorer" -> page.locator("vaadin-grid:visible").first().waitFor();
            case "G-Logger" -> page.locator(".glogg-window-content .glogg-path-field").waitFor();
            case "Automata" -> page.locator(".pacos-workbench:visible").first().waitFor();
            default -> { }
        }
        System.out.println("PLUGIN WINDOW OPEN: " + title);
    }

    private static void openAutomataWorkspace(Page page, Path workspace) {
        var workspaceMenu = page.locator(".w-menu-bar:visible");
        if (!workspaceMenu.isVisible()) {
            return;
        }
        var item = page.locator(".w-btn .w-cen").filter(new Locator.FilterOptions().setHasText("Isolation workspace"));
        if (!item.isVisible()) {
            workspaceMenu.locator("vaadin-button").first().click();
            page.locator("vaadin-text-field[placeholder='Project name'] input").fill("Isolation workspace");
            page.locator("vaadin-text-field.pacos-file-picker-field input").fill(workspace.toString());
            page.getByText("Create", new Page.GetByTextOptions().setExact(true)).click();
            item.waitFor();
        }
        item.click();
        page.locator(".pacos-workbench:visible").first().waitFor();
    }

    private static void closeWindow(Page page, String title) {
        header(page, title).locator(".btn-close").click();
        awaitWindowRemoved(page, title);
    }

    private static void requireNoErrors(List<String> errors) {
        if (!errors.isEmpty()) {
            throw new IllegalStateException("Browser failures: " + errors);
        }
    }

    private static void awaitWindowRemoved(Page page, String title) {
        header(page, title).waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.HIDDEN));
    }

    private static void verifyRemoved(Page page, String title) {
        findApplication(page, title).waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.HIDDEN));
        page.locator(".applications-modal vaadin-text-field.search-filter input").fill("Settings");
        page.locator(".applications-modal span.title").filter(new Locator.FilterOptions().setHasText("Settings")).click();
        header(page, "Settings").waitFor();
        header(page, "Settings").locator(".btn-close").click();
        header(page, "Settings").waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.HIDDEN));
    }

    private static void await(Path marker) throws Exception {
        long deadline = System.nanoTime() + Duration.ofSeconds(150).toNanos();
        while (Files.notExists(marker) && System.nanoTime() < deadline) {
            Thread.sleep(100);
        }
        if (Files.notExists(marker)) {
            throw new IllegalStateException("Missing marker: " + marker);
        }
    }
}
