package org.pacos.e2e;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

import com.microsoft.playwright.Browser;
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
            configure(firstPage);
            configure(secondPage);
            for (int cycle = 1; cycle <= 4; cycle++) {
                await(exchange.resolve(cycle + "-ready"));
                if (cycle == 1) {
                    firstPage.navigate(url + "/desktop");
                    secondPage.navigate(url + "/desktop");
                }
                System.out.println("START CYCLE " + cycle);
                openProxy(firstPage);
                header(firstPage, "Proxy").locator("..").locator("..").locator(".btn-close").click();
                header(firstPage, "Proxy").waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.HIDDEN));
                System.out.println("PROXY WINDOW CLOSED");
                openProxy(firstPage);
                openProxy(secondPage);
                Files.createFile(exchange.resolve(cycle + "-opened"));
                await(exchange.resolve(cycle + "-removed"));
                awaitWindowRemoved(firstPage);
                awaitWindowRemoved(secondPage);
                if (cycle < 4) {
                    verifyRemoved(firstPage);
                    verifyRemoved(secondPage);
                }
                Files.createFile(exchange.resolve(cycle + "-confirmed"));
                System.out.println("BROWSER PROXY CYCLE " + cycle + " COMPLETE");
            }
            await(exchange.resolve("4-done"));
            verifyRemoved(firstPage);
            verifyRemoved(secondPage);
            Files.createFile(exchange.resolve("4-done-confirmed"));
            System.out.println("BROWSER PROXY SUCCESS");
        } catch (Exception | AssertionError failure) {
            Files.writeString(exchange.resolve("failed"), failure.toString());
            throw failure;
        }
    }

    private static void configure(Page page) {
        page.setDefaultTimeout(TIMEOUT.toMillis());
        page.setViewportSize(1440, 1000);
        page.onPageError(error -> System.err.println("PAGE ERROR: " + error));
        page.onResponse(response -> {
            if (response.status() >= 400) {
                System.err.println("HTTP " + response.status() + ": " + response.url());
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
        return page.locator(".header-label").filter(new Locator.FilterOptions().setHasText(title));
    }

    private static Locator findApplication(Page page, String title) {
        applications(page).click();
        page.locator(".applications-modal vaadin-text-field.search-filter input").fill(title);
        return page.locator(".applications-modal span.title").filter(new Locator.FilterOptions().setHasText(title));
    }

    private static void openProxy(Page page) {
        findApplication(page, "Proxy").click();
        header(page, "Proxy").waitFor();
        page.locator(".pacos-workbench").waitFor();
        page.locator(".pacos-workbench vaadin-grid").first().waitFor();
        System.out.println("PROXY WINDOW OPEN: " + page.url());
    }

    private static void awaitWindowRemoved(Page page) {
        header(page, "Proxy").waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.HIDDEN));
    }

    private static void verifyRemoved(Page page) {
        findApplication(page, "Proxy").waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.HIDDEN));
        page.locator(".applications-modal vaadin-text-field.search-filter input").fill("Settings");
        page.locator(".applications-modal span.title").filter(new Locator.FilterOptions().setHasText("Settings")).click();
        header(page, "Settings").waitFor();
        header(page, "Settings").locator("..").locator("..").locator(".btn-close").click();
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
