package com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform

import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailField
import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import com.doublemoon1119.mahjongcraft.logic.base.TileFaceView

/**
 * 一次和牌的大小、牌面與詳情，不含局內牌張的身分。
 *
 * @property size 規則判斷的大小，同一個規則中越大表示和得越大。
 * @property points 由這次和牌得到的分數。
 * @property standingTiles 不含和牌張的立牌，依規則的牌序排列。沒有記錄手牌時為空清單。
 * @property winningTile 和牌張。沒有和牌張或沒有記錄手牌時為 null。
 * @property melds 副露，依宣告順序排列。
 * @property detailFields 規則的和牌詳情。
 */
@MahjongCraftPlatformApi
data class StatisticsWonHand(
    val size: Int,
    val points: Int,
    val standingTiles: List<TileFaceView>,
    val winningTile: TileFaceView?,
    val melds: List<StatisticsWonMeld>,
    val detailFields: List<WinSettlementDetailField>,
)
