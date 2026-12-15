package org.pacos.base.utils;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

// Verify the deprecated mapper compatibility and cache isolation until its removal in 4.0.
@SuppressWarnings("java:S5738")
class ObjectMapperUtilsTest {

    @Test
    void whenGetMapperThenReturnDefaultMapper() {
        assertNotNull(ObjectMapperUtils.getMapper());
    }

    @Test
    void whenGetLegacyMapperTwiceThenUseIndependentCachesWithCompatibleJson() {
        var first = ObjectMapperUtils.getMapper();
        var second = ObjectMapperUtils.getMapper();

        assertNotSame(first, second);
        assertNotSame(first.getTypeFactory(), second.getTypeFactory());
        assertEquals(new Model("value"), second.readValue(first.writeValueAsString(new Model("value")), Model.class));
        assertEquals(new Model("value"), second.readValue("{\"name\":\"value\",\"unknown\":1}", Model.class));
    }

    @Test
    void whenGetOwnedMapperThenReusePerTypeWithoutSharedTypeCache() {
        var mapper = ObjectMapperUtils.getMapper(Model.class);

        assertSame(mapper, ObjectMapperUtils.getMapper(Model.class));
        assertNotSame(mapper, ObjectMapperUtils.getMapper());
        assertNotSame(mapper.getTypeFactory(), ObjectMapperUtils.getMapper().getTypeFactory());
        assertNotSame(mapper, ObjectMapperUtils.getMapper(String.class));
        assertEquals(new Model("value"), mapper.readValue("{\"name\":\"value\",\"unknown\":1}", Model.class));
    }

    @Test
    void whenInspectLegacyMapperThenMarkForRemovalSince38() throws NoSuchMethodException {
        var deprecated = ObjectMapperUtils.class.getMethod("getMapper").getAnnotation(Deprecated.class);

        assertNotNull(deprecated);
        assertEquals("3.8.0", deprecated.since());
        assertTrue(deprecated.forRemoval());
    }

    record Model(String name) {
    }
}
