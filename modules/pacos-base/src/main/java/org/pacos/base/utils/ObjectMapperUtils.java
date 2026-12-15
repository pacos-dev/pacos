package org.pacos.base.utils;

import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.type.TypeFactory;

/**
 * Model-class-owned mappers for SPI and non-Spring components.
 */
public final class ObjectMapperUtils {

    private ObjectMapperUtils() {
    }

    private static final ClassValue<ObjectMapper> OWNED_MAPPERS = new ClassValue<>() {
        @Override
        protected ObjectMapper computeValue(Class<?> type) {
            return configure();
        }
    };

    private static ObjectMapper configure() {
        return JsonMapper.builder()
                .typeFactory(TypeFactory.createDefaultInstance())
                .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .build();
    }

    /**
     * @deprecated Use a mapper owned by the plugin Spring context or the concrete model class.
     * Returns an independent mapper on every call, so the compatibility API
     * cannot retain plugin model classes in a platform-owned static cache.
     * Scheduled for removal in 4.0.
     */
    // Compatibility entry point remains available until PacOS 4.0.
    @SuppressWarnings("java:S1133")
    @Deprecated(since = "3.8.0", forRemoval = true)
    public static ObjectMapper getMapper() {
        return configure();
    }

    /**
     * Use for a concrete model type so its cached metadata follows its class lifetime.
     * Only serialize types with the same or a longer lifetime than the owning model class;
     * shared model classes must not own metadata of foreign plugin implementations.
     */
    public static ObjectMapper getMapper(Class<?> modelType) {
        return OWNED_MAPPERS.get(modelType);
    }
}
