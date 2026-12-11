package org.pacos.common.data;

import org.junit.jupiter.api.Test;
import org.pacos.theme.PacosColor;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RequestMethodTypeTest {

    @Test
    void whenResolveMethodColorThenReturnThemeCssVariable() {
        assertEquals("var(--pacos-color-success)", RequestMethodType.GET.getColor().getColor());
        assertEquals("var(--pacos-color-secondary)", RequestMethodType.OPTIONS.getColor().getColor());
    }

    @Test
    void whenGetRequestThenColorIsSuccess() {
        assertEquals(PacosColor.SUCCESS, RequestMethodType.GET.getColor());
    }

    @Test
    void whenPostRequestThenColorIsOrange() {
        assertEquals(PacosColor.ORANGE, RequestMethodType.POST.getColor());
    }

    @Test
    void whenPutRequestThenColorIsInfo() {
        assertEquals(PacosColor.INFO, RequestMethodType.PUT.getColor());
    }

    @Test
    void whenDeleteRequestThenColorIsError() {
        assertEquals(PacosColor.ERROR, RequestMethodType.DELETE.getColor());
    }

    @Test
    void whenHeadRequestThenColorIsWarning() {
        assertEquals(PacosColor.WARNING, RequestMethodType.HEAD.getColor());
    }

    @Test
    void whenOptionsRequestThenColorIsSecondary() {
        assertEquals(PacosColor.SECONDARY, RequestMethodType.OPTIONS.getColor());
    }

    @Test
    void whenTraceRequestThenColorIsText() {
        assertEquals(PacosColor.TEXT, RequestMethodType.TRACE.getColor());
    }

    @Test
    void whenPatchRequestThenColorIsOrange() {
        assertEquals(PacosColor.ORANGE, RequestMethodType.PATCH.getColor());
    }
}
