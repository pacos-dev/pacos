package org.pacos.plugin.probe.config;

import jakarta.servlet.ServletContext;

import org.pacos.base.automation.AutomationExecutionListener;
import org.pacos.base.component.tab.TabSheetStateKey;
import org.pacos.base.component.tab.TabSheetStateStore;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class ContractBoundaryProbe {

    public ContractBoundaryProbe(ApplicationContext context, TabSheetStateStore store, ServletContext servletContext) {
        if (context.getParent() != null || context.containsBean("internal")
                || context.containsBean("pacosObjectMapper")
                || context.getBeanProvider(StringBuilder.class).getIfAvailable() != null) {
            throw new IllegalStateException("Host beans leaked into the private context");
        }
        if (context.getClass().getClassLoader() != getClass().getClassLoader()
                || servletContext.getClassLoader() != getClass().getClassLoader()
                || servletContext.getAttribute("host-only") != null) {
            throw new IllegalStateException("Expected private Spring and servlet environment");
        }
        store.load(new TabSheetStateKey("probe", "contract"));
        try {
            store.load(new TabSheetStateKey("other", "contract"));
            throw new IllegalStateException("Foreign namespace was accepted");
        } catch (IllegalArgumentException expected) {
            servletContext.setAttribute("probe-ready", Boolean.TRUE);
        }
    }

    @Bean
    public AutomationExecutionListener automationCleanup(ApplicationContext context) {
        if (!context.containsBean("legacyAutomationCleanup")) {
            throw new IllegalStateException("Legacy automation fixture missing");
        }
        return executionId -> {};
    }
}
