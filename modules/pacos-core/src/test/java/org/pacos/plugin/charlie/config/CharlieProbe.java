package org.pacos.plugin.charlie.config;

import com.vaadin.flow.server.RequestHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class CharlieProbe {
    private final java.util.concurrent.ScheduledExecutorService executor = java.util.concurrent.Executors.newSingleThreadScheduledExecutor(r -> new Thread(r, "v2-destroy-probe"));

    @jakarta.annotation.PostConstruct
    public void start() {
        executor.scheduleWithFixedDelay(() -> {}, 0, 1, java.util.concurrent.TimeUnit.SECONDS);
    }

    @jakarta.annotation.PreDestroy
    public void stop() {
        executor.shutdownNow();
    }

    @Bean
    public RequestHandler charlieHandler() {
        return (session, request, response) -> false;
    }
}
