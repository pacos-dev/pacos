package org.pacos.core;

import java.util.List;

import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.dom.Element;
import com.vaadin.flow.internal.JacksonCodec;
import com.vaadin.flow.internal.JacksonUtils;
import org.junit.jupiter.api.Test;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.node.BaseJsonNode;

import static org.junit.jupiter.api.Assertions.*;

class JacksonCodecTest {

    @Test
    void whenEncodeNativeValuesThenPreserveJsonTypes() {
        assertTrue(JacksonCodec.encodeWithoutTypeInfo(null).isNull());
        assertEquals("text", JacksonCodec.encodeWithoutTypeInfo("text").stringValue());
        assertEquals(42, JacksonCodec.encodeWithoutTypeInfo(42).intValue());
        assertEquals(2.5, JacksonCodec.encodeWithoutTypeInfo(2.5).doubleValue());
        assertTrue(JacksonCodec.encodeWithoutTypeInfo(true).booleanValue());
    }

    @Test
    void whenEncodeJsonNodeThenPreserveIdentity() {
        var node = JacksonUtils.createObjectNode();
        assertSame(node, JacksonCodec.encodeWithoutTypeInfo(node));
        assertSame(node, JacksonCodec.encodeWithTypeInfo(node));
    }

    @Test
    void whenEncodeDetachedComponentsThenReturnNullNode() {
        assertTrue(JacksonCodec.encodeWithTypeInfo(new Div()).isNull());
        assertTrue(JacksonCodec.encodeWithTypeInfo(new Element("span")).isNull());
    }

    @Test
    void whenEncodeBeanThenSerializeItsProperties() {
        var node = JacksonCodec.encodeWithTypeInfo(new Payload("value"));
        assertEquals("value", node.get("name").stringValue());
        assertEquals("text", JacksonCodec.encodeWithTypeInfo("text").stringValue());
        assertTrue(JacksonCodec.encodeWithTypeInfo(null).isNull());
    }

    @Test
    void whenDecodeNativeValuesThenReturnMatchingJavaTypes() {
        assertEquals(true, JacksonCodec.decodeWithoutTypeInfo((BaseJsonNode) JacksonCodec.encodeWithoutTypeInfo(true)));
        assertEquals("text", JacksonCodec.decodeWithoutTypeInfo((BaseJsonNode) JacksonCodec.encodeWithoutTypeInfo("text")));
        assertEquals(42.0, JacksonCodec.decodeWithoutTypeInfo((BaseJsonNode) JacksonCodec.encodeWithoutTypeInfo(42)));
        assertNull(JacksonCodec.decodeWithoutTypeInfo((BaseJsonNode) JacksonCodec.encodeWithoutTypeInfo(null)));
        var node = JacksonUtils.createObjectNode();
        assertSame(node, JacksonCodec.decodeWithoutTypeInfo(node));
    }

    @Test
    void whenDecodeConcreteTypeThenReturnBeanAndPreserveJsonNode() {
        var node = JacksonCodec.encodeWithTypeInfo(new Payload("value"));
        assertEquals(new Payload("value"), JacksonCodec.decodeAs(node, Payload.class));
        assertSame(node, JacksonCodec.decodeAs(node, node.getClass()));
        assertNull(JacksonCodec.decodeAs(JacksonCodec.encodeWithoutTypeInfo(null), String.class));
    }

    @Test
    void whenDecodeGenericTypeThenReturnTypedList() {
        var type = new TypeReference<List<Payload>>() {};
        var node = JacksonCodec.encodeWithTypeInfo(List.of(new Payload("value")));
        assertEquals(List.of(new Payload("value")), JacksonCodec.decodeAs(node, type));
        assertNull(JacksonCodec.decodeAs(JacksonCodec.encodeWithoutTypeInfo(null), type));
    }

    @Test
    void whenDecodeIncompatibleTypeThenWrapJacksonFailure() {
        var node = JacksonCodec.encodeWithoutTypeInfo("not-a-number");
        assertThrows(IllegalArgumentException.class, () -> JacksonCodec.decodeAs(node, Integer.class));
        var type = new TypeReference<List<Payload>>() {};
        assertThrows(IllegalArgumentException.class, () -> JacksonCodec.decodeAs(node, type));
    }

    @Test
    void whenCheckSupportedTypesThenRecognizeOnlyNativeTypes() {
        assertTrue(JacksonCodec.canEncodeWithoutTypeInfo(String.class));
        assertTrue(JacksonCodec.canEncodeWithoutTypeInfo(Integer.class));
        assertTrue(JacksonCodec.canEncodeWithoutTypeInfo(Double.class));
        assertTrue(JacksonCodec.canEncodeWithoutTypeInfo(Boolean.class));
        assertTrue(JacksonCodec.canEncodeWithoutTypeInfo(JacksonUtils.createObjectNode().getClass()));
        assertFalse(JacksonCodec.canEncodeWithoutTypeInfo(Payload.class));
    }

    public record Payload(String name) {}
}
