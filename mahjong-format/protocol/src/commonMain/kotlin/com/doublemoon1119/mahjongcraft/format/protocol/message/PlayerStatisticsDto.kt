package com.doublemoon1119.mahjongcraft.format.protocol.message

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 一位玩家的對局數據合計。只傳送次數，比例由接收端計算。
 *
 * @property roundCount 局數。
 * @property wonRoundCount 和牌的局數。
 * @property selfDrawnRoundCount 有自摸和牌的局數。
 * @property dealtInRoundCount 放銃的局數。
 * @property playerCount 這些對局中最多的玩家人數，也就是最後一名的名次。沒有對局時為 0。
 * @property matchCountByRank 以最終名次索引的對局數，名次從 1 開始。沒有拿過的名次不列出。
 * @property recentRanks 最近幾場的最終名次，最近結束的在前。
 * @property items 規則登記的統計項目，依顯示順序排列。
 * @property patternFieldId 列出和牌條目的詳情欄位 ID，用來取得條目的顯示名稱。這個規則不累計和牌條目時為 null。
 * @property patternCounts 以和牌條目 ID 索引的達成次數。沒有達成過的條目不列出。
 * @property recentLargestWin 最近幾場中最大的和牌。沒有和牌時為 null。
 */
@Serializable
@SerialName("player_statistics")
data class PlayerStatisticsDto(
    val roundCount: Int,
    val wonRoundCount: Int,
    val selfDrawnRoundCount: Int,
    val dealtInRoundCount: Int,
    val playerCount: Int,
    val matchCountByRank: Map<Int, Int>,
    val recentRanks: List<Int>,
    val items: List<PlayerStatisticsItemDto>,
    val patternFieldId: String?,
    val patternCounts: Map<String, Int>,
    val recentLargestWin: StatisticsWonHandDto?,
)
