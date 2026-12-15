package org.pacos.core.component.plugin.manager.isolation.persistence;

import java.util.Map;

import org.springframework.data.core.TypeInformation;
import org.springframework.data.projection.SpelAwareProxyProjectionFactory;

public final class SpringDataFixture implements Runnable {

    @Override
    public void run() {
        var property = TypeInformation.of(Model.class).getProperty("name");
        if (property == null || property.getType() != String.class) {
            throw new IllegalStateException("Spring Data type information did not resolve the model property");
        }

        var factory = new SpelAwareProxyProjectionFactory();
        factory.setBeanClassLoader(getClass().getClassLoader());
        var projection = factory.createProjection(Summary.class, Map.of("name", "proxy"));
        if (!"proxy".equals(projection.getName())) {
            throw new IllegalStateException("Spring Data projection did not map the source");
        }
    }

    public record Model(String name) {
    }

    public interface Summary {

        String getName();
    }
}
