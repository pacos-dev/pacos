package org.pacos.plugin.probe.config;

import org.pacos.base.camunda.AutomationExecutionListener;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@SuppressWarnings("removal")
public class LegacyAutomationProbe {

    @Bean
    public AutomationExecutionListener legacyAutomationCleanup() {
        return executionId -> {
            throw new IllegalStateException("Legacy automation cleanup must not be invoked");
        };
    }
}
