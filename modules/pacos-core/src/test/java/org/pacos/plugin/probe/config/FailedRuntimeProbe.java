package org.pacos.plugin.probe.config;

import java.util.concurrent.atomic.AtomicBoolean;

import org.pacos.base.listener.PluginShutdownPreparation;
import org.pacos.base.window.config.WindowConfig;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;

@Configuration(proxyBeanMethods = false)
public class FailedRuntimeProbe {

    @Bean
    @Lazy
    public WindowConfig failedWindow() {
        throw new IllegalStateException("Extension discovery failed");
    }

    @Bean
    public PluginShutdownPreparation retryablePreparation() {
        var first = new AtomicBoolean(true);
        return () -> {
            if (first.getAndSet(false)) {
                throw new IllegalStateException("First cleanup failed");
            }
        };
    }
}
