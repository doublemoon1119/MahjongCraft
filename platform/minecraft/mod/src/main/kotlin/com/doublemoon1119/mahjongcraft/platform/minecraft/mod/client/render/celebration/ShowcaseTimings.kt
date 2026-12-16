package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.celebration.WinCelebrationCinematicTimeline
/** 和牌展示各段演出共用的時間點與高度，單位為 tick 與方塊。 */
internal object ShowcaseTimings {
    const val FLIGHT_START_TICK = 52.0
    const val TNT_APPROACH_TICK = WinCelebrationCinematicTimeline.TNT_APPROACH_START
    const val TNT_PLACEMENT_TICK = WinCelebrationCinematicTimeline.TNT_PLACEMENT_START
    const val IGNITION_TICK = WinCelebrationCinematicTimeline.IGNITION_START
    const val FUSE_TICK = WinCelebrationCinematicTimeline.FUSE_START
    const val TITLE_TEXT_START_TICK = 288.0
    const val LIFT_HEIGHT = 0.08
    const val SHOWCASE_HEIGHT = 1.25
    const val RETURN_DURATION_TICKS = 40.0
    const val WINNING_REJOIN_START_TICK = 180.0
    const val WINNING_RETREAT_END_TICK = 204.0
    const val TNT_HANDOFF_TICKS = 4.0
    const val WINNING_PLACEMENT_FORWARD = 0.40
    const val WINNING_PLACEMENT_SIDE_OFFSET = 0.58
    const val EXPLOSION_IMPACT_FRACTION = 0.20
    const val WINNING_TILE_HEIGHT_OFFSET = 0.04
}
