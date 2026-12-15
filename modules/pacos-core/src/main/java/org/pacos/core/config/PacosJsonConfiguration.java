package org.pacos.core.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.type.TypeFactory;

/** Owns JSON serialization of platform models without sharing plugin or framework type caches. */
@Configuration(proxyBeanMethods = false)
public class PacosJsonConfiguration {

    @Bean(defaultCandidate = false)
    public ObjectMapper pacosObjectMapper() {
        return JsonMapper.builder()
                .typeFactory(TypeFactory.createDefaultInstance())
                .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .build();
    }
}
