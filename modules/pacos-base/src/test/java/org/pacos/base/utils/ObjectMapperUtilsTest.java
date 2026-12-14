package org.pacos.base.utils;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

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

    record Model(String name) {
    }
}
