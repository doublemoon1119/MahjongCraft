package com.doublemoon1119.mahjongcraft.flow.api.statistics.v0

import com.doublemoon1119.mahjongcraft.flow.api.event.v0.platform.ReadOnlyMapSnapshot
import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import kotlin.jvm.JvmSynthetic
import kotlin.uuid.Uuid

/**
 * 一位玩家在一個規則的累計對局數據，取得後不再改變。
 *
 * - 只計算打完的對局。進行中與中途終止的對局，以及用過除錯工具的對局不列入。
 * - 伺服器停止記錄期間的對局，在恢復記錄後才由保留的牌譜補算。
 * - 伺服器異常停止後載入較舊的存檔時，存檔中還沒打完的對局會撤回，數字可能變少。
 * - 內容不受玩家的公開設定限制。顯示給其他玩家之前，由使用者自行確認玩家是否願意公開。
 *
 * @property playerId 玩家 UUID。
 * @property ruleModuleId 規則模組的 namespaced ID。
 * @property matchCount 對局數。
 * @property roundCount 局數。
 * @property wonRoundCount 和牌的局數。同一局和牌多次算一局。
 * @property selfDrawnRoundCount 有自摸和牌的局數。
 * @property dealtInRoundCount 放銃的局數。一炮多響算一局。
 * @property matchCountByRank 以最終名次索引的對局數，名次從 1 開始。沒有拿過的名次不列出。
 * @property patternCounts 以和牌條目 ID 索引的達成次數，例如日麻的役種。沒有達成過的條目不列出。
 * @property items 以項目 ID 索引、規則登記的統計項目累計。沒有資料的項目不列出。
 */
class PlayerStatisticsTotals private constructor(
    val playerId: Uuid,
    val ruleModuleId: String,
    val matchCount: Int,
    val roundCount: Int,
    val wonRoundCount: Int,
    val selfDrawnRoundCount: Int,
    val dealtInRoundCount: Int,
    val matchCountByRank: Map<Int, Int>,
    val patternCounts: Map<String, Int>,
    val items: Map<String, PlayerStatisticsItemTotal>,
) {
    /** MahjongCraft 內部建立累計對局數據的入口。 */
    @MahjongCraftPlatformApi
    companion object {
        /**
         * 建立累計對局數據，各映射複製為無法修改的快照。
         *
         * @param playerId 玩家 UUID。
         * @param ruleModuleId 規則模組的 namespaced ID。
         * @param roundCount 局數。
         * @param wonRoundCount 和牌的局數。
         * @param selfDrawnRoundCount 有自摸和牌的局數。
         * @param dealtInRoundCount 放銃的局數。
         * @param matchCountByRank 以最終名次索引的對局數。
         * @param patternCounts 以和牌條目 ID 索引的達成次數。
         * @param items 以項目 ID 索引的累計。
         * @return 累計對局數據。
         */
        @JvmSynthetic
        fun create(
            playerId: Uuid,
            ruleModuleId: String,
            roundCount: Int,
            wonRoundCount: Int,
            selfDrawnRoundCount: Int,
            dealtInRoundCount: Int,
            matchCountByRank: Map<Int, Int>,
            patternCounts: Map<String, Int>,
            items: Map<String, PlayerStatisticsItemTotal>,
        ): PlayerStatisticsTotals = PlayerStatisticsTotals(
            playerId = playerId,
            ruleModuleId = ruleModuleId,
            matchCount = matchCountByRank.values.sum(),
            roundCount = roundCount,
            wonRoundCount = wonRoundCount,
            selfDrawnRoundCount = selfDrawnRoundCount,
            dealtInRoundCount = dealtInRoundCount,
            matchCountByRank = ReadOnlyMapSnapshot(matchCountByRank),
            patternCounts = ReadOnlyMapSnapshot(patternCounts),
            items = ReadOnlyMapSnapshot(items),
        )
    }
}
