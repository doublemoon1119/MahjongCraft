package com.doublemoon1119.mahjongcraft.rules.sichuan.flow.server

import com.doublemoon1119.mahjongcraft.flow.common.game.model.ContinuingWinSettlementDetail
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinRoundContinuationContext
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinRoundDirective
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.ContinuingWinTileAreaProvider
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.WinRoundContinuationResolver
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.table.WinnerHand
import com.doublemoon1119.mahjongcraft.logic.table.WinnerHandAudience
import com.doublemoon1119.mahjongcraft.logic.table.WinnerHandPose
import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanAfterWin
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanPlayerTileAreaIds
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleModuleIds

/**
 * 四川麻將和牌後本局是否繼續：
 *
 * - 血戰到底：和牌的玩家離開牌局，其他人繼續打，只剩一人時結束。
 * - 血流成河：和牌的玩家留在牌局中繼續打，打到牌牆摸完。
 * - 一人和牌即結束：本局結束。
 *
 * 繼續時由最後一位和牌者的下一位仍在牌局中的玩家摸牌。一炮多響時依點炮者的順序取最後一位和牌者。
 * 贏家的手牌：
 *
 * - 血戰到底：和牌時倒牌給所有人看，演出之後蓋起來，仍對所有人公開。
 * - 血流成河：和牌時不倒牌，手牌照常立著、只有自己看得到。
 *
 * 本局繼續時，和下的牌移到贏家面前的 [SichuanPlayerTileAreaIds.WON_TILES]。
 * 兩種玩法在和牌當下都只列出分數變化，每次和牌的詳情在本局結束時依和牌先後一起列出。
 */
object SichuanWinContinuationResolver :
    WinRoundContinuationResolver,
    ContinuingWinTileAreaProvider {
    override val id: String = MahjongCraftMetadata.id("sichuan/after_win")
    override val ruleModuleId: String = SichuanRuleModuleIds.SICHUAN
    override val priority: Int = 0
    override val wonTileAreaId: String = SichuanPlayerTileAreaIds.WON_TILES

    override fun resolve(context: WinRoundContinuationContext, ruleModule: MahjongRuleModule<*>): WinRoundDirective? {
        val config = ruleModule.config as? SichuanRuleConfig ?: return null
        val state = context.settledTableState
        val newlyFinished = when (config.afterWin) {
            SichuanAfterWin.ROUND_ENDS -> return WinRoundDirective.EndRound
            SichuanAfterWin.BLOOD_BATTLE -> context.winnerPlayerIds
            SichuanAfterWin.BLOOD_FLOW -> emptySet()
        }
        val remaining = state.activePlayers.filterNot { it.id in newlyFinished }
        if (remaining.size <= 1) return WinRoundDirective.EndRound
        val lastWinner = context.ronDiscarderId?.let { state.playersInTurnOrderFrom(it, context.winnerPlayerIds).last() } ?: context.winnerPlayerIds.single()
        // 自摸的和牌者仍是目前玩家，不能先把他標成離開再找下一位，所以直接在剩下的玩家中依座位順序找。
        val nextPlayerId = state.playersInTurnOrderFrom(lastWinner, remaining.mapTo(mutableSetOf()) { it.id }).first { it != lastWinner }
        val bloodFlow = config.afterWin == SichuanAfterWin.BLOOD_FLOW
        return WinRoundDirective.ContinueRound(
            newlyFinishedPlayerIds = newlyFinished,
            nextPlayerId = nextPlayerId,
            settlementDetail = ContinuingWinSettlementDetail.DETAILS_AT_ROUND_END,
            revealsWinnerHands = !bloodFlow,
            winnerHand = if (bloodFlow) {
                WinnerHand(WinnerHandPose.STANDING, WinnerHandAudience.OWNER)
            } else {
                WinnerHand(WinnerHandPose.CONCEALED, WinnerHandAudience.EVERYONE)
            },
        )
    }
}
