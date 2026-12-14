package org.pacos.core.component.plugin.manager.isolation.persistence.jpa;

import java.util.Map;

import jakarta.persistence.EntityManagerFactory;
import javax.sql.DataSource;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;

@Configuration(proxyBeanMethods = false)
@EnableTransactionManagement
@EnableJpaRepositories(basePackageClasses = JpaIsolationRepository.class)
public class JpaIsolationConfiguration {

    @Bean
    public LocalContainerEntityManagerFactoryBean entityManagerFactory(DataSource dataSource) {
        var factory = new LocalContainerEntityManagerFactoryBean();
        factory.setDataSource(dataSource);
        factory.setPersistenceUnitName("isolationPoc");
        factory.setPackagesToScan(JpaIsolationEntity.class.getPackageName());
        factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
        factory.setJpaPropertyMap(Map.of("hibernate.hbm2ddl.auto", "create-drop"));
        return factory;
    }

    @Bean
    public PlatformTransactionManager transactionManager(EntityManagerFactory factory) {
        return new JpaTransactionManager(factory);
    }

    @Bean
    public Runnable verifyJpa(JpaIsolationRepository repository) {
        return () -> verifyRepository(repository);
    }

    private static void verifyRepository(JpaIsolationRepository repository) {
        JpaIsolationEntity saved = repository.saveAndFlush(new JpaIsolationEntity(1L, "original"));
        if (saved.getVersion() == null) {
            throw new IllegalStateException("Expected versioned entity");
        }
        var projections = repository.findByName("original");
        if (projections.size() != 1 || !"original".equals(projections.getFirst().getName())) {
            throw new IllegalStateException("Expected repository projection");
        }

        JpaIsolationEntity first = repository.findById(1L).orElseThrow();
        JpaIsolationEntity stale = repository.findById(1L).orElseThrow();
        first.setName("committed");
        JpaIsolationEntity updated = repository.saveAndFlush(first);
        if (updated.getVersion() <= saved.getVersion()) {
            throw new IllegalStateException("Expected optimistic version increment");
        }
        stale.setName("stale");
        try {
            repository.saveAndFlush(stale);
        } catch (OptimisticLockingFailureException expected) {
            if (!"committed".equals(repository.findById(1L).orElseThrow().getName())) {
                throw new IllegalStateException("Stale write changed the committed entity", expected);
            }
            return;
        }
        throw new IllegalStateException("Expected stale optimistic update to be rejected");
    }
}
