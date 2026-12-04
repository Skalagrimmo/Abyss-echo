package com.example.model

/**
 * Decorative fixtures placed on steel-biome wall facades.
 * These values are visual only and must never participate in collision/pathfinding.
 */
enum class ElectricalWallFixture(
    val frameKey: String,
    val maxWidthScale: Float,
    val maxHeightScale: Float
) {
    NONE("", 0f, 0f),
    RUSTED_PANEL("sprite_017_x0023_y0226", 0.78f, 0.94f),
    JUNCTION_BOX("sprite_009_x0348_y0164", 0.92f, 0.92f),
    WALL_SWITCH("sprite_027_x0322_y0344", 0.68f, 0.84f)
}
