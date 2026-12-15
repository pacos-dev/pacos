package org.pacos.core.component.plugin.manager.isolation;

import java.lang.ref.WeakReference;
import java.net.JarURLConnection;
import java.net.URL;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import jakarta.persistence.EntityManager;
import javax.sql.DataSource;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestReporter;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.SpringVersion;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.expression.ExpressionParser;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.transaction.PlatformTransactionManager;

import org.pacos.core.component.plugin.manager.isolation.persistence.FlywayFixture;
import org.pacos.core.component.plugin.manager.isolation.persistence.SpringDataFixture;
import org.pacos.core.component.plugin.manager.isolation.persistence.jpa.JpaContextFixture;
import org.pacos.core.component.plugin.manager.isolation.persistence.jpa.JpaIsolationConfiguration;
import org.springframework.data.core.TypeInformation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

@EnabledIfSystemProperty(named = "pacos.test.persistenceIsolation", matches = "true")
// The bounded GC polling loop verifies classloader reclamation rather than assuming a fixed completion time.
@SuppressWarnings("java:S2925")
class PersistenceIsolationExperimentTest {

    private static final String FIXTURE_PACKAGE = FlywayFixture.class.getPackageName() + ".";
    private static final String FLYWAY_SERVICE = "META-INF/services/org.flywaydb.core.extensibility.Plugin";
    private static final Set<String> PRIVATE_RESOURCES = Set.of("db/migration/isolation-poc/");

    @TempDir
    Path tempDir;

    private URL fixtureUrl;

    @BeforeEach
    void createFixture() throws Exception {
        fixtureUrl = PersistenceFixtureArchive.create(tempDir.resolve("fixture.jar")).toUri().toURL();
    }

    @Test
    void whenLoadPrivateFlywayThenSqlAndJavaMigrationsWorkWithSharedDataSource() throws Exception {
        runFlyway(true);
    }

    @Test
    void whenLoadPrivateSpringDataThenTypeInformationAndProjectionUsePluginClasses() throws Exception {
        runSpringData(true);
    }

    @Test
    void whenLoadPrivateSpringDataJpaThenRepositoryProjectionAndOptimisticLockingWork() throws Exception {
        runJpa(true);
    }

    @Test
    void whenLoadPrivateSpringStackThenRepositoryProjectionAndOptimisticLockingWork() throws Exception {
        runPrivateSpringStack("private-spring-functional");
    }

    @Test
    @EnabledIfSystemProperty(named = "pacos.test.persistenceIsolation.gc", matches = "true")
    void whenRepeatPrivateSpringStackCyclesThenClassLoadersBecomeCollectible(TestReporter reporter) throws Exception {
        List<WeakReference<ClassLoader>> shared = new ArrayList<>();
        List<WeakReference<ClassLoader>> isolated = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            shared.add(runJpa(false, "shared-jpa-" + (i + 1)));
            isolated.add(runPrivateSpringStack("private-spring-" + (i + 1)));
        }
        verifyCollected("private-spring-comparison", shared, isolated, reporter);
    }

    @Test
    @EnabledIfSystemProperty(named = "pacos.test.persistenceIsolation.gc", matches = "true")
    void whenRepeatPrivateSpringStackAloneThenClassLoadersBecomeCollectible(TestReporter reporter) throws Exception {
        List<WeakReference<ClassLoader>> isolated = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            isolated.add(runPrivateSpringStack("private-spring-alone-" + (i + 1)));
        }
        verifyCollected("private-spring-alone", List.of(), isolated, reporter);
    }

    @Test
    @EnabledIfSystemProperty(named = "pacos.test.persistenceIsolation.gc", matches = "true")
    void whenRepeatJpaCyclesThenPrivateLoadersBecomeCollectible(TestReporter reporter) throws Exception {
        List<WeakReference<ClassLoader>> shared = new ArrayList<>();
        List<WeakReference<ClassLoader>> isolated = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            shared.add(runJpa(false));
            isolated.add(runJpa(true));
        }
        verifyCollected("private-jpa", shared, isolated, reporter);
    }

    @Test
    @EnabledIfSystemProperty(named = "pacos.test.persistenceIsolation.gc", matches = "true")
    void whenRepeatFlywayCyclesThenPrivateLoadersBecomeCollectible(TestReporter reporter) throws Exception {
        List<WeakReference<ClassLoader>> shared = new ArrayList<>();
        List<WeakReference<ClassLoader>> isolated = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            shared.add(runFlyway(false));
            isolated.add(runFlyway(true));
        }
        verifyCollected("private-flyway", shared, isolated, reporter);
    }

    @Test
    @EnabledIfSystemProperty(named = "pacos.test.persistenceIsolation.gc", matches = "true")
    void whenRepeatSpringDataCyclesThenPrivateLoadersBecomeCollectible(TestReporter reporter) throws Exception {
        List<WeakReference<ClassLoader>> shared = new ArrayList<>();
        List<WeakReference<ClassLoader>> isolated = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            shared.add(runSpringData(false));
            isolated.add(runSpringData(true));
        }
        verifyCollected("private-spring-data", shared, isolated, reporter);
    }

    private WeakReference<ClassLoader> runFlyway(boolean isolate) throws Exception {
        URL[] urls = flywayUrls();
        Set<String> packages = isolate ? Set.of(FIXTURE_PACKAGE, "org.flywaydb.") : Set.of(FIXTURE_PACKAGE);
        var dataSource = createDataSource();
        try (var loader = new SelectivePluginClassLoader(urls, getClass().getClassLoader(),
                packages, PRIVATE_RESOURCES)) {
            assertSame(isolate ? loader : Flyway.class.getClassLoader(),
                    loader.loadClass(Flyway.class.getName()).getClassLoader());
            assertSame(DataSource.class, loader.loadClass(DataSource.class.getName()));
            Class<?> type = loader.loadClass(FlywayFixture.class.getName());
            assertSame(loader, type.getClassLoader());
            withContextLoader(loader, (Runnable) type.getConstructor(DataSource.class).newInstance(dataSource));
            return new WeakReference<>(loader);
        } finally {
            shutdown(dataSource);
        }
    }

    private URL[] flywayUrls() throws Exception {
        Set<URL> urls = new LinkedHashSet<>();
        urls.add(fixtureUrl);
        urls.add(Flyway.class.getProtectionDomain().getCodeSource().getLocation());
        var descriptors = Flyway.class.getClassLoader().getResources(FLYWAY_SERVICE);
        while (descriptors.hasMoreElements()) {
            URL resource = descriptors.nextElement();
            if (resource.openConnection() instanceof JarURLConnection connection) {
                urls.add(connection.getJarFileURL());
            }
        }
        assertTrue(urls.size() >= 3, "Expected Flyway core and database provider JARs");
        return urls.toArray(URL[]::new);
    }

    private WeakReference<ClassLoader> runSpringData(boolean isolate) throws Exception {
        URL springDataJar = TypeInformation.class.getProtectionDomain().getCodeSource().getLocation();
        Set<String> packages = isolate ? Set.of(FIXTURE_PACKAGE, "org.springframework.data.") : Set.of(FIXTURE_PACKAGE);
        try (var loader = new SelectivePluginClassLoader(new URL[]{fixtureUrl, springDataJar},
                getClass().getClassLoader(), packages)) {
            assertSame(isolate ? loader : TypeInformation.class.getClassLoader(),
                    loader.loadClass(TypeInformation.class.getName()).getClassLoader());
            Class<?> type = loader.loadClass(SpringDataFixture.class.getName());
            assertSame(loader, type.getClassLoader());
            withContextLoader(loader, (Runnable) type.getConstructor().newInstance());
            return new WeakReference<>(loader);
        }
    }

    private WeakReference<ClassLoader> runJpa(boolean isolate) throws Exception {
        return runJpa(isolate, (isolate ? "private-jpa-" : "shared-jpa-") + UUID.randomUUID());
    }

    private WeakReference<ClassLoader> runJpa(boolean isolate, String name) throws Exception {
        URL commonsJar = TypeInformation.class.getProtectionDomain().getCodeSource().getLocation();
        URL jpaJar = JpaRepository.class.getProtectionDomain().getCodeSource().getLocation();
        Set<String> packages = isolate ? Set.of(FIXTURE_PACKAGE, "org.springframework.data.") : Set.of(FIXTURE_PACKAGE);
        var dataSource = createDataSource();
        try (var loader = new SelectivePluginClassLoader(name, new URL[]{fixtureUrl, commonsJar, jpaJar},
                getClass().getClassLoader(), packages, Set.of())) {
            assertSame(isolate ? loader : JpaRepository.class.getClassLoader(),
                    loader.loadClass(JpaRepository.class.getName()).getClassLoader());
            Class<?> configuration = loader.loadClass(JpaIsolationConfiguration.class.getName());
            assertSame(loader, configuration.getClassLoader());
            withContextLoader(loader, () -> {
                try (var context = new AnnotationConfigApplicationContext()) {
                    context.setClassLoader(loader);
                    context.registerBean(DataSource.class, () -> dataSource);
                    context.register(configuration);
                    context.refresh();
                    context.getBean(Runnable.class).run();
                }
            });
            return new WeakReference<>(loader);
        } finally {
            shutdown(dataSource);
        }
    }

    private WeakReference<ClassLoader> runPrivateSpringStack(String name) throws Exception {
        var dataSource = createDataSource();
        Set<String> packages = Set.of(FIXTURE_PACKAGE, "org.springframework.", "org.aopalliance.");
        Set<String> resources = Set.of("META-INF/spring.", "META-INF/spring/");
        try (var loader = new SelectivePluginClassLoader(name, privateSpringUrls(), getClass().getClassLoader(),
                packages, resources)) {
            assertSame(loader, loader.loadClass(AnnotationConfigApplicationContext.class.getName()).getClassLoader());
            assertSame(loader, loader.loadClass(ProxyFactory.class.getName()).getClassLoader());
            assertSame(loader, loader.loadClass(JpaRepository.class.getName()).getClassLoader());
            assertSame(DataSource.class, loader.loadClass(DataSource.class.getName()));
            assertSame(EntityManager.class, loader.loadClass(EntityManager.class.getName()));

            Class<?> type = loader.loadClass(JpaContextFixture.class.getName());
            assertSame(loader, type.getClassLoader());
            withContextLoader(loader, (Runnable) type.getConstructor(DataSource.class).newInstance(dataSource));
            return new WeakReference<>(loader);
        } finally {
            shutdown(dataSource);
        }
    }

    private URL[] privateSpringUrls() {
        Set<URL> urls = new LinkedHashSet<>();
        urls.add(fixtureUrl);
        for (Class<?> type : new Class<?>[]{SpringVersion.class, BeanFactory.class, AnnotationConfigApplicationContext.class,
                ProxyFactory.class, ExpressionParser.class, DriverManagerDataSource.class, JpaTransactionManager.class,
                PlatformTransactionManager.class, TypeInformation.class, JpaRepository.class}) {
            urls.add(type.getProtectionDomain().getCodeSource().getLocation());
        }
        return urls.toArray(URL[]::new);
    }

    private static DriverManagerDataSource createDataSource() {
        var dataSource = new DriverManagerDataSource("jdbc:hsqldb:mem:isolation_" + UUID.randomUUID(), "SA", "");
        dataSource.setDriverClassName("org.hsqldb.jdbc.JDBCDriver");
        return dataSource;
    }

    private static void shutdown(DataSource dataSource) throws Exception {
        try (var connection = dataSource.getConnection();
             var statement = connection.createStatement()) {
            statement.execute("SHUTDOWN");
        }
    }

    private static void withContextLoader(ClassLoader loader, Runnable action) {
        Thread thread = Thread.currentThread();
        ClassLoader original = thread.getContextClassLoader();
        thread.setContextClassLoader(loader);
        try {
            action.run();
        } finally {
            thread.setContextClassLoader(original);
        }
    }

    private static void verifyCollected(String experiment, List<WeakReference<ClassLoader>> shared,
                                        List<WeakReference<ClassLoader>> isolated,
                                        TestReporter reporter) throws Exception {
        long deadline = System.nanoTime() + Duration.ofSeconds(30).toNanos();
        while (retained(isolated) > 0 && System.nanoTime() < deadline) {
            System.gc();
            Thread.sleep(100);
        }
        var result = ClassLoaderRetentionDiagnostics.capture(experiment, shared, isolated);
        reporter.publishEntry("sharedRetained", Integer.toString(result.sharedCycles().size()));
        reporter.publishEntry("privateRetained", Integer.toString(result.privateCycles().size()));
        System.out.println(result.summary());
        if (!result.privateCycles().isEmpty()) {
            ClassLoaderRetentionDiagnostics.dumpOnFailure(experiment);
        }
        assertEquals(0, result.privateCycles().size(), result.summary());
    }

    private static long retained(List<WeakReference<ClassLoader>> references) {
        return references.stream().filter(reference -> !reference.refersTo(null)).count();
    }
}
