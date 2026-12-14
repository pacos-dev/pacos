package org.pacos.core;

import java.util.List;

import com.vaadin.flow.data.binder.BeanPropertySet;
import com.vaadin.flow.data.binder.PropertyFilterDefinition;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VaadinBeanPropertySetPatchTest {

    @Test
    void whenLoadBeanPropertySetThenUseEnginePatch() {
        assertEquals(Application.class.getProtectionDomain().getCodeSource().getLocation(),
                BeanPropertySet.class.getProtectionDomain().getCodeSource().getLocation());
    }

    @Test
    void whenGetBeanPropertiesThenPreserveIndependentCopiesAndGetter() {
        var first = BeanPropertySet.get(Bean.class);
        var second = BeanPropertySet.get(Bean.class);
        var property = first.getProperty("name").orElseThrow();

        assertNotSame(first, second);
        assertEquals("example", property.getGetter().apply(new Bean("example")));
        assertTrue(second.getProperty("name").isPresent());
    }

    @Test
    void whenGetNestedBeanPropertiesThenPreserveNestedLookup() {
        var properties = BeanPropertySet.get(Holder.class, true,
                new PropertyFilterDefinition(2, List.of("java.")));

        assertEquals("nested", properties.getProperty("bean.name").orElseThrow()
                .getGetter().apply(new Holder(new Bean("nested"))));
    }

    public static class Bean {

        private final String name;

        public Bean(String name) {
            this.name = name;
        }

        public String getName() {
            return name;
        }
    }

    public static class Holder {

        private final Bean bean;

        public Holder(Bean bean) {
            this.bean = bean;
        }

        public Bean getBean() {
            return bean;
        }
    }
}
