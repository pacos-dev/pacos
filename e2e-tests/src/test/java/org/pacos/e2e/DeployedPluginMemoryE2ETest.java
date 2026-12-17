package org.pacos.e2e;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.WaitForSelectorState;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.parallel.Isolated;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * mvn -pl e2e-tests test \
 *   -Dpacos.e2e.skip=false \
 *   -Dtest=DeployedPluginMemoryE2ETest \
 *   -Dpacos.e2e.memory=true \
 *   -Dpacos.e2e.memory.disposable=true \
 *   -Dpacos.e2e.memory.url=http://localhost:8086 \
 *   -Dpacos.e2e.memory.plugin=Glogg \
 *   -Dpacos.e2e.memory.application=G-Logger \
 *   -Dpacos.e2e.memory.jar=/path/to/glogg.jar \
 *   -Dpacos.e2e.memory.pid=12345 \ //JVM process of the pacos -> not starter
 *   -Dpacos.e2e.memory.cycles=10 \
 *   -Dpacos.e2e.memory.windows=30
 */
@Isolated("Destructive lifecycle test against a disposable local Personal fixture")
@EnabledIfSystemProperty(named = "pacos.e2e.memory", matches = "true")
class DeployedPluginMemoryE2ETest {
    private final String url = required("pacos.e2e.memory.url").replaceAll("/+$", "");
    private final String plugin = required("pacos.e2e.memory.plugin");
    private final String application = required("pacos.e2e.memory.application");
    private final Path archive = Path.of(required("pacos.e2e.memory.jar")).toAbsolutePath();
    private final String pid = required("pacos.e2e.memory.pid");
    private final Path output = Path.of("target", "memory-e2e", plugin.replaceAll("[^A-Za-z0-9_.-]", "_"));
    private final int cycles = Integer.getInteger("pacos.e2e.memory.cycles", 10);
    private final int windows = Integer.getInteger("pacos.e2e.memory.windows", 30);

    @Test
    @SuppressWarnings("java:S2925")
    void whenRepeatPluginLifecycleThenRetiredClassLoadersAreReclaimed() throws Exception {
        assertTrue(Boolean.getBoolean("pacos.e2e.memory.disposable"), "Explicit disposable fixture confirmation required");
        assertTrue(Files.isRegularFile(archive));
        assertTrue(pid.matches("[1-9][0-9]*"));
        assertTrue(cycles > 0 && windows > 0);
        Files.createDirectories(output);
        try (var playwright = Playwright.create(); var browser = playwright.chromium().launch();
             var context = browser.newContext()) {
            var page = context.newPage();
            page.setDefaultTimeout(120_000);
            page.navigate(url + "/desktop");
            page.waitForURL("**/desktop");
            management(page);
            assertThat(pluginCell(page)).hasCount(0);
            close(page);
            Set<String> baseline = snapshot("baseline");
            Set<String> retired = new HashSet<>();
            for (int i = 1; i <= cycles; i++) {
                management(page);
                exact(page, "Upload plugin").click();
                page.locator("vaadin-upload input[type=file]").setInputFiles(archive);
                button(page, "Install plugin").click();
                exact(page, "Plugin management").click();
                status(page, "Plugin is running");
                close(page);
                for (int w = 0; w < windows; w++) {
                    open(page, application);
                    close(page);
                }
                retired.addAll(snapshot("installed-" + i));
                management(page);
                actions(page);
                exact(page, "Turn off").click();
                status(page, "Plugin is disabled");
                snapshot("disabled-" + i);
                actions(page);
                exact(page, "Turn on").click();
                status(page, "Plugin is running");
                retired.addAll(snapshot("enabled-" + i));
                actions(page);
                exact(page, "Uninstall plugin").click();
                assertThat(page.locator("body")).containsText("The plugin will be disabled and removed (only the library)");
                button(page, "Ok").click();
                assertThat(pluginCell(page)).hasCount(0);
                close(page);
                snapshot("removed-" + i);
            }
            retired.removeAll(baseline);
            assertFalse(retired.isEmpty(), "No new plugin classloader observed; verify target PID");
            Set<String> remaining = new HashSet<>();
            for (int i = 0; i < 10; i++) {
                remaining = snapshot("final-" + i);
                remaining.retainAll(retired);
                if (remaining.isEmpty()) {
                    break;
                }
                TimeUnit.SECONDS.sleep(1);
            }
            assertTrue(remaining.isEmpty(), "Retired classloaders remain after GC: " + remaining + "; evidence: " + output);
        }
    }

    private Set<String> snapshot(String name) throws Exception {
        jcmd("GC.run");
        String classes = jcmd("VM.classloader_stats");
        Files.writeString(output.resolve(name + "-classes.txt"), classes);
        Files.writeString(output.resolve(name + "-heap.txt"), jcmd("GC.heap_info"));
        Files.writeString(output.resolve(name + "-hist.txt"), jcmd("GC.class_histogram"));
        Files.writeString(output.resolve(name + "-threads.txt"), jcmd("Thread.print"));
        Set<String> ids = new HashSet<>();
        classes.lines().filter(line -> line.contains("org.pacos.core.component.plugin.manager.runtime.PluginClassLoader"))
                .forEach(line -> ids.add(line.strip().split("\\s+")[2]));
        return ids;
    }

    private String jcmd(String command) throws Exception {
        Path file = Files.createTempFile(output, "jcmd-", ".txt");
        try {
            Process process = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "jcmd").toString(), pid, command)
                    .redirectErrorStream(true).redirectOutput(file.toFile()).start();
            if (!process.waitFor(60, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                fail("jcmd timed out: " + command);
            }
            String result = Files.readString(file);
            assertEquals(0, process.exitValue(), result);
            return result;
        } finally {
            Files.deleteIfExists(file);
        }
    }

    private void management(Page page) {
        open(page, "Settings");
        exact(page, "Plugin management").click();
    }

    private Locator pluginCell(Page page) {
        return page.locator("vaadin-grid-cell-content:visible").filter(new Locator.FilterOptions()
                .setHasText(Pattern.compile("^" + Pattern.quote(plugin) + "(?:\\s|[0-9]|$)")));
    }

    private void status(Page page, String expected) {
        page.waitForCondition(() -> {
            var cells = page.locator("vaadin-grid-cell-content:visible").allTextContents();
            for (int i = 0; i < cells.size(); i++) {
                if (cells.get(i).strip().matches(Pattern.quote(plugin) + "(?:\\s.*|[0-9].*|$)")) {
                    return cells.subList(i + 1, Math.min(i + 4, cells.size())).stream().anyMatch(s -> s.strip().equals(expected));
                }
            }
            return false;
        });
    }

    private void actions(Page page) {
        assertThat(pluginCell(page)).hasCount(1);
        int index = 0;
        boolean found = false;
        for (String cell : page.locator("vaadin-grid-cell-content:visible").allTextContents()) {
            if (cell.strip().matches(Pattern.quote(plugin) + "(?:\\s.*|[0-9].*|$)")) {
                found = true;
            }
            if (cell.strip().startsWith("Actions") && cell.contains("···")) {
                if (found) {
                    page.locator("vaadin-menu-bar-item:visible").filter(new Locator.FilterOptions().setHasText("Actions")).nth(index).click();
                    return;
                }
                index++;
            }
        }
        fail("Plugin action row not found: " + plugin);
    }

    private static void open(Page page, String name) {
        button(page, "Applications").click();
        page.locator(".applications-modal span.title").filter(new Locator.FilterOptions()
                .setHasText(Pattern.compile("^" + Pattern.quote(name) + "$"))).click();
        button(page, "Close window").waitFor();
    }

    private static void close(Page page) {
        var close = button(page, "Close window");
        close.click();
        close.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.HIDDEN));
    }

    private static Locator button(Page page, String name) {
        return page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName(name).setExact(true));
    }

    private static Locator exact(Page page, String name) {
        return page.getByText(name, new Page.GetByTextOptions().setExact(true));
    }

    private static String required(String key) {
        String value = System.getProperty(key);
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Missing property: " + key);
        }
        return value;
    }
}
