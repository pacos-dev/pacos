package org.pacos.base.component.tab;

/** Stable persistence namespace, independent of workbench and window instance. */
public record TabSheetStateKey(String pluginId, String tabSheetId, String scope) {

    public TabSheetStateKey(String pluginId, String tabSheetId) {
        this(pluginId, tabSheetId, null);
    }

    public TabSheetStateKey {
        requireIdentifier(pluginId);
        requireIdentifier(tabSheetId);
        if (scope != null) {
            requireIdentifier(scope);
        }
    }

    private static void requireIdentifier(String value) {
        if (value == null || value.isBlank() || value.length() > 255) {
            throw new IllegalArgumentException("Invalid tab sheet state identifier");
        }
    }
}
