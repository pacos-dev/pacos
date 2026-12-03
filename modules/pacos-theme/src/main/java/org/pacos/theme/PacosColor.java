package org.pacos.theme;

/** Semantic colors resolved by CSS against the active light or dark theme. */
public enum PacosColor {
    ERROR("--pacos-color-error"),
    SUCCESS("--pacos-color-success"),
    TEXT("--pacos-color-text"),
    SECONDARY("--pacos-color-secondary"),
    INFO("--pacos-color-info"),
    PRIMARY("--pacos-color-info"),
    WARNING("--pacos-color-warning"),
    ORANGE("--pacos-color-orange"),
    HEADER("--pacos-color-header");

    private final String cssVariable;

    PacosColor(String cssVariable) {
        this.cssVariable = cssVariable;
    }

    /** @return CSS color reference resolved against the current theme */
    public String getColor() {
        return "var(" + cssVariable + ")";
    }

    /**
     * Returns the theme color mixed with transparency.
     * @param alpha opacity between zero and one
     * @return CSS color expression
     */
    public String getColorAlpha(double alpha) {
        if (!Double.isFinite(alpha) || alpha < 0 || alpha > 1) {
            throw new IllegalArgumentException("Alpha must be between 0 and 1");
        }
        return "color-mix(in srgb, " + getColor() + " " + (alpha * 100) + "%, transparent)";
    }
}
