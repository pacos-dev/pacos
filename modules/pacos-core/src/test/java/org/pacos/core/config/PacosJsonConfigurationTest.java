package org.pacos.core.config;

import org.junit.jupiter.api.Test;
import org.pacos.base.utils.ObjectMapperUtils;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

class PacosJsonConfigurationTest {

    @Test
    void whenLoadContextsThenReuseMapperOnlyInOwningContext() {
        try (var first = new AnnotationConfigApplicationContext(PacosJsonConfiguration.class);
             var second = new AnnotationConfigApplicationContext(PacosJsonConfiguration.class)) {
            var mapper = first.getBean("pacosObjectMapper", ObjectMapper.class);
            var other = second.getBean("pacosObjectMapper", ObjectMapper.class);

            assertSame(mapper, first.getBean("pacosObjectMapper", ObjectMapper.class));
            assertNotSame(other, mapper);
            assertNotSame(other.getTypeFactory(), mapper.getTypeFactory());
            assertNotSame(ObjectMapperUtils.getMapper(Model.class).getTypeFactory(), mapper.getTypeFactory());
            assertEquals(new Model("test"), mapper.readValue("{\"name\":\"test\",\"unknown\":1}", Model.class));
        }
    }

    @Test
    void whenResolveUnqualifiedMapperThenPreserveFrameworkDefault() {
        try (var context = new AnnotationConfigApplicationContext()) {
            context.register(PacosJsonConfiguration.class);
            var frameworkMapper = JsonMapper.builder().build();
            context.registerBean("frameworkMapper", ObjectMapper.class, () -> frameworkMapper);
            context.refresh();

            assertSame(frameworkMapper, context.getBean(ObjectMapper.class));
            assertNotSame(frameworkMapper, context.getBean("pacosObjectMapper", ObjectMapper.class));
        }
    }

    record Model(String name) {
    }
}
