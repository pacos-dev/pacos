package org.pacos.core.component.plugin.manager.runtime;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.pacos.base.listener.PluginShutdownPreparation;
import org.pacos.core.component.plugin.manager.data.PluginJar;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;

/**
 * Owns the existing shared-Spring runtime and its ordered resource release.
 */
public final class SpringPluginRuntime implements PluginRuntime {

    private static final Logger LOG = LoggerFactory.getLogger(SpringPluginRuntime.class);

    private final ApplicationContext context;
    private final PluginJar jar;
    private boolean contextClosed;

    public SpringPluginRuntime(ApplicationContext context, PluginJar jar) {
        this.context = Objects.requireNonNull(context);
        this.jar = jar;
    }

    @Override
    public void prepareForShutdown() {
        List<RuntimeException> failures = new ArrayList<>();
        context.getBeansOfType(PluginShutdownPreparation.class).entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .forEach(entry -> {
                    try {
                        entry.getValue().prepareForShutdown();
                    } catch (RuntimeException failure) {
                        failures.add(new IllegalStateException("Plugin shutdown preparation failed: " + entry.getKey(),
                                failure));
                    }
                });
        if (!failures.isEmpty()) {
            var failure = new IllegalStateException("Plugin resources could not be released");
            failures.forEach(failure::addSuppressed);
            throw failure;
        }
    }

    @Override
    public void close() {
        closeContext();
        closeArchive();
    }

    public void closeContext() {
        if (contextClosed) {
            return;
        }
        if (context instanceof ConfigurableApplicationContext configurableContext) {
            long startedAt = System.nanoTime();
            LOG.info("Closing plugin application context for {}", jar);
            configurableContext.close();
            LOG.info("Finished closing plugin application context for {} in {} ms",
                    jar, (System.nanoTime() - startedAt) / 1_000_000);
        }
        contextClosed = true;
    }

    public void closeArchive() {
        if (!contextClosed) {
            throw new IllegalStateException("Plugin context must close before archive release");
        }
        if (jar != null) {
            jar.closeClassLoader();
        }
    }
}
