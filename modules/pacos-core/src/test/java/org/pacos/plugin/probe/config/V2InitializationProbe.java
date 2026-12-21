package org.pacos.plugin.probe.config;

import java.nio.file.Files;
import java.nio.file.Path;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class V2InitializationProbe {
    // The delay intentionally simulates slow plugin initialization
    // to exercise the runtime lifecycle under concurrent operations.
    @SuppressWarnings("java:S2925")
    @Bean
    public Object startupProbe() throws Exception {
        String signal = System.getProperty("pacos.test.v2.signal");
        if (signal != null) {
            Path marker = Path.of(signal);
            Files.writeString(marker, "spring-bean-initialization");
            while (!Files.exists(marker.resolveSibling("release"))) {
                Thread.sleep(10);
            }
            throw new IllegalStateException("controlled V2 Spring initialization failure");
        }
        return new Object();
    }
}
