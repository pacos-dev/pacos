package org.pacos.core.component.plugin.manager.isolation.persistence.jpa;

import javax.sql.DataSource;

import org.springframework.context.annotation.AnnotationConfigApplicationContext;

public final class JpaContextFixture implements Runnable {

    private final DataSource dataSource;

    public JpaContextFixture(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Override
    public void run() {
        try (var context = new AnnotationConfigApplicationContext()) {
            context.setClassLoader(getClass().getClassLoader());
            context.registerBean(DataSource.class, () -> dataSource);
            context.register(JpaIsolationConfiguration.class);
            context.refresh();
            context.getBean(Runnable.class).run();
        }
    }
}
