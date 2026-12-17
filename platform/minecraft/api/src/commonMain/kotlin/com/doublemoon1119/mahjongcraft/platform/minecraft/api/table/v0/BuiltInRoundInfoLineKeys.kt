package com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0

/** 不屬於任何規則的局況行，由 MahjongCraft 的規則中立整合登記，任何規則都可以使用。 */
object BuiltInRoundInfoLineKeys {
    /** 目前是第幾局，不帶場風或圈風。參數為局數。 */
    const val ROUND_NUMBER: String = "mahjongcraft:round_number"

    /** 牌牆剩餘張數。參數為張數。 */
    const val WALL_REMAINING: String = "mahjongcraft:wall_remaining"
}
