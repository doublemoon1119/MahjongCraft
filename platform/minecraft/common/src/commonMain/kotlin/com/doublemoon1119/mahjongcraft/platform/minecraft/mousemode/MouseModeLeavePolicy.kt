package com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode

/** 決定什麼情況會自動離開滑鼠模式。 */
object MouseModeLeavePolicy {
    /**
     * 比較相鄰兩個 tick 的狀況，決定是否離開。
     *
     * @param previous 上一個 tick 的狀況。
     * @param current 這個 tick 的狀況。
     * @param matchRunning 對局是否還在進行。
     * @return 離開的原因。不離開時為 null。
     */
    fun reasonToLeave(
        previous: MouseModePlayerCondition,
        current: MouseModePlayerCondition,
        matchRunning: Boolean,
    ): MouseModeLeaveReason? = when {
        !current.alive -> MouseModeLeaveReason.DIED
        current.dimensionId != previous.dimensionId -> MouseModeLeaveReason.TELEPORTED
        !current.inReach && jumped(previous, current) -> MouseModeLeaveReason.TELEPORTED
        !matchRunning -> MouseModeLeaveReason.MATCH_ENDED
        current.hurtTicks > previous.hurtTicks -> MouseModeLeaveReason.HURT
        !current.inReach -> MouseModeLeaveReason.TOO_FAR
        else -> null
    }

    /** 兩個 tick 之間移動的距離是否遠到只可能是傳送。 */
    private fun jumped(previous: MouseModePlayerCondition, current: MouseModePlayerCondition): Boolean {
        val dx = current.x - previous.x
        val dy = current.y - previous.y
        val dz = current.z - previous.z
        return dx * dx + dy * dy + dz * dz >= TELEPORT_DISTANCE * TELEPORT_DISTANCE
    }

    /** 一個 tick 內移動這麼遠就算傳送，單位是格。 */
    private const val TELEPORT_DISTANCE: Double = 8.0
}
