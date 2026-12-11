package dev.kinetic.machine;

/** How a machine picks its orientation when placed, and how the wrench turns it. */
public enum OrientKind {
    /** No orientation. */
    NONE,
    /** Lies along the axis of the clicked face (like a log). */
    AXIS,
    /** Horizontal axis only. */
    AXIS_HORIZONTAL,
    /** Always vertical. */
    AXIS_Y,
    /** Points away from the clicked face. */
    FACING,
    /** Points into the clicked block. */
    FACING_INTO,
    /** Points away from the clicked face, horizontal only. */
    FACING_HORIZONTAL,
    /** Points the way the player is looking, horizontal only. */
    PLAYER_HORIZONTAL
}
