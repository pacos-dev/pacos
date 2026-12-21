package org.pacos.e2e;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.PlaywrightException;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.WaitForSelectorState;
import com.vaadin.flow.server.VaadinSession;
import java.io.IOException;
import java.lang.ref.WeakReference;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.jar.JarFile;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.condition.DisabledIfSystemProperty;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.parallel.Isolated;
import org.pacos.base.session.UserDTO;
import org.pacos.base.session.UserSession;
import org.pacos.config.property.ApplicationProperties;
import org.pacos.config.property.WorkingDir;
import org.pacos.config.repository.RepositoryClient;
import org.pacos.config.repository.data.AppArtifact;
import org.pacos.config.repository.data.AppRepository;
import org.pacos.core.component.dock.service.DockService;
import org.pacos.core.component.installer.service.InstallerService;
import org.pacos.core.component.installer.service.ProgressUpdateListener;
import org.pacos.core.component.installer.settings.InstallationMode;
import org.pacos.core.component.installer.settings.InstallerSettings;
import org.pacos.core.component.plugin.dto.PluginDTO;
import org.pacos.core.component.plugin.manager.PluginManager;
import org.pacos.core.component.plugin.manager.PluginResource;
import org.pacos.core.component.plugin.manager.PluginState;
import org.pacos.core.component.plugin.manager.type.PluginStatusEnum;
import org.pacos.core.component.plugin.service.PluginInstallService;
import org.pacos.core.component.plugin.service.PluginService;
import org.pacos.core.component.registry.proxy.RegistryProxy;
import org.pacos.core.component.registry.service.RegistryName;
import org.pacos.core.component.user.proxy.UserProxyService;
import org.pacos.core.component.user.service.UserForm;
import org.pacos.core.config.session.UserSessionService;
import org.pacos.core.system.view.login.LoginForm;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Isolated("The application bootstrap uses JVM-wide system properties and a file-backed database.")
@SpringBootTest(
        classes = E2ETestApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "spring.profiles.active=test",
                "vaadin.launch-browser=false"
        }
)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class InstallerContextE2ETest {

    private static final long UI_TIMEOUT_MILLIS = Long.getLong("pacos.e2e.uiTimeoutMillis", 60_000L);
    private static final long PLUGIN_TIMEOUT_MILLIS = Long.getLong("pacos.e2e.pluginTimeoutMillis", 120_000L);

    private static final MockPluginRepository pluginRepository = new MockPluginRepository();
    private static final Path tempDir = createTemporaryWorkingDirectory();
    private static String originalWorkingDirArgument;
    private static String originalWorkingDir;

    static {
        originalWorkingDirArgument = System.getProperty("-DworkingDir");
        originalWorkingDir = System.getProperty("workingDir");
        ApplicationProperties.reloadProperties();
        System.setProperty("-DworkingDir", tempDir.toString());
        System.setProperty("workingDir", tempDir.toString());
        WorkingDir.initialize();
        try {
            Files.createDirectories(tempDir.resolve("db"));
        } catch (IOException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    @LocalServerPort
    private int port;

    @Autowired
    private InstallerService installerService;

    @Autowired
    private RegistryProxy registryProxy;

    @Autowired
    private UserProxyService userProxyService;

    @Autowired
    private DockService dockService;

    @Autowired
    private UserSessionService userSessionService;

    @Autowired
    private PluginInstallService pluginInstallService;

    @Autowired
    private PluginService pluginService;

    @Autowired
    private PluginManager pluginManager;

    @Autowired
    private PluginState pluginState;

    @DynamicPropertySource
    static void registerIsolatedDatabase(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url",
                () -> "jdbc:hsqldb:" + tempDir.resolve("db/pacos.db") + ";shutdown=true");
    }

    @AfterAll
    static void restoreWorkingDirectoryProperties() {
        pluginRepository.close();
        ApplicationProperties.reloadProperties();
        restoreSystemProperty("-DworkingDir", originalWorkingDirArgument);
        restoreSystemProperty("workingDir", originalWorkingDir);
    }

    @Test
    @Order(1)
    @DisabledIfSystemProperty(named = "pacos.e2e.browser", matches = "true")
    void whenInstallerServiceConfiguresSingleModeThenInstallationIsPersistedInApplicationContext() {
        InstallerSettings settings = new InstallerSettings();
        settings.setInstallationMode(InstallationMode.SINGLE);
        settings.getAdditionalSettings().setRegistrationEnabled(false);
        settings.getAdditionalSettings().setGuestAccountEnabled(true);
        settings.getAdditionalSettings().setSendingErrorLogAllowed(false);
        settings.getAdditionalSettings().setAutoUpdateEnabled(false);

        List<Double> progressUpdates = new ArrayList<>();
        ProgressUpdateListener listener = progressUpdates::add;

        assertTrue(installerService.configure(settings, listener));

        assertTrue(registryProxy.isInstalled());
        assertTrue(registryProxy.isSingleMode());
        assertTrue(registryProxy.isGuestMode());
        assertFalse(registryProxy.isRegistrationPanelEnabled());
        assertEquals("false", registryProxy.readRegistryOrDefault(RegistryName.LOG_PERMISSION, "missing"));
        assertEquals("false", registryProxy.readRegistryOrDefault(RegistryName.AUTO_UPDATE_ENABLED, "missing"));
        assertEquals(List.of(0.65, 0.70, 0.95, 1.0), progressUpdates);

        UserDTO admin = userProxyService.loadUserByLogin("admin").orElseThrow();
        assertTrue(userProxyService.loadUserByLogin("guest").isPresent());
        assertFalse(dockService.findByUserIdOrderByOrderNum(admin.getId()).isEmpty());
    }

    @Test
    @Order(2)
    void whenHttpClientOpensApplicationThenEndpointRespondsSuccessfully()
            throws IOException, InterruptedException {
        HttpClient client = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NORMAL)
                .connectTimeout(Duration.ofMillis(UI_TIMEOUT_MILLIS))
                .build();
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/"))
                .timeout(Duration.ofMillis(UI_TIMEOUT_MILLIS))
                .GET()
                .build();

        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());

        assertTrue(response.statusCode() < 400, () -> "Expected successful HTTP response from "
                + request.uri() + ", observed " + response.statusCode());
        assertFalse(response.body().isBlank(), () -> "Expected a response body from " + response.uri());
    }

    @Test
    @Order(3)
    @EnabledIfSystemProperty(named = "pacos.e2e.browser", matches = "true")
    void whenUserInstallsApplicationLogsInAndLogsOutThenBrowserFlowCompletes() {
        try (Playwright playwright = Playwright.create()) {
            boolean headed = Boolean.getBoolean("pacos.e2e.headed");
            long slowMo = Long.getLong("pacos.e2e.slowMo", headed ? 250L : 0L);
            Browser browser = playwright.chromium().launch(
                    new BrowserType.LaunchOptions().setHeadless(!headed).setSlowMo(slowMo));
            try {
                Page page = newBrowserPage(browser);
                logStep("Navigate to the installer and expect a successful HTTP response");
                var response = page.navigate("http://127.0.0.1:" + port + "/install");

                assertNotNull(response);
                assertTrue(response.status() < 400);

                logStep("Installer wizard: find Next, select Group mode, and continue");
                page.getByRole(AriaRole.BUTTON,
                        new Page.GetByRoleOptions().setName("Next")).click();
                page.getByText("Group", new Page.GetByTextOptions().setExact(true)).click();
                page.getByRole(AriaRole.BUTTON,
                        new Page.GetByRoleOptions().setName("Next")).click();

                logStep("Group setup: find Login, Password and Repeat password, then Finish configuration");
                page.getByLabel("Login", new Page.GetByLabelOptions().setExact(true)).fill("admin-e2e");
                page.getByLabel("Password", new Page.GetByLabelOptions().setExact(true)).fill("E2e-admin-password-2026!");
                page.getByLabel("Repeat password", new Page.GetByLabelOptions().setExact(true)).fill("E2e-admin-password-2026!");
                page.getByRole(AriaRole.BUTTON,
                        new Page.GetByRoleOptions().setName("Next")).click();

                page.getByRole(AriaRole.BUTTON,
                        new Page.GetByRoleOptions().setName("Finish configuration").setExact(true)).click();

                logStep("Wait for the installer to redirect to /login");
                page.waitForURL("**/login");
                page.navigate("http://127.0.0.1:" + port + "/login");
                userProxyService.dismissOnboarding(userProxyService.loadUserByLogin("admin-e2e").orElseThrow().getId());

                logStep("Find login inputs and Log in; expect redirect to /desktop");
                var username = page.locator("#login-username input");
                var password = page.locator("#login-password input");
                username.fill("admin-e2e");
                username.press("Tab");
                password.fill("E2e-admin-password-2026!");
                password.press("Tab");
                page.getByRole(AriaRole.BUTTON,
                        new Page.GetByRoleOptions().setName("Log in").setExact(true)).click();
                page.waitForURL("**/desktop");

                var applicationsButton = page.locator(".menu-system vaadin-button")
                        .filter(new Locator.FilterOptions().setHasText("Applications"));

                logStep("Open Applications, find App center, and add the isolated Maven repository");
                applicationsButton.click();
                page.locator(".applications-modal vaadin-text-field.search-filter input").fill("App center");
                page.locator(".applications-modal span.title")
                        .filter(new Locator.FilterOptions().setHasText("App center")).click();
                page.getByRole(AriaRole.BUTTON,
                        new Page.GetByRoleOptions().setName("Add repository").setExact(true)).click();
                page.getByLabel("Repository name", new Page.GetByLabelOptions().setExact(true)).fill("Test repository");
                page.getByLabel("Maven repository URL", new Page.GetByLabelOptions().setExact(true)).fill(pluginRepository.url());
                page.getByRole(AriaRole.BUTTON,
                        new Page.GetByRoleOptions().setName("Add").setExact(true)).click();

                logStep("Find Skeleton app and its Install button; expect Installed on the same row");
                var skeletonRow = page.locator(".m-info")
                        .filter(new Locator.FilterOptions().setHasText("Skeleton app"));
                skeletonRow.getByRole(AriaRole.BUTTON,
                        new Locator.GetByRoleOptions().setName("Install").setExact(true)).click();
                skeletonRow.getByText("Installed", new Locator.GetByTextOptions().setExact(true))
                        .waitFor(new Locator.WaitForOptions().setTimeout(PLUGIN_TIMEOUT_MILLIS));

                PluginDTO installedSkeleton = new PluginDTO();
                installedSkeleton.setGroupId("org.pacos.plugin");
                installedSkeleton.setArtifactName("skeleton");
                installedSkeleton.setVersion("3.1");
                logStep("Wait for skeleton runtime state ON");
                try {
                    page.waitForCondition(() -> {
                        var state = pluginState.getState(installedSkeleton);
                        return state == PluginStatusEnum.ON || state == PluginStatusEnum.ERROR;
                    }, new Page.WaitForConditionOptions().setTimeout(PLUGIN_TIMEOUT_MILLIS));
                } catch (PlaywrightException failure) {
                    throw new AssertionError("Expected skeleton runtime state ON, observed "
                            + pluginState.getState(installedSkeleton), failure);
                }
                assertEquals(PluginStatusEnum.ON, pluginState.getState(installedSkeleton), "Skeleton runtime state");

                logStep("Find ToDo list in Applications and wait for its window header");
                applicationsButton.click();
                page.locator("vaadin-text-field[placeholder=\"Find application\"] input").fill("ToDo list");
                page.locator(".applications-modal span.title")
                        .filter(new Locator.FilterOptions().setHasText("ToDo list")).click();
                page.locator(".header-label").filter(new Locator.FilterOptions().setHasText("ToDo list")).waitFor();

                logStep("Find Settings, Plugin management, and the Uninstall plugin action");
                applicationsButton.click();
                page.locator(".applications-modal vaadin-text-field.search-filter input").fill("Settings");
                page.locator(".applications-modal span.title").filter(new Locator.FilterOptions().setHasText("Settings")).waitFor();
                page.locator(".applications-modal span.title").filter(new Locator.FilterOptions().setHasText("Settings")).click();
                var pluginManagementItem = page.locator("vaadin-grid-cell-content")
                        .filter(new Locator.FilterOptions().setHasText("Plugin management"));
                pluginManagementItem.last().waitFor();
                pluginManagementItem.last().click();
                var actionsButton = page.locator("vaadin-grid vaadin-menu-bar vaadin-menu-bar-button:visible");
                boolean opensOverflowMenu = "More options".equals(actionsButton.getAttribute("aria-label"));
                actionsButton.click();
                if (opensOverflowMenu) {
                    page.locator("vaadin-menu-bar-item:visible")
                            .filter(new Locator.FilterOptions().setHasText("Actions")).click();
                }
                page.locator("vaadin-menu-bar-item:visible")
                        .filter(new Locator.FilterOptions().setHasText("Uninstall plugin")).click();
                page.getByText("Are you sure?", new Page.GetByTextOptions().setExact(true)).waitFor();
                page.getByRole(AriaRole.BUTTON,
                        new Page.GetByRoleOptions().setName("Ok").setExact(true)).click();

                logStep("Wait for skeleton to disappear from the plugin registry");
                try {
                    page.waitForCondition(() -> pluginState.getPlugins().stream()
                                    .noneMatch(plugin -> "skeleton".equals(plugin.getArtifactName())),
                            new Page.WaitForConditionOptions().setTimeout(PLUGIN_TIMEOUT_MILLIS));
                } catch (PlaywrightException failure) {
                    throw new AssertionError("Expected skeleton to be absent; registered artifacts: "
                            + pluginState.getPlugins().stream().map(PluginDTO::getArtifactName).toList(), failure);
                }

                logStep("Search Applications for ToDo list and wait for the plugin entry to be hidden");
                applicationsButton.click();
                var applications = page.locator(".applications-modal");
                applications.locator("vaadin-text-field[placeholder=\"Find application\"] input").fill("ToDo list");
                applications.getByText("ToDo list", new Locator.GetByTextOptions().setExact(true))
                        .waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.HIDDEN));

                closeOpenApplicationWindows(page);

                logStep("Find the logout button and confirm Log out");
                page.locator("#logout-button").click();
                page.getByRole(AriaRole.BUTTON,
                        new Page.GetByRoleOptions().setName("Log out")).click();

                logStep("Wait for logout to reach /login or close the Vaadin page");
                try {
                    Page logoutPage = page;
                    page.waitForCondition(() -> logoutPage.isClosed() || logoutPage.url().endsWith("/login"));
                } catch (PlaywrightException failure) {
                    if (!page.isClosed()) {
                        throw failure;
                    }
                }
                if (page.isClosed()) {
                    page = newBrowserPage(browser);
                }

                logStep("Navigate directly to /desktop and expect the login form");
                var protectedResponse = page.navigate("http://127.0.0.1:" + port + "/desktop");
                assertNotNull(protectedResponse);
                page.locator("#login-username").getByRole(AriaRole.TEXTBOX).waitFor();
                assertTrue(page.locator("#login-username").getByRole(AriaRole.TEXTBOX).isVisible(),
                        "Unauthenticated desktop access should show the login form");
            } catch (RuntimeException | AssertionError failure) {
                System.err.println("[E2E] Installer browser flow failed: " + failure.getMessage());
                throw failure;
            } finally {
                browser.close();
            }
        }
    }


    @Test
    @Order(4)
    void whenUserLogsInAndOutThenSessionIsCreatedAndDestroyed() {
        String login = "e2e-login-user";
        String password = "E2e-test-password-2026!";
        if (userProxyService.loadUserByLogin(login).isEmpty()) {
            userProxyService.createAccount(new UserForm(login, password, password));
        }

        VaadinSession previousSession = VaadinSession.getCurrent();
        VaadinSession session = mock(VaadinSession.class);
        Map<Class<?>, Object> attributes = new HashMap<>();
        when(session.getAttribute(UserSession.class)).thenAnswer(invocation ->
                attributes.get(invocation.getArgument(0)));
        doAnswer(invocation -> {
            Class<?> key = invocation.getArgument(0);
            Object value = invocation.getArgument(1);
            if (value == null) {
                attributes.remove(key);
            } else {
                attributes.put(key, value);
            }
            return null;
        }).when(session).setAttribute(org.mockito.ArgumentMatchers.eq(UserSession.class),
                org.mockito.ArgumentMatchers.nullable(UserSession.class));
        VaadinSession.setCurrent(session);
        try {
            assertTrue(userSessionService.initializeSession(new LoginForm(login, password)));
            assertNotNull(session.getAttribute(UserSession.class));
            assertEquals(login, ((UserSession) session.getAttribute(UserSession.class)).getUser().getUserName());

            UserSessionService.logOut();

            assertEquals(null, session.getAttribute(UserSession.class));
            org.mockito.Mockito.verify(session).close();
        } finally {
            VaadinSession.setCurrent(previousSession);
        }
    }

    @Test
    @Order(5)
    void whenPluginIsInstalledUninstalledAndInstalledAgainThenCatalogAndPersistenceStayConsistent() {
        PluginDTO plugin = new PluginDTO();
        plugin.setGroupId("org.pacos.e2e");
        plugin.setArtifactName("lifecycle-test-plugin");
        plugin.setVersion("1.0.0");
        plugin.setName("Lifecycle E2E Test Plugin");
        plugin.setAuthor("PacOS E2E");
        plugin.setRepoUrl("https://example.invalid/repository");

        pluginInstallService.savePlugin(plugin);

        assertEquals(1, pluginService.findByArtifactNameAndGroupId(
                plugin.getArtifactName(), plugin.getGroupId()).size());
        assertTrue(pluginState.getPlugins().contains(plugin));

        pluginManager.removePlugin(plugin);
        pluginService.removePlugin(plugin);

        assertTrue(pluginService.findByArtifactNameAndGroupId(
                plugin.getArtifactName(), plugin.getGroupId()).isEmpty());
        assertFalse(pluginState.getPlugins().contains(plugin));

        pluginInstallService.savePlugin(plugin);

        assertEquals(1, pluginService.findByArtifactNameAndGroupId(
                plugin.getArtifactName(), plugin.getGroupId()).size());
        assertTrue(pluginState.getPlugins().contains(plugin));
    }

    @Test
    @Order(6)
    @DisabledIfSystemProperty(named = "pacos.e2e.browser", matches = "true")
    void whenPluginIsDownloadedFromMockRepositoryThenItStartsAndCanBeUninstalled() throws InterruptedException {
        var repository = new AppRepository("e2e-plugin-repository", pluginRepository.url());
        logStep("Read the isolated plugin catalog; expect only skeleton 3.1");
        var catalog = RepositoryClient.loadPluginList(repository);
        assertEquals(1, catalog.size(), () -> "Expected one skeleton entry; observed "
                + catalog.stream().map(entry -> entry.artifactName() + ":" + entry.version()).toList());
        assertEquals("skeleton", catalog.get(0).artifactName());
        assertEquals("3.1", catalog.get(0).version());

        PluginDTO plugin = new PluginDTO(catalog.get(0));
        plugin.setRepoUrl(pluginRepository.url());
        logStep("Download skeleton 3.1 from the isolated repository and wait for runtime state ON");
        pluginInstallService.downloadAndInstallPluginFromRemote(plugin, repository);

        long deadline = System.nanoTime() + Duration.ofMillis(PLUGIN_TIMEOUT_MILLIS).toNanos();
        PluginStatusEnum status;
        do {
            status = pluginState.getState(plugin);
            if (status == PluginStatusEnum.ON || status == PluginStatusEnum.ERROR) {
                break;
            }
            Thread.sleep(100);
        } while (System.nanoTime() < deadline);

        assertEquals(PluginStatusEnum.ON, status, () -> "Expected skeleton 3.1 to start; plugin error: "
                + plugin.getErrMsg());
        assertTrue(Files.isRegularFile(WorkingDir.getLibPath().resolve(
                new AppArtifact("org.pacos.plugin", "skeleton", "3.1").getJarPath())),
                "The JAR should be downloaded into the isolated PacOS library directory");
        assertEquals(1, pluginService.findByArtifactNameAndGroupId("skeleton", "org.pacos.plugin").size());

        pluginManager.removePlugin(plugin);
        pluginService.removePlugin(plugin);

        assertFalse(pluginState.getPlugins().contains(plugin), "Uninstalled plugin should disappear from runtime Applications");
        assertTrue(pluginService.findByArtifactNameAndGroupId("skeleton", "org.pacos.plugin").isEmpty(),
                "Uninstalled plugin should be removed from the persistent catalog");
    }

    @Test
    @Order(7)
    @EnabledIfSystemProperty(named = "pacos.e2e.proxyJar", matches = ".+")
    @DisabledIfSystemProperty(named = "pacos.e2e.browser", matches = "true")
    void whenProxyIsInstalledAndUninstalledFourTimesThenAllClassLoadersBecomeCollectible() throws Exception {
        Path sourceJar = Path.of(System.getProperty("pacos.e2e.proxyJar")).toAbsolutePath().normalize();
        assertTrue(Files.isRegularFile(sourceJar), "Provide an actual packaged Proxy JAR");
        PluginDTO plugin = readProxyArtifact(sourceJar);

        if (!registryProxy.isInstalled()) {
            InstallerSettings settings = new InstallerSettings();
            settings.setInstallationMode(InstallationMode.SINGLE);
            settings.getAdditionalSettings().setAutoUpdateEnabled(false);
            settings.getAdditionalSettings().setSendingErrorLogAllowed(false);
            assertTrue(installerService.configure(settings, ignored -> { }));
        }

        logStep("Proxy artifact: " + sourceJar + "; SHA-256: " + sha256(sourceJar));
        logStep("JVM: " + Runtime.version() + "; host revision: "
                + System.getProperty("pacos.e2e.hostRevision", "not supplied")
                + "; Proxy revision: " + System.getProperty("pacos.e2e.proxyRevision", "not supplied"));
        logStep("Isolated working directory: " + tempDir);
        assertTrue(pluginService.findByArtifactNameAndGroupId(plugin.getArtifactName(), plugin.getGroupId()).isEmpty());

        List<WeakReference<ClassLoader>> loaders = new ArrayList<>();
        for (int cycle = 1; cycle <= 4; cycle++) {
            loaders.add(installStartAndUninstallProxy(sourceJar, plugin));
            logStep("Completed Proxy unload cycle " + cycle);
        }

        long deadline = System.nanoTime() + Duration.ofSeconds(30).toNanos();
        while (loaders.stream().anyMatch(reference -> !reference.refersTo(null))
                && System.nanoTime() < deadline) {
            System.gc();
            Thread.sleep(100);
        }

        List<Integer> retainedCycles = new ArrayList<>();
        for (int i = 0; i < loaders.size(); i++) {
            if (!loaders.get(i).refersTo(null)) {
                retainedCycles.add(i + 1);
            }
        }
        assertTrue(retainedCycles.isEmpty(), () -> "Old Proxy classloaders retained after bounded GC observation: "
                + retainedCycles + "; PID=" + ProcessHandle.current().pid()
                + "; capture live heap and inspect strong paths to GC roots");
    }

    private WeakReference<ClassLoader> installStartAndUninstallProxy(Path sourceJar, PluginDTO plugin) throws Exception {
        Path target = WorkingDir.getLibPath().resolve(plugin.toArtifact().getJarPath());
        Files.createDirectories(target.getParent());
        Files.copy(sourceJar, target);
        pluginInstallService.savePlugin(plugin);
        assertTrue(pluginManager.startPlugin(plugin).get(PLUGIN_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS),
                "Proxy startup failed");
        assertEquals(PluginStatusEnum.ON, pluginState.getState(plugin));

        WeakReference<ClassLoader> loader = capturePluginClassLoader(plugin);
        assertTrue(pluginManager.stopPlugin(plugin).get(PLUGIN_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS),
                "Proxy shutdown failed");
        assertEquals(PluginStatusEnum.OFF, pluginState.getState(plugin));
        pluginManager.uninstallPlugin(plugin).get(PLUGIN_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS);
        assertFalse(pluginState.getPlugins().contains(plugin));
        assertTrue(pluginService.findByArtifactNameAndGroupId(plugin.getArtifactName(), plugin.getGroupId()).isEmpty());
        assertFalse(Files.exists(target), "Uninstall must delete the installed archive");
        return loader;
    }

    @Test
    @Order(8)
    @EnabledIfSystemProperty(named = "pacos.e2e.skeletonJar", matches = ".+")
    @DisabledIfSystemProperty(named = "pacos.e2e.browser", matches = "true")
    void whenSkeletonIsInstalledAndUninstalledFourTimesThenAllClassLoadersBecomeCollectible() throws Exception {
        Path sourceJar = Path.of(System.getProperty("pacos.e2e.skeletonJar")).toAbsolutePath().normalize();
        assertTrue(Files.isRegularFile(sourceJar), "Provide an actual packaged Skeleton JAR");
        PluginDTO plugin = readSkeletonArtifact(sourceJar);

        if (!registryProxy.isInstalled()) {
            InstallerSettings settings = new InstallerSettings();
            settings.setInstallationMode(InstallationMode.SINGLE);
            settings.getAdditionalSettings().setAutoUpdateEnabled(false);
            settings.getAdditionalSettings().setSendingErrorLogAllowed(false);
            assertTrue(installerService.configure(settings, ignored -> { }));
        }

        logStep("VM soft reference policy: " + java.lang.management.ManagementFactory
                .getPlatformMXBean(com.sun.management.HotSpotDiagnosticMXBean.class)
                .getVMOption("SoftRefLRUPolicyMSPerMB").getValue());
        logStep("Skeleton artifact: " + sourceJar + "; SHA-256: " + sha256(sourceJar));
        logStep("JVM: " + Runtime.version() + "; host revision: "
                + System.getProperty("pacos.e2e.hostRevision", "not supplied")
                + "; Skeleton revision: " + System.getProperty("pacos.e2e.skeletonRevision", "not supplied"));
        logStep("Isolated working directory: " + tempDir);
        assertTrue(pluginService.findByArtifactNameAndGroupId(plugin.getArtifactName(), plugin.getGroupId()).isEmpty());

        List<WeakReference<ClassLoader>> loaders = new ArrayList<>();
        for (int cycle = 1; cycle <= 4; cycle++) {
            loaders.add(installStartAndUninstallSkeleton(sourceJar, plugin));
            logStep("Completed Skeleton unload cycle " + cycle);
        }

        long deadline = System.nanoTime() + Duration.ofSeconds(30).toNanos();
        while (loaders.stream().anyMatch(reference -> !reference.refersTo(null))
                && System.nanoTime() < deadline) {
            System.gc();
            Thread.sleep(100);
        }

        List<Integer> retainedCycles = new ArrayList<>();
        for (int i = 0; i < loaders.size(); i++) {
            if (!loaders.get(i).refersTo(null)) {
                retainedCycles.add(i + 1);
            }
        }
        if (!retainedCycles.isEmpty() && System.getProperty("pacos.e2e.skeletonHeap") != null) {
            java.lang.management.ManagementFactory.getPlatformMXBean(com.sun.management.HotSpotDiagnosticMXBean.class)
                    .dumpHeap(System.getProperty("pacos.e2e.skeletonHeap"), true);
        }
        assertTrue(retainedCycles.isEmpty(), () -> "Old Skeleton classloaders retained after bounded GC observation: "
                + retainedCycles + "; PID=" + ProcessHandle.current().pid()
                + "; capture live heap and inspect strong paths to GC roots");
    }

    private WeakReference<ClassLoader> installStartAndUninstallSkeleton(Path sourceJar, PluginDTO plugin) throws Exception {
        Path target = WorkingDir.getLibPath().resolve(plugin.toArtifact().getJarPath());
        Files.createDirectories(target.getParent());
        Files.copy(sourceJar, target);
        pluginInstallService.savePlugin(plugin);
        assertTrue(pluginManager.startPlugin(plugin).get(PLUGIN_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS),
                "Skeleton startup failed");
        assertEquals(PluginStatusEnum.ON, pluginState.getState(plugin));

        var docs = HttpClient.newHttpClient().send(HttpRequest.newBuilder(
                URI.create("http://localhost:" + port + "/plugin/skeleton/v3/api-docs")).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(200, docs.statusCode(), docs.body());
        assertTrue(docs.body().contains("/plugin/skeleton/alive"));
        WeakReference<ClassLoader> loader = verifySkeletonRuntime(plugin);
        assertTrue(pluginManager.stopPlugin(plugin).get(PLUGIN_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS),
                "Skeleton shutdown failed");
        assertEquals(PluginStatusEnum.OFF, pluginState.getState(plugin));
        pluginManager.uninstallPlugin(plugin).get(PLUGIN_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS);
        assertFalse(pluginState.getPlugins().contains(plugin));
        assertTrue(pluginService.findByArtifactNameAndGroupId(plugin.getArtifactName(), plugin.getGroupId()).isEmpty());
        assertFalse(Files.exists(target), "Uninstall must delete the installed archive");
        return loader;
    }

    private static WeakReference<ClassLoader> capturePluginClassLoader(PluginDTO plugin) {
        PluginResource resource = (PluginResource) ReflectionTestUtils.getField(PluginResource.class, "pluginResource");
        assertNotNull(resource);
        var data = resource.get(plugin);
        assertNotNull(data);
        ClassLoader loader = data.context().getClassLoader();
        assertNotNull(loader);
        assertFalse(loader == PluginResource.class.getClassLoader(), "Expected an independent plugin classloader");
        return new WeakReference<>(loader);
    }

    private static PluginDTO readProxyArtifact(Path sourceJar) throws IOException {
        try (JarFile jar = new JarFile(sourceJar.toFile())) {
            var attributes = jar.getManifest().getMainAttributes();
            assertEquals("org.pacos.plugin", attributes.getValue("Implementation-Group"));
            assertEquals("proxy", attributes.getValue("Implementation-Title"));
            String version = attributes.getValue("Implementation-Version");
            assertNotNull(version);
            assertFalse(version.isBlank());
            PluginDTO plugin = new PluginDTO();
            plugin.setGroupId("org.pacos.plugin");
            plugin.setArtifactName("proxy");
            plugin.setVersion(version);
            plugin.setName("Proxy E2E");
            plugin.setAuthor("PacOS E2E");
            return plugin;
        }
    }

    private static PluginDTO readSkeletonArtifact(Path sourceJar) throws IOException {
        try (JarFile jar = new JarFile(sourceJar.toFile())) {
            var attributes = jar.getManifest().getMainAttributes();
            assertEquals("org.pacos.plugin", attributes.getValue("Implementation-Group"));
            assertEquals("skeleton", attributes.getValue("Implementation-Title"));
            assertNotNull(jar.getJarEntry("META-INF/pacos/plugin-classpath.json"));
            PluginDTO plugin = new PluginDTO();
            plugin.setGroupId("org.pacos.plugin");
            plugin.setArtifactName("skeleton");
            plugin.setVersion(attributes.getValue("Implementation-Version"));
            plugin.setName("Skeleton E2E");
            plugin.setAuthor("PacOS E2E");
            return plugin;
        }
    }

    private static WeakReference<ClassLoader> verifySkeletonRuntime(PluginDTO plugin) throws Exception {
        PluginResource resource = (PluginResource) ReflectionTestUtils.getField(PluginResource.class, "pluginResource");
        assertNotNull(resource);
        var data = resource.get(plugin);
        assertNotNull(data);
        Object runtime = ReflectionTestUtils.getField(data, "runtime");
        assertNotNull(runtime);
        ClassLoader loader = (ClassLoader) ReflectionTestUtils.getField(runtime, "loader");
        assertNotNull(loader);
        Object delegate = ReflectionTestUtils.getField(runtime, "delegate");
        assertNotNull(delegate);
        Object context = ReflectionTestUtils.getField(delegate, "context");
        assertNotNull(context);
        Thread thread = Thread.currentThread();
        ClassLoader previous = thread.getContextClassLoader();
        try {
            thread.setContextClassLoader(loader);
            Class<?> serviceType = loader.loadClass("org.pacos.plugin.skeleton.backend.todo.ToDoService");
            Class<?> dtoType = loader.loadClass("org.pacos.plugin.skeleton.backend.todo.dto.ToDoDTO");
            Object service = context.getClass().getMethod("getBean", Class.class).invoke(context, serviceType);
            Object dto = dtoType.getConstructor().newInstance();
            dtoType.getMethod("setName", String.class).invoke(dto, "V2 lifecycle probe");
            dtoType.getMethod("setUserId", int.class).invoke(dto, 1);
            int id = (int) serviceType.getMethod("saveNewToDo", dtoType).invoke(service, dto);
            dtoType.getMethod("setId", int.class).invoke(dto, id);
            dtoType.getMethod("setName", String.class).invoke(dto, "Updated V2 probe");
            serviceType.getMethod("updateToDo", dtoType).invoke(service, dto);
            var rows = (List<?>) serviceType.getMethod("loadForUser", int.class).invoke(service, 1);
            assertTrue(rows.contains(dto));
            serviceType.getMethod("removeToDo", dtoType).invoke(service, dto);
            assertFalse(((List<?>) serviceType.getMethod("loadForUser", int.class).invoke(service, 1)).contains(dto));
        } finally {
            thread.setContextClassLoader(previous);
        }
        return new WeakReference<>(loader);
    }

    private static String sha256(Path path) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (var stream = new DigestInputStream(Files.newInputStream(path), digest)) {
            stream.transferTo(java.io.OutputStream.nullOutputStream());
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    private static Page newBrowserPage(Browser browser) {
        Page page = browser.newPage();
        page.setDefaultTimeout(UI_TIMEOUT_MILLIS);
        page.setDefaultNavigationTimeout(PLUGIN_TIMEOUT_MILLIS);
        page.onFrameNavigated(frame -> {
            if (frame == page.mainFrame()) {
                logStep("Observed navigation to " + frame.url());
            }
        });
        page.onPageError(error -> System.err.println("[E2E pageerror] " + error));
        page.onConsoleMessage(message -> {
            if ("error".equalsIgnoreCase(message.type())) {
                System.err.println("[E2E console error] " + message.text());
            }
        });
        page.onResponse(response -> {
            if (response.status() >= 400) {
                System.err.println("[E2E HTTP " + response.status() + "] " + response.url());
            }
        });
        return page;
    }

    private static void logStep(String message) {
        System.out.println("[E2E] " + message);
    }

    private static void closeOpenApplicationWindows(Page page) {
        // More than one modeless window can remain open (e.g. Skeleton app and Settings).
        // Close the full collection instead of using a strict-mode locator as a singleton.
        var openDialogs = page.locator("vaadin-dialog[opened]");
        openDialogs.evaluateAll("dialogs => dialogs.forEach(dialog => { dialog.opened = false; })");
        page.locator("vaadin-dialog[opened]").first().waitFor(
                new Locator.WaitForOptions()
                        .setState(WaitForSelectorState.HIDDEN));
    }

    private static Path createTemporaryWorkingDirectory() {
        try {
            return Files.createTempDirectory("pacos-e2e-");
        } catch (IOException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private static void restoreSystemProperty(String name, String value) {
        if (value == null) {
            System.clearProperty(name);
        } else {
            System.setProperty(name, value);
        }
    }
}
