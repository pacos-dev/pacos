package org.pacos.core;

import java.util.List;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import com.vaadin.flow.data.binder.PropertyDefinition;

import com.vaadin.flow.data.binder.BeanPropertySet;
import com.vaadin.flow.data.binder.PropertyFilterDefinition;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertNull;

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

    @Test
    void whenResolveNestedPropertyLazilyThenCacheOnlyWithinCurrentCopy() {
        var first = BeanPropertySet.get(Holder.class);
        var second = BeanPropertySet.get(Holder.class);
        var nested = first.getProperty("bean.name").orElseThrow();
        assertSame(nested, first.getProperty("bean.name").orElseThrow());
        assertFalse(second.getProperties().anyMatch(property -> property.getName().equals("bean.name")));
        assertEquals("name", nested.getTopLevelName());
        assertEquals("bean", nested.getParent().getName());
        assertTrue(nested.getSetter().isEmpty());
    }

    @Test
    void whenFindMissingNestedParentThenRejectInvalidPath() {
        var properties = BeanPropertySet.get(Holder.class);
        assertThrows(IllegalArgumentException.class, () -> properties.getProperty("missing.name"));
        assertTrue(properties.getProperty("missing").isEmpty());
    }

    @Test
    void whenWriteBeanPropertyThenInvokeSetter() {
        var bean = new MutableBean();
        var property = nameProperty();
        assertNull(property.getParent());
        property.getSetter().orElseThrow().accept(bean, "updated");
        assertEquals("updated", property.getGetter().apply(bean));
    }

    @Test
    void whenWriteNestedPropertyThenModifyNestedBean() {
        var holder = new MutableHolder();
        var property = nestedNameProperty();
        property.getSetter().orElseThrow().accept(holder, "nested");
        assertEquals("nested", holder.getBean().getName());
        assertEquals("nested", property.getGetter().apply(holder));
    }

    @Test
    void whenGetPropertiesWithDepthAndPackageFiltersThenUseDistinctCacheEntries() {
        var shallow = BeanPropertySet.get(MutableHolder.class, true,
                new PropertyFilterDefinition(0, List.of("java.")));
        var deep = BeanPropertySet.get(MutableHolder.class, true,
                new PropertyFilterDefinition(2, List.of("java.")));
        var ignored = BeanPropertySet.get(MutableHolder.class, true,
                new PropertyFilterDefinition(2, List.of("org.pacos.", "java.")));
        assertFalse(shallow.getProperties().anyMatch(property -> property.getName().equals("bean.name")));
        assertTrue(deep.getProperties().anyMatch(property -> property.getName().equals("bean.name")));
        assertFalse(ignored.getProperties().anyMatch(property -> property.getName().equals("bean.name")));
    }

    @Test
    void whenSerializePropertyDefinitionThenRestoreGetter() throws Exception {
        var property = BeanPropertySet.get(Bean.class).getProperty("name").orElseThrow();
        var restored = roundTrip(property);
        assertEquals("name", restored.getName());
        assertEquals("restored", restored.getGetter().apply(new Bean("restored")));
    }

    @Test
    void whenSerializeNestedDefinitionThenRestoreParentChain() throws Exception {
        var property = BeanPropertySet.get(Holder.class).getProperty("bean.name").orElseThrow();
        var restored = roundTrip(property);
        assertEquals("bean.name", restored.getName());
        assertEquals("value", restored.getGetter().apply(new Holder(new Bean("value"))));
    }

    @Test
    void whenInspectRecordThenExposeReadablePropertiesWithoutSetter() {
        var properties = BeanPropertySet.get(RecordBean.class);
        var name = properties.getProperty("name").orElseThrow();
        assertEquals("record", name.getGetter().apply(new RecordBean("record")));
        assertTrue(name.getSetter().isEmpty());
        assertTrue(properties.getProperties().anyMatch(property -> property.getName().equals("name")));
    }

    @SuppressWarnings("unchecked")
    private static PropertyDefinition<MutableBean, String> nameProperty() {
        return (PropertyDefinition<MutableBean, String>) BeanPropertySet.get(MutableBean.class)
                .getProperty("name").orElseThrow();
    }

    @SuppressWarnings("unchecked")
    private static PropertyDefinition<MutableHolder, String> nestedNameProperty() {
        return (PropertyDefinition<MutableHolder, String>) BeanPropertySet.get(MutableHolder.class)
                .getProperty("bean.name").orElseThrow();
    }

    @SuppressWarnings("unchecked")
    private static <T> T roundTrip(T value) throws Exception {
        var bytes = new ByteArrayOutputStream();
        try (var output = new ObjectOutputStream(bytes)) {
            output.writeObject(value);
        }
        try (var input = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            return (T) input.readObject();
        }
    }

    public record RecordBean(String name) {}

    public static class MutableBean {
        private String name;

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }
    }

    public static class MutableHolder {
        private final MutableBean bean = new MutableBean();

        public MutableBean getBean() {
            return bean;
        }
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
