package org.pacos.plugin.charlie.config;

import com.vaadin.flow.server.RequestHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class CharlieProbe {
    @Bean
    public RequestHandler charlieHandler() {
        return (session, request, response) -> false;
    }
}
