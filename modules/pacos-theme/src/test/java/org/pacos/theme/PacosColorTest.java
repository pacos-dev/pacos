package org.pacos.theme;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PacosColorTest {

    @Test
    void whenSemanticColorRequestedThenReturnThemeVariable() {
        assertEquals("var(--pacos-color-error)", PacosColor.ERROR.getColor());
        assertEquals("var(--pacos-color-success)", PacosColor.SUCCESS.getColor());
        assertEquals("var(--pacos-color-text)", PacosColor.TEXT.getColor());
        assertEquals("var(--pacos-color-secondary)", PacosColor.SECONDARY.getColor());
        assertEquals("var(--pacos-color-info)", PacosColor.INFO.getColor());
        assertEquals(PacosColor.INFO.getColor(), PacosColor.PRIMARY.getColor());
        assertEquals("var(--pacos-color-warning)", PacosColor.WARNING.getColor());
        assertEquals("var(--pacos-color-orange)", PacosColor.ORANGE.getColor());
        assertEquals("var(--pacos-color-header)", PacosColor.HEADER.getColor());
    }

    @Test
    void whenAlphaIsValidThenReturnTransparentColorMix() {
        assertEquals("color-mix(in srgb, var(--pacos-color-error) 0.0%, transparent)",
                PacosColor.ERROR.getColorAlpha(0));
        assertEquals("color-mix(in srgb, var(--pacos-color-error) 25.0%, transparent)",
                PacosColor.ERROR.getColorAlpha(0.25));
        assertEquals("color-mix(in srgb, var(--pacos-color-error) 100.0%, transparent)",
                PacosColor.ERROR.getColorAlpha(1));
    }

    @Test
    void whenAlphaIsInvalidThenRejectColorMix() {
        assertThrows(IllegalArgumentException.class, () -> PacosColor.ERROR.getColorAlpha(-0.1));
        assertThrows(IllegalArgumentException.class, () -> PacosColor.ERROR.getColorAlpha(1.1));
        assertThrows(IllegalArgumentException.class, () -> PacosColor.ERROR.getColorAlpha(Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> PacosColor.ERROR.getColorAlpha(Double.POSITIVE_INFINITY));
        assertThrows(IllegalArgumentException.class, () -> PacosColor.ERROR.getColorAlpha(Double.NEGATIVE_INFINITY));
    }
}
