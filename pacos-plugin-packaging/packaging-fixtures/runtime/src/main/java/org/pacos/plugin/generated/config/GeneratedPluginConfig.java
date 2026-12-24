package org.pacos.plugin.generated.config;

import com.vaadin.flow.server.RequestHandler;
import org.apache.commons.lang3.StringUtils;
import example.service.MultiReleaseProbe;
import example.service.PrivateService;
import java.util.ServiceLoader;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class GeneratedPluginConfig {
    @Bean
    public RequestHandler generatedHandler() {
        if (!StringUtils.equals("generated", "generated")) throw new IllegalStateException("private dependency unavailable");
        if (!"java21".equals(MultiReleaseProbe.value())) throw new IllegalStateException("Multi-Release view unavailable");
        String provider = ServiceLoader.load(PrivateService.class).findFirst().orElseThrow().value();
        if (!"provider".equals(provider)) throw new IllegalStateException("ServiceLoader unavailable");
        return (session, request, response) -> false;
    }
}
