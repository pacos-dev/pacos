package org.pacos.base.component.workbench;

/**
 * Stable identifiers of native splitters in the built-in workbench layouts.
 * A stored percentage refers to the primary component of the named split,
 * not an absolute position within the window. Only topology-supported splitters are valid.
 */
public enum WorkbenchSplitter {
    MAIN_HORIZONTAL, LEFT_VERTICAL, RIGHT_VERTICAL,
    LEFT_DOCK, RIGHT_DOCK, BOTTOM_DOCK, BOTTOM_HORIZONTAL
}
