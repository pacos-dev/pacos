package org.pacos.core.component.plugin.manager.isolation.artifact;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;

import jakarta.servlet.ServletConfig;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import javax.sql.DataSource;

import org.pacos.base.component.setting.SettingTab;
import org.pacos.base.listener.PluginShutdownPreparation;
import org.pacos.base.window.config.WindowConfig;
import org.pacos.core.component.plugin.manager.isolation.ProxyArtifactRuntimeProbe;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.MapPropertySource;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.DispatcherServlet;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

public final class ProxyArtifactRuntimeFixture implements ProxyArtifactRuntimeProbe {

    private final AnnotationConfigWebApplicationContext context;
    private final DispatcherServlet dispatcher;
    private final boolean privateJdbc;

    public ProxyArtifactRuntimeFixture(ServletConfig config, String jdbcUrl, Map<Class<?>, Object> services, boolean privateJdbc)
            throws Exception {
        this.privateJdbc = privateJdbc;
        context = new AnnotationConfigWebApplicationContext();
        context.setClassLoader(getClass().getClassLoader());
        context.setServletContext(config.getServletContext());
        context.getEnvironment().setActiveProfiles("prod");
        context.getEnvironment().getPropertySources().addFirst(new MapPropertySource("isolatedProbe",
                Map.of("proxy.datasource.url", jdbcUrl, "proxy.datasource.username", "SA",
                        "proxy.datasource.password", "")));
        context.addBeanFactoryPostProcessor(factory -> services.forEach(
                (type, service) -> factory.registerSingleton(type.getName(), service)));
        context.register(MvcConfiguration.class);
        context.scan("org.pacos.plugin.proxy.config");
        dispatcher = new DispatcherServlet(context);
        try {
            dispatcher.init(config);
            verifyJdbcOwnership();
        } catch (Exception | Error failure) {
            try {
                close();
            } catch (RuntimeException cleanupFailure) {
                failure.addSuppressed(cleanupFailure);
            }
            throw failure;
        }
    }

    private void verifyJdbcOwnership() throws SQLException {
        if (privateJdbc) {
            try (var connection = context.getBean("moduleProxyDataSource", DataSource.class).getConnection()) {
                if (connection.unwrap(Connection.class).getClass().getClassLoader() != getClass().getClassLoader()) {
                    throw new IllegalStateException("Expected private JDBC connection implementation");
                }
            }
        }
    }

    @Override
    public List<WindowConfig> windows() {
        return List.copyOf(context.getBeansOfType(WindowConfig.class).values());
    }

    @Override
    public List<SettingTab> settings() {
        return List.copyOf(context.getBeansOfType(SettingTab.class).values());
    }

    @Override
    public void dispatch(HttpServletRequest request, HttpServletResponse response) throws Exception {
        dispatcher.service(request, response);
    }

    @Override
    public void seedConfiguration(int listenerPort, int destinationPort) throws Exception {
        var dataSource = context.getBean("moduleProxyDataSource", DataSource.class);
        try (var connection = dataSource.getConnection();
             var statement = connection.prepareStatement("""
                     INSERT INTO PROXY_SERVER
                     (ID, VERSION, NAME, PROTOCOL, BIND_HOST, LISTEN_PORT, DESTINATION_HOST, DESTINATION_PORT)
                     VALUES (1, 0, 'isolation%_probe', 'HTTP', '127.0.0.1', ?, '127.0.0.1', ?)
                     """)) {
            statement.setInt(1, listenerPort);
            statement.setInt(2, destinationPort);
            statement.executeUpdate();
            try (var decoy = connection.prepareStatement("""
                    INSERT INTO PROXY_SERVER
                    (ID, VERSION, NAME, PROTOCOL, BIND_HOST, LISTEN_PORT, DESTINATION_HOST, DESTINATION_PORT)
                    VALUES (2, 0, 'isolation-decoy', 'HTTP', '127.0.0.1', ?, '127.0.0.1', ?)
                    """)) {
                decoy.setInt(1, listenerPort);
                decoy.setInt(2, destinationPort);
                decoy.executeUpdate();
            }
            connection.commit();
        }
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
        if (!privateJdbc) {
            return;
        }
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
