package com.doublemoon1119.mahjongcraft.rules.hongkong.logic

import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.TileValue
import com.doublemoon1119.mahjongcraft.logic.module.DeclarationEffect
import com.doublemoon1119.mahjongcraft.logic.module.PositionRules
import com.doublemoon1119.mahjongcraft.logic.module.PositionView
import com.doublemoon1119.mahjongcraft.logic.module.WinValue
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.component.HongKongPlayerComponentViews
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongPlayerTileAreaIds
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongRuleConfig
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.scoring.HongKongHandValueCalculator
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.scoring.HongKongHandValueContext
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.scoring.HongKongPaymentCalculator

/**
 * 香港麻將的規則查詢，食糊價值與正式結算使用同一套計番與付分計算。
 *
 * - 沒有達到起糊番數，或是過水期間放過的牌，不能食糊。
 * - 需要食糊當下才能確定的情境不列入：槓上自摸、搶槓、海底撈月、天糊與地糊。
 * - 包牌只改變由誰付分，不改變食糊者得到的分數。
 * - 沒有宣告，也沒有因為自己打過而不能食的牌。
 *
 * @property config 規則設定。
 */
class HongKongPositionRules(private val config: HongKongRuleConfig) : PositionRules {
    private val handValueCalculator = HongKongHandValueCalculator(config.minimumWinConstraint)

    /** 依計分設定計算付分。 */
    private val payments = HongKongPaymentCalculator(config.scoreConfig)

    override fun winValue(
        view: PositionView,
        hand: Hand,
        winningTile: TileValue,
        isTsumo: Boolean,
        declarations: Set<GameAction.Extension>,
    ): WinValue {
        val self = view.evaluator
        if (!isTsumo && winningTile.tile in self.componentViews[HongKongPlayerComponentViews.PASSED_WINS]?.tiles.orEmpty()) return WinValue.NotWinnable
        val result = handValueCalculator.calculate(
            context = HongKongHandValueContext(
                hand = hand,
                winningTileValue = winningTile,
                isTsumo = isTsumo,
                roundWind = view.snapshot.prevalentWind,
                seatWind = self.seatWind,
                useFlowerTiles = config.useFlowerTiles,
                flowers = self.tileAreas.firstOrNull { it.id == HongKongPlayerTileAreaIds.FLOWERS }?.tiles.orEmpty().mapNotNull { it.tile },
            ),
        )
        if (!result.isWinningHand) return WinValue.NotWinnable
        val opponentIds = view.snapshot.players.map { it.id }.filter { it != self.id }
        val payment = if (isTsumo) {
            payments.forSelfDraw(result.totalFan, opponentIds, liablePlayerId = null)
        } else {
            payments.forDiscard(result.totalFan, opponentIds, discarderId = opponentIds.first())
        }
        return WinValue.Points(payment.totalGained)
    }

    override fun declarationEffect(view: PositionView, action: GameAction.Extension): DeclarationEffect = DeclarationEffect.NONE
}
