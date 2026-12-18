package org.pacos.e2e.completion;

import com.microsoft.playwright.Playwright;
import com.vaadin.flow.component.page.AppShellConfigurator;
import com.vaadin.flow.component.page.Push;
import com.vaadin.flow.spring.annotation.EnableVaadin;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

@SpringBootTest(classes = CompletionRpcE2ETest.FixtureApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"vaadin.launch-browser=false"})
@EnabledIfSystemProperty(named = "pacos.e2e.completion", matches = "true")
class CompletionRpcE2ETest {

    @LocalServerPort
    private int port;

    @Test
    void whenProviderCompletesAsynchronouslyThenBrowserReceivesSuggestion() {
        try (var playwright = Playwright.create();
             var browser = playwright.chromium().launch()) {
            var page = browser.newPage();
            page.navigate("http://localhost:" + port + "/completion-fixture");
            var editor = page.locator("#completion-editor .cm-content");
            editor.click();
            editor.press("End");
            editor.press("Control+Space");
            assertThat(page.locator(".cm-tooltip-autocomplete").getByText("orders")).isVisible();
            editor.press("Enter");
            assertThat(editor).hasText("orders");
        }
    }

    @SpringBootApplication(exclude = DataSourceAutoConfiguration.class)
    @EnableVaadin("org.pacos.e2e.completion")
    @Push
    static class FixtureApplication implements AppShellConfigurator {
    }
}
