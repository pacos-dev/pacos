package org.pacos.base.component.statusbar;

/** Immutable presentation state of a plugin-owned toolbar item.
 * @param svgIconPath SVG resource path rendered by the platform
 * @param tooltip optional tooltip text
 * @param label optional plain text displayed beside the icon; null or blank displays a compact activity dot; limited to five Unicode code points
 * @param visible whether the item is displayed
 */
public record StatusBarState(String svgIconPath, String tooltip, String label, boolean visible) {
    /** Maximum number of displayed label code points, including an ellipsis. */
    public static final int MAX_LABEL_LENGTH = 5;

    /** Normalizes the label to a bounded, single-line presentation value. */
    public StatusBarState {
        if (label != null) {
            label = label.replaceAll("[\\p{Cntrl}\\p{Zl}\\p{Zp}]", " ").strip();
            if (label.isBlank()) {
                label = null;
            } else if (label.codePointCount(0, label.length()) > MAX_LABEL_LENGTH) {
                label = label.substring(0, label.offsetByCodePoints(0, MAX_LABEL_LENGTH - 1)) + "…";
            }
        }
    }
}
