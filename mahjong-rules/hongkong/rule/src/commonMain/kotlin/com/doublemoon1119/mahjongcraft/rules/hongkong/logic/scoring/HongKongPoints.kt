package com.doublemoon1119.mahjongcraft.rules.hongkong.logic.scoring

import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongPointScale
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.fan.HongKongFanType

/**
 * 番數對應的分數。
 *
 * 半辣上依香港麻雀協會的分數表：4 番以下每番加倍，之後每兩番加倍。
 * 協會的表從 3 番開始，1 番與 2 番依同樣的倍率往下推算。辣辣上從 1 番起每番加倍。
 *
 * @param scale 番數增加時分數的倍率。
 */
class HongKongPoints(scale: HongKongPointScale) {
    /** 1 番到上限的出銃分數。 */
    private val discardPoints: List<Int> = when (scale) {
        HongKongPointScale.HalfSpicy -> listOf(8, 16, 32, 64, 96, 128, 192, 256, 384, 512)
        HongKongPointScale.FullSpicy -> listOf(8, 16, 32, 64, 128, 256, 512, 1024, 2048, 4096)
    }

    /**
     * 食出銃時，食糊者得到的分數。
     *
     * @param totalFan 套用上限後的番數。
     * @return 得到的分數。
     */
    fun forDiscard(totalFan: Int): Int {
        require(totalFan in 1..HongKongFanType.MAX_FAN) { "Fan ($totalFan) must be between 1 and ${HongKongFanType.MAX_FAN}" }
        return discardPoints[totalFan - 1]
    }

    /**
     * 自摸時，每位對手支付的分數，為出銃的一半。
     *
     * @param totalFan 套用上限後的番數。
     * @return 每位對手支付的分數。
     */
    fun forSelfDraw(totalFan: Int): Int = forDiscard(totalFan) / 2
}
