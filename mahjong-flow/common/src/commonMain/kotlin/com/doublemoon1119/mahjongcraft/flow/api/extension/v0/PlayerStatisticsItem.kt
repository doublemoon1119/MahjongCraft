package com.doublemoon1119.mahjongcraft.flow.api.extension.v0

import com.doublemoon1119.mahjongcraft.logic.id.NamespacedId

/**
 * 規則登記的一個玩家統計項目，例如日麻的立直率。
 *
 * - 只有打完的對局列入，每位玩家分開累計。
 * - 對局進行中與日後由牌譜補算時都會呼叫判斷，兩者必須得到相同結果：只依傳入的資料判斷，不讀取外部狀態、不做 I/O。
 * - 判斷丟出可隔離的失敗時，那一次不列入這個項目，對局與其他項目不受影響。
 */
sealed interface PlayerStatisticsItem {
    /** 項目的完整 namespaced ID。登記後不可改變，已保存的次數以它辨識。 */
    val id: String

    /**
     * 玩家做過某種動作的局數占全部局數的比例。同一局做過多次算一局。
     *
     * @property id 項目的完整 namespaced ID。
     * @property counts 判斷一個已成立的動作是否列入。
     */
    class RoundShare(override val id: String, val counts: (StatisticsAction) -> Boolean) : PlayerStatisticsItem {
        init {
            requireValidId(id)
        }
    }

    /**
     * 玩家每次和牌的平均數值，例如平均打點。
     *
     * @property id 項目的完整 namespaced ID。
     * @property amount 取得一次和牌的數值。不列入平均的和牌回傳 null。
     */
    class WinAverage(override val id: String, val amount: (StatisticsWin) -> Int?) : PlayerStatisticsItem {
        init {
            requireValidId(id)
        }
    }

    /**
     * 符合條件的和牌次數，例如役滿和牌次數。只累計次數，不在對局數據畫面顯示，供擴充查詢與進度條件使用。
     *
     * @property id 項目的完整 namespaced ID。
     * @property counts 判斷一次和牌是否列入。
     */
    class WinCount(override val id: String, val counts: (StatisticsWin) -> Boolean) : PlayerStatisticsItem {
        init {
            requireValidId(id)
        }
    }

    /**
     * 最終結果符合條件的對局占全部對局的比例，例如被飛率。
     *
     * @property id 項目的完整 namespaced ID。
     * @property counts 判斷玩家一場對局的最終結果是否列入。
     */
    class MatchShare(override val id: String, val counts: (StatisticsMatchResult) -> Boolean) : PlayerStatisticsItem {
        init {
            requireValidId(id)
        }
    }
}

/**
 * 確認項目 ID 的格式。
 *
 * @param id 項目 ID。
 */
private fun requireValidId(id: String) = NamespacedId.requireValid(id) { "Player statistics item ID must be namespaced: $id" }
