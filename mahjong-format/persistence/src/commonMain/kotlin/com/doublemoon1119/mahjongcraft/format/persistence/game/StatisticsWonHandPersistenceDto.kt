package com.doublemoon1119.mahjongcraft.format.persistence.game

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 對局數據中一次和牌的牌面與詳情的保存資料，不含局內牌張的身分。
 *
 * @property size 規則判斷的大小。
 * @property points 由這次和牌得到的分數。
 * @property standingTiles 不含和牌張的立牌。
 * @property winningTile 和牌張。沒有時為 null。
 * @property melds 副露，依宣告順序排列。
 * @property detailFields 規則的和牌詳情。
 */
@Serializable
@SerialName("statistics_won_hand")
data class StatisticsWonHandPersistenceDto(
    val size: Int,
    val points: Int,
    val standingTiles: List<TileFaceViewPersistenceDto>,
    val winningTile: TileFaceViewPersistenceDto?,
    val melds: List<Meld>,
    val detailFields: List<HistoryWinDetailFieldPersistenceDto>,
) {
    /**
     * 一組副露。
     *
     * @property tiles 依擺出順序排列的牌面。
     * @property faceDownIndexes 以牌背呈現的牌在 [tiles] 中的位置。
     */
    @Serializable
    @SerialName("statistics_won_meld")
    data class Meld(
        val tiles: List<TileFaceViewPersistenceDto>,
        val faceDownIndexes: List<Int>,
    )
}
