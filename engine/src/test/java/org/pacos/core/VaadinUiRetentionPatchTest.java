package org.pacos.core;

import com.vaadin.flow.component.ComponentUtil;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.internal.UIInternals;
import com.vaadin.flow.internal.JacksonCodec;
import com.vaadin.flow.internal.JacksonUtils;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VaadinUiRetentionPatchTest {

    @Test
    void whenLoadUiRetentionClassesThenUseEnginePatchesForReviewedFlowVersion() {
        assertEquals("25.4.1", ComponentUtil.class.getPackage().getImplementationVersion());
        var engine = Application.class.getProtectionDomain().getCodeSource().getLocation();
        assertEquals(engine, UIInternals.class.getProtectionDomain().getCodeSource().getLocation());
        assertEquals(engine, JacksonCodec.class.getProtectionDomain().getCodeSource().getLocation());
    }

    @Test
    void whenEncodeDetachedComponentAndElementThenReturnNullReference() {
        var component = new Div();
        assertTrue(JacksonCodec.encodeWithTypeInfo(component).isNull());
        assertTrue(JacksonCodec.encodeWithTypeInfo(component.getElement()).isNull());
    }

    @Test
    void whenEncodeAttachedComponentAndElementThenKeepVaadinNodeReferenceFormat() {
        var ui = new UI();
        var component = new Div();
        ui.add(component);
        assertTrue(component.getElement().getNode().isAttached());
        var expected = JacksonUtils.createObjectNode();
        expected.put("@v-node", component.getElement().getNode().getId());
        assertEquals(expected, JacksonCodec.encodeWithTypeInfo(component));
        assertEquals(expected, JacksonCodec.encodeWithTypeInfo(component.getElement()));
        assertEquals(JacksonUtils.getMapper().valueToTree(component), expected);
        ui.remove(component);
        assertTrue(JacksonCodec.encodeWithTypeInfo(component).isNull());
    }

    @Test
    void whenSetViewTransitionRequestedThenPreserveUpstreamFlag() {
        var ui = new UI();
        var session = org.mockito.Mockito.mock(com.vaadin.flow.server.VaadinSession.class);
        var internals = ui.getInternals();
        internals.setSession(session);
        org.junit.jupiter.api.Assertions.assertFalse(internals.isViewTransitionRequested());
        internals.setViewTransitionRequested(true);
        assertTrue(internals.isViewTransitionRequested());
        internals.setViewTransitionRequested(false);
        org.junit.jupiter.api.Assertions.assertFalse(internals.isViewTransitionRequested());
        org.mockito.Mockito.verify(session, org.mockito.Mockito.times(2)).checkHasLock();
    }
}
