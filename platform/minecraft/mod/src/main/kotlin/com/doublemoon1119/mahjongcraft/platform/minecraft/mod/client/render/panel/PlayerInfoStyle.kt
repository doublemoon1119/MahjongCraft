package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel

/** 各處玩家資訊共用的配色與標記。 */
internal object PlayerInfoStyle {
    /** 自風的文字顏色。 */
    const val WIND_COLOR: Int = 0xFFFFD45A.toInt()

    /** 莊家標記的顏色。 */
    const val DEALER_COLOR: Int = 0xFFFF9D45.toInt()

    /** 分數的文字顏色。 */
    const val SCORE_COLOR: Int = 0xFFF3F3F3.toInt()

    /** 莊家的標記。 */
    const val DEALER_MARK: String = "●"
}
