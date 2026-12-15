package org.pacos.core;

import java.lang.management.ManagementFactory;
import java.lang.ref.Reference;
import java.lang.ref.WeakReference;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.concurrent.TimeUnit;
import java.util.jar.JarFile;
import java.util.stream.IntStream;

import com.sun.management.HotSpotDiagnosticMXBean;
import com.vaadin.flow.component.ComponentUtil;
import com.vaadin.flow.component.internal.ComponentMetaData;
import org.pacos.base.security.PermissionScope;
import org.pacos.config.property.WorkingDir;
import org.pacos.core.component.installer.service.InstallerService;
import org.pacos.core.component.installer.settings.InstallationMode;
import org.pacos.core.component.installer.settings.InstallerSettings;
import org.pacos.core.component.plugin.dto.PluginDTO;
import org.pacos.core.component.plugin.manager.PluginManager;
import org.pacos.core.component.plugin.manager.PluginResource;
import org.pacos.core.component.plugin.manager.PluginState;
import org.pacos.core.component.plugin.manager.runtime.PluginClassLoader;
import org.pacos.core.component.plugin.manager.type.PluginStatusEnum;
import org.pacos.core.component.plugin.service.PluginInstallService;
import org.pacos.core.component.plugin.service.PluginService;
import org.pacos.core.component.registry.proxy.RegistryProxy;
import org.pacos.core.component.security.repository.PermissionRepository;
import org.pacos.core.component.token.dto.ApiTokenForm;
import org.pacos.core.component.token.repository.ApiTokenRepository;
import org.pacos.core.component.token.service.ApiPermissionCatalog;
import org.pacos.core.component.token.service.ApiTokenService;
import org.pacos.core.component.user.proxy.UserProxyService;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

// The packaged probe waits for external browser markers and nondeterministic classloader collection.
@SuppressWarnings("java:S2925")
public final class PackagedPluginLifecycleProbe {

    private static final String PROXY_PACKAGE = "org.pacos.plugin.proxy.";
    private static final String TOKEN_NAME = "packaged-isolation-test";
    private static final String PROXY_READ = "proxy.api.server.read";

    private PackagedPluginLifecycleProbe() {
    }

    public static void main(String[] args) throws Exception {
        Path workingDirectory = Path.of(System.getProperty("workingDir")).toAbsolutePath().normalize();
        Path sourceJar = Path.of(System.getProperty("pacos.test.packaged.proxyJar")).toAbsolutePath();
        require(Files.isRegularFile(sourceJar), "Missing bundled Proxy archive");
        require(!Files.exists(workingDirectory.resolve("db")), "Use a fresh working directory");
        require(Files.notExists(workingDirectory.resolve("lib")), "Use a fresh library directory");
        Files.createDirectories(workingDirectory);
        workingDirectory = workingDirectory.toRealPath();
        System.setProperty("workingDir", workingDirectory.toString());
        System.setProperty("-DworkingDir", workingDirectory.toString());
        Files.createDirectories(workingDirectory.resolve("db"));
        require(ComponentMetaData.class.getProtectionDomain().getCodeSource().getLocation()
                .equals(Application.class.getProtectionDomain().getCodeSource().getLocation()), "Engine overlay not loaded");
        require(ComponentUtil.class.getProtectionDomain().getCodeSource().getLocation().toString()
                .contains("flow-server-25.3.9.jar"), "Expected reviewed Flow version");

        try (var context = Application.getSpringApplication().run("--server.address=127.0.0.1", "--server.port=0",
                "--spring.profiles.active=prod", "--vaadin.productionMode=true", "--vaadin.launch-browser=false",
                "--vaadin.live-reload.enabled=false", "--vaadin.useDevServer=false")) {
            runCycles(context, sourceJar);
        }
        System.out.println("PACKAGED PROXY LIFECYCLE SUCCESS");
    }

    private static void runCycles(ConfigurableApplicationContext context, Path sourceJar) throws Exception {
        var installer = context.getBean(InstallerService.class);
        var registry = context.getBean(RegistryProxy.class);
        var settings = new InstallerSettings();
        settings.setInstallationMode(InstallationMode.SINGLE);
        settings.getAdditionalSettings().setAutoUpdateEnabled(false);
        settings.getAdditionalSettings().setSendingErrorLogAllowed(false);
        require(installer.configure(settings, ignored -> { }), "Installation failed");
        require(registry.isInstalled(), "Installation was not persisted");

        var tokens = context.getBean(ApiTokenService.class);
        var token = tokens.createToken(new ApiTokenForm(TOKEN_NAME, LocalDate.now().plusDays(1), false));
        int port = Integer.parseInt(context.getEnvironment().getRequiredProperty("local.server.port"));
        String browserDirectory = System.getProperty("pacos.test.packaged.browser");
        Path browser = browserDirectory == null ? null : Path.of(browserDirectory);
        if (browser != null) {
            var users = context.getBean(UserProxyService.class);
            users.dismissOnboarding(users.loadUserByLogin("admin").orElseThrow().getId());
            if (System.getProperty("pacos.test.packaged.bundles") == null) {
                Files.writeString(browser.resolve("port"), Integer.toString(port));
            }
        }
        var client = HttpClient.newHttpClient();
        var retired = new ArrayList<WeakReference<ClassLoader>>();
        PluginDTO plugin = readPlugin(sourceJar, "proxy");
        try {
            String stressJar = System.getProperty("pacos.test.packaged.sessionStressJar");
            if (stressJar != null) {
                PackagedSessionStressProbe.run(context, sourceJar, Path.of(stressJar), browser);
                return;
            }
            String bundles = System.getProperty("pacos.test.packaged.bundles");
            if (bundles != null) {
                PackagedPluginMatrix.run(context, Path.of(bundles), browser, client, port, token.token());
                return;
            }
            for (int cycle = 1; cycle <= 4; cycle++) {
                retired.add(cycle(context, sourceJar, plugin, client, port, token.token(), browser, cycle));
                System.out.println("PACKAGED PROXY CYCLE " + cycle + " COMPLETE");
            }
            awaitCollection(retired);
            System.out.println("PACKAGED PROXY LOADERS COLLECTED: 4/4");
            browserStep(browser, 4, "done", "done-confirmed");
        } finally {
            tokens.removeToken(token.name());
            Reference.reachabilityFence(context);
        }
    }

    private static WeakReference<ClassLoader> cycle(ConfigurableApplicationContext context, Path sourceJar,
                                                     PluginDTO plugin, HttpClient client, int port, String token, Path browser, int cycle)
            throws Exception {
        var manager = context.getBean(PluginManager.class);
        var service = context.getBean(PluginService.class);
        var state = context.getBean(PluginState.class);
        Path target = WorkingDir.getLibPath().resolve(plugin.toArtifact().getJarPath());
        Files.createDirectories(target.getParent());
        Files.copy(sourceJar, target);
        context.getBean(PluginInstallService.class).savePlugin(plugin);
        require(service.findByArtifactNameAndGroupId(plugin.getArtifactName(), plugin.getGroupId()).size() == 1,
                "Plugin catalog entry not persisted");
        require(manager.startPlugin(plugin).get(120, TimeUnit.SECONDS), "Plugin startup failed");
        require(state.getState(plugin) == PluginStatusEnum.ON, "Plugin not ON");
        WeakReference<ClassLoader> loader = verifyActive(context, client, port, token);
        browserStep(browser, cycle, "ready", "opened");
        manager.uninstallPlugin(plugin).get(120, TimeUnit.SECONDS);
        require(!state.getPlugins().contains(plugin), "Plugin state retained");
        require(service.findByArtifactNameAndGroupId(plugin.getArtifactName(), plugin.getGroupId()).isEmpty(),
                "Plugin catalog entry retained");
        require(Files.notExists(target), "Plugin archive retained");
        require(PluginResource.loadHttpEndpointForPluginName("proxy").isEmpty(), "REST discovery retained");
        require(PluginResource.getAllWindowConfig().stream().noneMatch(config ->
                config.getClass().getName().startsWith(PROXY_PACKAGE)), "Window discovery retained");
        browserStep(browser, cycle, "removed", "confirmed");
        return loader;
    }

    static void browserStep(Path browser, int cycle, String signal, String acknowledgement) throws Exception {
        if (browser == null) {
            return;
        }
        Files.createFile(browser.resolve(cycle + "-" + signal));
        Path marker = browser.resolve(cycle + "-" + acknowledgement);
        Path failed = browser.resolve("failed");
        long deadline = System.nanoTime() + Duration.ofSeconds(150).toNanos();
        while (Files.notExists(marker) && Files.notExists(failed) && System.nanoTime() < deadline) {
            Thread.sleep(100);
        }
        require(Files.notExists(failed), Files.exists(failed) ? Files.readString(failed) : "");
        require(Files.exists(marker), "Browser acknowledgement missing: " + marker);
    }

    static WeakReference<ClassLoader> verifyActive(ConfigurableApplicationContext context, HttpClient client, int port,
                                                    String token) throws Exception {
        var config = PluginResource.getAllWindowConfig().stream()
                .filter(candidate -> candidate.getClass().getName().startsWith(PROXY_PACKAGE)).findFirst().orElseThrow();
        ClassLoader loader = config.getClass().getClassLoader();
        require(loader instanceof PluginClassLoader, "Expected private plugin classloader");
        require(loader.loadClass("org.springframework.context.ApplicationContext").getClassLoader() == loader,
                "Spring not private");
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/plugin/proxy/server"))
                .timeout(Duration.ofSeconds(15)).build();
        var denied = client.send(request, HttpResponse.BodyHandlers.discarding());
        require(denied.statusCode() == 401, "Expected unauthorized request");
        var authorized = HttpRequest.newBuilder(request.uri()).timeout(Duration.ofSeconds(15))
                .header("Authorization", token).build();
        setProxyGrant(context, false);
        var forbidden = client.send(authorized, HttpResponse.BodyHandlers.discarding());
        require(forbidden.statusCode() == 403, "Expected forbidden request without grant: " + forbidden.statusCode());
        setProxyGrant(context, true);
        var response = client.send(authorized, HttpResponse.BodyHandlers.ofString());
        require(response.statusCode() == 200 && response.body().contains("\"servers\":[]"),
                "Unexpected Proxy REST status: " + response.statusCode());
        var missing = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/plugin/proxy/no-such-route"))
                .timeout(Duration.ofSeconds(15)).header("Authorization", token).build();
        require(client.send(missing, HttpResponse.BodyHandlers.discarding()).statusCode() == 404,
                "Expected missing route");
        return new WeakReference<>(loader);
    }

    private static void setProxyGrant(ConfigurableApplicationContext context, boolean granted) {
        var transaction = new TransactionTemplate(context.getBean("coreTransactionManager", PlatformTransactionManager.class));
        transaction.executeWithoutResult(status -> {
            var token = context.getBean(ApiTokenRepository.class).findForPermissionUpdate(TOKEN_NAME).orElseThrow();
            if (!granted) {
                token.replacePermissions(Set.of());
                return;
            }
            require(context.getBean(ApiPermissionCatalog.class).activeKeys().contains(PROXY_READ),
                    "Proxy permission is not active");
            var permissions = context.getBean(PermissionRepository.class)
                    .findAllByScopeOrderByCategoryAscKeyAsc(PermissionScope.API).stream()
                    .filter(permission -> PROXY_READ.equals(permission.getKey())).collect(Collectors.toSet());
            require(permissions.size() == 1, "Missing registered Proxy read permission");
            token.replacePermissions(permissions);
        });
    }

    static PluginDTO readPlugin(Path archive, String expectedName) throws Exception {
        try (var jar = new JarFile(archive.toFile())) {
            var attributes = jar.getManifest().getMainAttributes();
            var plugin = new PluginDTO();
            plugin.setGroupId(attributes.getValue("Implementation-Group"));
            plugin.setArtifactName(attributes.getValue("Implementation-Title"));
            plugin.setVersion(attributes.getValue("Implementation-Version"));
            plugin.setName(plugin.getArtifactName() + " packaged probe");
            plugin.setAuthor("PacOS");
            require("org.pacos.plugin".equals(plugin.getGroupId()), "Unexpected plugin group");
            require(plugin.getArtifactName() != null && (expectedName == null || expectedName.equals(plugin.getArtifactName())), "Unexpected plugin package");
            require(plugin.getVersion() != null && !plugin.getVersion().isBlank(), "Missing plugin version");
            return plugin;
        }
    }

    static void awaitCollection(List<WeakReference<ClassLoader>> retired) throws Exception {
        long deadline = System.nanoTime() + Duration.ofSeconds(30).toNanos();
        while (retired.stream().anyMatch(reference -> !reference.refersTo(null)) && System.nanoTime() < deadline) {
            System.gc();
            Thread.sleep(100);
        }
        List<Integer> remaining = IntStream.range(0, retired.size())
                .filter(index -> !retired.get(index).refersTo(null)).map(index -> index + 1).boxed().toList();
        if (!remaining.isEmpty()) {
            String heap = System.getProperty("pacos.test.packaged.heap");
            if (heap != null) {
                ManagementFactory.getPlatformMXBean(HotSpotDiagnosticMXBean.class).dumpHeap(heap, true);
            }
        }
        require(remaining.isEmpty(), "Retained isolated classloader cycles: " + remaining);
    }

    static void require(boolean condition, String message) {
        if (!condition) {
            throw new IllegalStateException(message);
        }
    }
}
