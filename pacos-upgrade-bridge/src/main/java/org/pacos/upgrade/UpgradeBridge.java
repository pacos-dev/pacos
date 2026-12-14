package org.pacos.upgrade;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.List;
import java.util.function.Consumer;
import java.util.jar.JarFile;

import javax.sql.DataSource;

import com.google.gson.Gson;
import org.apache.commons.logging.Log;
import org.pacos.config.jdbc.DataSourceLoader;
import org.pacos.config.property.WorkingDir;
import org.pacos.config.repository.PomDependencyResolver;
import org.pacos.config.repository.data.AppArtifact;
import org.pacos.config.repository.data.ModuleConfiguration;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.logging.DeferredLogFactory;
import org.springframework.core.env.ConfigurableEnvironment;

/** Activates the target module set before the legacy engine creates its Spring context. */
public final class UpgradeBridge implements EnvironmentPostProcessor {
    private final Log log;

    public UpgradeBridge(DeferredLogFactory logFactory) {
        this.log = logFactory.getLog(UpgradeBridge.class);
    }

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        boolean restart;
        try {
            restart = promote(DataSourceLoader.load(), UpgradeBridge::stageArtifacts);
        } catch (UpgradeModuleConfiguration.UpgradeDurabilityException failure) {
            throw failure;
        } catch (IOException | SQLException | RuntimeException e) {
            log.error("PacOS upgrade could not be activated. The bootstrap modules will start and the next "
                    + "restart can retry the upgrade.", e);
            return;
        }
        if (restart) {
            System.exit(0);
        }
    }

    static boolean promote(DataSource dataSource, Consumer<List<AppArtifact>> stage) throws IOException, SQLException {
        ModuleConfiguration target = loadTarget();
        UpgradeModuleConfiguration modules = new UpgradeModuleConfiguration(dataSource);
        if (!modules.isPending(target.version())) {
            return false;
        }
        stage.accept(target.modules());
        return modules.activate(target);
    }

    static ModuleConfiguration loadTarget() throws IOException {
        try (InputStream input = UpgradeBridge.class.getResourceAsStream("/META-INF/pacos/upgrade-target.json")) {
            if (input == null) {
                throw new IOException("Missing PacOS upgrade target manifest");
            }
            return new Gson().fromJson(new InputStreamReader(input, StandardCharsets.UTF_8), ModuleConfiguration.class);
        }
    }

    private static void stageArtifacts(List<AppArtifact> modules) {
        PomDependencyResolver.resolve(modules);
        for (AppArtifact module : modules) {
            try (JarFile jar = new JarFile(WorkingDir.getLibPath().resolve(module.getJarPath()).toFile())) {
                if (jar.getManifest() == null) {
                    throw new IllegalStateException("Missing JAR manifest for " + module);
                }
            } catch (IOException e) {
                throw new IllegalStateException("Cannot read staged PacOS artifact " + module, e);
            }
        }
    }
}
