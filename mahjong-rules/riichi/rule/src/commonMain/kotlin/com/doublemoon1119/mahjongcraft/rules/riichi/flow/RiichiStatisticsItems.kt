package com.doublemoon1119.mahjongcraft.rules.riichi.flow

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.PlayerStatisticsItem
import com.doublemoon1119.mahjongcraft.logic.module.BuiltInPaymentReasonIds
import com.doublemoon1119.mahjongcraft.logic.table.BuiltInMatchEndReasonIds
import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.action.RiichiGameAction

/** 日麻的玩家統計項目，四人與三人日麻共用。 */
object RiichiStatisticsItems {
    /** 立直率：宣告過立直的局數占全部局數的比例。 */
    val RIICHI_RATE: String = MahjongCraftMetadata.id("riichi/statistics/riichi_rate")

    /** 平均打點：每次和牌得到的點數，不含本場與供託。 */
    val WIN_POINTS: String = MahjongCraftMetadata.id("riichi/statistics/win_points")

    /** 被飛率：對局因有人被飛而結束，而且自己的點數低於門檻的對局占全部對局的比例。 */
    val BUSTED_RATE: String = MahjongCraftMetadata.id("riichi/statistics/busted_rate")

    /** 依顯示順序排列的項目。 */
    internal val ALL: List<PlayerStatisticsItem> = listOf(
        PlayerStatisticsItem.RoundShare(RIICHI_RATE) { it.extensionActionId == RiichiGameAction.Riichi.id },
        PlayerStatisticsItem.WinAverage(WIN_POINTS) { win ->
            win.paymentReasons.firstOrNull { it.reasonId == BuiltInPaymentReasonIds.WIN }?.amount ?: win.scoreChange
        },
        PlayerStatisticsItem.MatchShare(BUSTED_RATE) { result ->
            val threshold = result.ruleConfig.scoreConfig.bustThreshold
            result.reasonId == BuiltInMatchEndReasonIds.PLAYER_BUSTED && threshold != null && result.finalScore < threshold
        },
    )
}
