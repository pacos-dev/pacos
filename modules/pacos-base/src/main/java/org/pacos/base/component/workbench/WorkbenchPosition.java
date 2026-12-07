package org.pacos.base.component.workbench;

/**
 * Stable docking-region identifiers shared by the built-in topologies.
 * LEFT_CENTER and RIGHT_CENTER require the extended topology; the fixed center itself
 * is not a dock position. Bottom regions span the bottom band in the extended topology.
 */
public enum WorkbenchPosition {
    LEFT_TOP, LEFT_CENTER, LEFT_BOTTOM,
    RIGHT_TOP, RIGHT_CENTER, RIGHT_BOTTOM
}
