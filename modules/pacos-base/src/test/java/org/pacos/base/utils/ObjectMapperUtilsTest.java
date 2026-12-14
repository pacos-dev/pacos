package org.pacos.base.utils;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ObjectMapperUtilsTest {

    @Test
    void whenGetMapperThenReturnDefaultMapper() {
        assertNotNull(ObjectMapperUtils.getMapper());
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
    void whenInspectSharedMapperThenMarkForRemovalSince38() throws NoSuchMethodException {
        var deprecated = ObjectMapperUtils.class.getMethod("getMapper").getAnnotation(Deprecated.class);

        assertNotNull(deprecated);
        assertEquals("3.8.0", deprecated.since());
        assertTrue(deprecated.forRemoval());
    }

    record Model(String name) {
    }
}
