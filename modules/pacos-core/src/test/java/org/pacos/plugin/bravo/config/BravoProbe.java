package org.pacos.plugin.bravo.config;

import com.vaadin.flow.server.RequestHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.pacostest.VersionLibrary;

@Configuration(proxyBeanMethods = false)
public class BravoProbe {
    @Bean
    public RequestHandler bravoHandler() {
        return (session, request, response) -> false;
    }

    @Bean
    public VersionLibrary versionProbe() {
        return new VersionLibrary();
    }
}
