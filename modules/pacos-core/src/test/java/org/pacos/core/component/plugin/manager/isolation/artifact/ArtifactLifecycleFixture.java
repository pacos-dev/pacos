package org.pacos.core.component.plugin.manager.isolation.artifact;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.HashSet;
import java.util.Map;

import com.vaadin.flow.server.RequestHandler;

import jakarta.persistence.EntityManagerFactory;
import jakarta.servlet.ServletConfig;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import javax.sql.DataSource;

import com.zaxxer.hikari.HikariDataSource;
import org.flywaydb.core.Flyway;
import org.pacos.base.camunda.ExecutableBlock;
import org.pacos.base.component.setting.SettingTab;
import org.pacos.base.listener.PluginShutdownPreparation;
import org.pacos.base.window.DesktopWindow;
import org.pacos.base.window.config.WindowConfig;
import org.pacos.core.component.plugin.manager.isolation.ArtifactLifecycleProbe;
import org.pacos.core.component.plugin.manager.runtime.PluginExtensions;
import org.vaadin.addons.variablefield.provider.VariableProvider;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.MapPropertySource;
import org.springframework.data.repository.Repository;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.DispatcherServlet;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

public final class ArtifactLifecycleFixture implements ArtifactLifecycleProbe {

    private final AnnotationConfigWebApplicationContext context;
    private final DispatcherServlet dispatcher;
    private final String plugin;

    public ArtifactLifecycleFixture(ServletConfig config, String plugin, Path workingDir,
                                    Map<Class<?>, Object> services) throws Exception {
        this.plugin = plugin;
        context = new AnnotationConfigWebApplicationContext();
        context.setClassLoader(getClass().getClassLoader());
        context.setServletContext(config.getServletContext());
        context.getEnvironment().setActiveProfiles("prod");
        String prefix = plugin + ".datasource.";
        context.getEnvironment().getPropertySources().addFirst(new MapPropertySource("isolatedProbe", Map.of(
                "workingDir", workingDir.toString(),
                prefix + "url", "jdbc:hsqldb:file:" + workingDir.resolve("configuration-db") + ";shutdown=true",
                prefix + "username", "SA",
                prefix + "password", "",
                "logging.file.path.mock", workingDir.resolve("mock.log").toString(),
                "spring.jpa.hibernate.show-sql", "false",
                "spring.jpa.hibernate.generate_statistics", "false")));
        context.addBeanFactoryPostProcessor(factory -> services.forEach(
                (type, service) -> factory.registerSingleton(type.getName(), service)));
        context.register(MvcConfiguration.class);
        context.scan("org.pacos.plugin." + plugin + ".config");
        dispatcher = new DispatcherServlet(context);
        try {
            dispatcher.init(config);
        } catch (Exception | Error failure) {
            try {
                close();
            } catch (RuntimeException cleanupFailure) {
                failure.addSuppressed(cleanupFailure);
            }
            throw failure;
        }
    }

    @Override
    public String inspect() throws Exception {
        var migrations = context.getBeansOfType(Flyway.class);
        if (migrations.isEmpty()) {
            throw new IllegalStateException("No plugin Flyway bean");
        }
        int applied = 0;
        for (Flyway flyway : migrations.values()) {
            flyway.validate();
            applied += flyway.info().applied().length;
        }
        if (applied == 0) {
            throw new IllegalStateException("No applied migrations");
        }
        var pools = context.getBeansOfType(DataSource.class);
        int ownedConnections = 0;
        for (DataSource pool : pools.values()) {
            try (var connection = pool.getConnection()) {
                if (connection.getMetaData().getURL().startsWith("jdbc:hsqldb:")) {
                    if (connection.unwrap(Connection.class).getClass().getClassLoader() != getClass().getClassLoader()) {
                        throw new IllegalStateException("HSQLDB connection is not owned by " + plugin);
                    }
                    ownedConnections++;
                }
            }
        }
        if (ownedConnections == 0 || context.getBeansOfType(EntityManagerFactory.class).isEmpty()) {
            throw new IllegalStateException("Expected private JDBC connection and JPA persistence");
        }
        int repositories = context.getBeansOfType(Repository.class).size();
        if (repositories == 0) {
            throw new IllegalStateException("No JPA repositories discovered");
        }
        return "migrations=" + applied + ", repositories=" + repositories
                + ", connections=" + ownedConnections
                + ", windows=" + context.getBeansOfType(WindowConfig.class).size()
                + ", settings=" + context.getBeansOfType(SettingTab.class).size()
                + ", blocks=" + context.getBeansOfType(ExecutableBlock.class).size()
                + ", routes=" + context.getBean(RequestMappingHandlerMapping.class).getHandlerMethods().size();
    }

    @Override
    public PluginExtensions discoverExtensions() {
        return new PluginExtensions(
                new HashSet<>(context.getBeansOfType(WindowConfig.class).values()),
                new HashSet<>(context.getBeansOfType(SettingTab.class).values()),
                new HashSet<>(context.getBeansOfType(VariableProvider.class).values()),
                new HashSet<>(context.getBeansOfType(RequestHandler.class).values()));
    }

    @Override
    public <T extends WindowConfig> T resolveWindowConfig(Class<T> type) {
        return context.getBean(type);
    }

    @Override
    public DesktopWindow createWindow(WindowConfig config) {
        return context.getAutowireCapableBeanFactory().createBean(config.activatorClass());
    }

    @Override
    public boolean httpConfigured() {
        return !context.getBean(RequestMappingHandlerMapping.class).getHandlerMethods().isEmpty();
    }

    @Override
    public boolean exposesDocumentation(String path) {
        return context.getBean(RequestMappingHandlerMapping.class).getHandlerMethods().keySet().stream()
                .anyMatch(info -> info.getPatternValues().contains(path));
    }

    @Override
    public boolean dispatch(HttpServletRequest request, HttpServletResponse response) throws Exception {
        if (context.getBean(RequestMappingHandlerMapping.class).getHandler(request) == null) {
            return false;
        }
        dispatcher.service(request, response);
        return true;
    }

    @Override
    public String resources() {
        int pools = 0;
        int connections = 0;
        int active = 0;
        int waiting = 0;
        for (HikariDataSource dataSource : context.getBeansOfType(HikariDataSource.class).values()) {
            var metrics = dataSource.getHikariPoolMXBean();
            if (metrics != null) {
                pools++;
                connections += metrics.getTotalConnections();
                active += metrics.getActiveConnections();
                waiting += metrics.getThreadsAwaitingConnection();
            }
        }
        return "pools=" + pools + ", poolConnections=" + connections
                + ", borrowedConnections=" + active + ", waitingForConnection=" + waiting;
    }

    @Override
    public void prepareShutdown() {
        context.getBeansOfType(PluginShutdownPreparation.class).values()
                .forEach(PluginShutdownPreparation::prepareForShutdown);
    }

    @Override
    public void close() {
        try {
            dispatcher.destroy();
        } finally {
            try {
                context.close();
            } finally {
                deregisterOwnedDrivers();
            }
        }
    }

    private void deregisterOwnedDrivers() {
        ClassLoader owner = getClass().getClassLoader();
        for (var driver : DriverManager.drivers().filter(candidate -> candidate.getClass().getClassLoader() == owner).toList()) {
            try {
                DriverManager.deregisterDriver(driver);
            } catch (SQLException failure) {
                throw new IllegalStateException("Could not release plugin JDBC driver", failure);
            }
        }
    }

    @Configuration(proxyBeanMethods = false)
    @EnableWebMvc
    public static class MvcConfiguration {
    }
}
