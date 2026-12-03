package com.doublemoon1119.mahjongcraft.logic.judgment

import com.doublemoon1119.mahjongcraft.logic.base.Tile

/**
 * 表示向聽數計算結果的 sealed class。
 *
 * 用清晰的狀態機表達手牌的三種狀態：已胡牌、聽牌、n向聽。
 * 每種狀態攜帶不同的資訊供上層邏輯使用。
 *
 * @see ShantenCalculator 向聽數計算器
 */
sealed class ShantenResult {

    /**
     * 手牌已完成（可胡牌）。
     */
    data object Complete : ShantenResult()

    /**
     * 手牌已聽牌（聽牌中）。
     *
     * @property winningTiles 玩家可以胡的牌列表（即「聽牌」列表）。每種可胡的牌面只列一次，不要重複列出同一張牌。
     */
    data class Tenpai(
        val winningTiles: List<Tile>,
    ) : ShantenResult()

    /**
     * 手牌尚未聽牌。
     *
     * @property shanten 距離聽牌還差幾張牌（即「向聽數」），至少為 1。
     *                  例如：1 表示還差 1 張牌即可聽牌。
     * @throws IllegalArgumentException [shanten] 小於 1 時。
     */
    data class NotTenpai(
        val shanten: Int,
    ) : ShantenResult() {
        init {
            require(shanten >= 1) { "Shanten of a hand that is not ready must be at least 1: $shanten" }
        }
    }
}
