package org.pacos.core;

import java.util.List;
import java.util.Map;

import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.dom.Element;
import com.vaadin.flow.dom.JsFunction;
import com.vaadin.flow.internal.ConstantPool;
import com.vaadin.flow.internal.ConstantPoolKey;
import com.vaadin.flow.internal.ParameterizedConstantPoolKey;
import com.vaadin.flow.internal.StateNode;
import com.vaadin.flow.internal.nodefeature.ReturnChannelRegistration;
import com.vaadin.flow.internal.JacksonCodec;
import com.vaadin.flow.internal.JacksonUtils;
import org.junit.jupiter.api.Test;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.node.BaseJsonNode;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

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
    void whenEncodeJsonNodeThenCopyAndEscapeReservedKeys() {
        var node = JacksonUtils.createObjectNode();
        node.put("@v-node", 42);
        assertSame(node, JacksonCodec.encodeWithoutTypeInfo(node));
        var encoded = JacksonCodec.encodeWithTypeInfo(node);
        assertNotSame(node, encoded);
        assertEquals(42, encoded.get("@@v-node").intValue());
        assertEquals(42, node.get("@v-node").intValue());
        assertFalse(encoded.has("@v-node"));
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

    @Test
    void whenEncodeAttachedNodeThenReturnClientNodeReference() {
        var node = mock(StateNode.class);
        var element = mock(Element.class);
        when(element.getNode()).thenReturn(node);
        when(node.isAttached()).thenReturn(true);
        when(node.getId()).thenReturn(42);
        assertEquals(42, JacksonCodec.encodeWithTypeInfo(element).get("@v-node").intValue());
    }

    @Test
    void whenEncodeReturnChannelThenIncludeNodeAndChannelIds() {
        var registration = mock(ReturnChannelRegistration.class);
        when(registration.getStateNodeId()).thenReturn(42);
        when(registration.getChannelId()).thenReturn(3);
        var channel = JacksonCodec.encodeWithTypeInfo(registration).get("@v-return");
        assertEquals(42, channel.get(0).intValue());
        assertEquals(3, channel.get(1).intValue());
    }

    @Test
    void whenEncodeJsFunctionThenIncludeCapturesAndArguments() {
        var nested = JsFunction.of("return 1");
        var function = JsFunction.of("return $0 + n", "value", nested).withArguments("n");
        var payload = JacksonCodec.encodeWithTypeInfo(function).get("@v-fn");
        assertEquals("return $0 + n", payload.get("body").stringValue());
        assertEquals("value", payload.get("captures").get(0).stringValue());
        assertEquals("return 1", payload.get("captures").get(1).get("@v-fn").get("body").stringValue());
        assertEquals("n", payload.get("args").get(0).stringValue());
    }

    @Test
    void whenEncodeConstantPoolKeyThenRegisterValueAndReturnId() {
        var value = JacksonUtils.createObjectNode().put("key", "value");
        var key = new ConstantPoolKey(value);
        var pool = new ConstantPool();
        assertEquals(key.getId(), JacksonCodec.encodeWithConstantPool(key, pool).stringValue());
        assertTrue(pool.hasNewConstants());
        assertEquals(value, pool.dumpConstants().get(key.getId()));
        assertEquals("ordinary", JacksonCodec.encodeWithConstantPool("ordinary", pool).stringValue());
        assertFalse(pool.hasNewConstants());
    }

    @Test
    void whenEncodeNullWithConstantPoolThenReturnNullNode() {
        var pool = new ConstantPool();
        assertTrue(JacksonCodec.encodeWithConstantPool(null, pool).isNull());
        assertFalse(pool.hasNewConstants());
    }

    @Test
    void whenEncodeParameterizedConstantPoolKeyThenIncludeSharedIdAndParameters() {
        var shared = JacksonUtils.createObjectNode().put("key", "shared");
        var parameters = JacksonUtils.createObjectNode().put("value", "instance");
        var key = new ConstantPoolKey(shared);
        var parameterizedKey = new ParameterizedConstantPoolKey(key, parameters);
        var pool = new ConstantPool();

        var encoded = JacksonCodec.encodeWithConstantPool(parameterizedKey, pool);

        assertEquals(key.getId(), encoded.get(0).stringValue());
        assertEquals(parameters, encoded.get(1));
        assertEquals(shared, pool.dumpConstants().get(key.getId()));
    }

    @Test
    void whenEncodeNestedJsonThenCopyContainersAndEscapeEveryReservedKey() {
        var nested = JacksonUtils.createObjectNode().put("@key", "value");
        var array = JacksonUtils.getMapper().createArrayNode().add(nested);
        var original = JacksonUtils.createObjectNode();
        original.set("items", array);

        var encoded = JacksonCodec.encodeWithTypeInfo(original);
        var encodedArray = encoded.get("items");
        var encodedNested = encodedArray.get(0);

        assertNotSame(original, encoded);
        assertNotSame(array, encodedArray);
        assertNotSame(nested, encodedNested);
        assertEquals("value", encodedNested.get("@@key").stringValue());
        assertFalse(encodedNested.has("@key"));
        assertEquals("value", nested.get("@key").stringValue());
    }

    @Test
    void whenEncodeNestedUserDataThenEscapeReservedKeysInSerializedCollections() {
        var data = Map.of("items", List.of(Map.of("@v-node", 42), Map.of("name", "value")));

        var encoded = JacksonCodec.encodeWithTypeInfo(data).get("items");

        assertEquals(42, encoded.get(0).get("@@v-node").intValue());
        assertFalse(encoded.get(0).has("@v-node"));
        assertEquals("value", encoded.get(1).get("name").stringValue());
    }

    @Test
    void whenEncodePojoNodeThenEscapeReservedUserKeys() {
        var original = JacksonUtils.createObjectNode();
        original.putPOJO("value", Map.of("@v-node", 7));

        var encoded = JacksonCodec.encodeWithTypeInfo(original).get("value");

        assertEquals(7, encoded.get("@@v-node").intValue());
        assertFalse(encoded.has("@v-node"));
        assertTrue(original.get("value").isPojo());
    }

    public record Payload(String name) {}
}
