package com.doublemoon1119.mahjongcraft.rules.sichuan.logic

import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.TileValue
import com.doublemoon1119.mahjongcraft.logic.module.DeclarationEffect
import com.doublemoon1119.mahjongcraft.logic.module.PositionRules
import com.doublemoon1119.mahjongcraft.logic.module.PositionView
import com.doublemoon1119.mahjongcraft.logic.module.WinValue
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.component.SichuanPlayerComponentViews
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.scoring.SichuanHandValueCalculator
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.scoring.SichuanHandValueContext
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.scoring.SichuanPaymentCalculator
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.scoring.SichuanWinSituation

/**
 * 四川麻將的規則查詢。
 *
 * - 和牌價值與正式結算使用同一套計番與付款計算，包含缺門、封頂與起和番數。
 * - 自摸由其他仍在牌局中的玩家付款，已經和牌離場的玩家不付。榮和時付款者未定，但每位放槍者付的金額相同，取一家的付款。
 *   沒有仍在牌局中的對手時不能和。
 * - 需要出牌先後才能判斷的情境不列入：槓上開花、槓上炮、搶槓、海底與天胡、地胡。
 * - 放過和牌後、到下次摸牌前，番數沒有超過放過番數的榮和視為不能和；自摸不受限制。
 * - 沒有宣告，沒有不能榮和的牌，也沒有依牌張加計的打點。對手缺門的牌由對手模型判斷。
 *
 * @property config 本局四川麻將規則設定。
 */
class SichuanPositionRules(private val config: SichuanRuleConfig) : PositionRules {
    private val handValueCalculator = SichuanHandValueCalculator(config)

    override fun winValue(
        view: PositionView,
        hand: Hand,
        winningTile: TileValue,
        isTsumo: Boolean,
        declarations: Set<GameAction.Extension>,
    ): WinValue {
        val self = view.evaluator
        val result = handValueCalculator.calculate(
            context = SichuanHandValueContext(
                hand = hand,
                winningTileValue = winningTile,
                isTsumo = isTsumo,
                roundWind = view.snapshot.prevalentWind,
                seatWind = self.seatWind,
                voidSuit = self.componentViews[SichuanPlayerComponentViews.VOID_SUIT],
                situation = SichuanWinSituation(),
            ),
        )
        if (!result.isWinningHand) return WinValue.NotWinnable
        val passedFan = self.componentViews[SichuanPlayerComponentViews.PASSED_WIN_FAN]
        if (!isTsumo && passedFan != null && result.totalFan <= passedFan) return WinValue.NotWinnable
        val opponentIds = view.snapshot.players.map { it.id }.filter { it != self.id && it !in view.snapshot.finishedPlayerIds }
        val payerIds = if (isTsumo) opponentIds else opponentIds.take(1)
        if (payerIds.isEmpty()) return WinValue.NotWinnable
        val payment = SichuanPaymentCalculator.calculate(
            config = config.scoreConfig,
            payerIds = payerIds,
            totalFan = result.totalFan,
            isTsumo = isTsumo,
        )
        return WinValue.Points(payment.totalGained)
    }

    override fun declarationEffect(view: PositionView, action: GameAction.Extension): DeclarationEffect = DeclarationEffect.NONE
}
