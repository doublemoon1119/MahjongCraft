package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode

/** 滑鼠模式本局資訊的範例，示範牌桌也使用相同的內容。 */
internal object MouseModeInfoPreview {
    /** 局數。 */
    const val ROUND_NUMBER: Int = 1

    /** 還能摸的張數，不包含王牌。 */
    const val WALL_REMAINING: Int = 56

    /** 牌牆中翻開的牌的牌面資源鍵。 */
    const val INDICATOR: String = "p5"

    /** 牌牆最多翻開幾張牌。 */
    const val MAXIMUM_INDICATORS: Int = 5
}
