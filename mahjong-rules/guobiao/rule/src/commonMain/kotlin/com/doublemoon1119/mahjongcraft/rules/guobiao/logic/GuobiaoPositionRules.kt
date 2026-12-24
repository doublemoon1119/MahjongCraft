package com.doublemoon1119.mahjongcraft.rules.guobiao.logic

import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.MeldType
import com.doublemoon1119.mahjongcraft.logic.base.TileValue
import com.doublemoon1119.mahjongcraft.logic.module.DeclarationEffect
import com.doublemoon1119.mahjongcraft.logic.module.PositionRules
import com.doublemoon1119.mahjongcraft.logic.module.PositionView
import com.doublemoon1119.mahjongcraft.logic.module.WinValue
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoPlayerTileAreaIds
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoRuleConfig
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.scoring.GuobiaoHandValueCalculator
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.scoring.GuobiaoHandValueContext
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.scoring.GuobiaoPaymentCalculator
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.scoring.GuobiaoWinSituation
import kotlin.uuid.Uuid

/**
 * 國標麻將的規則查詢，和牌價值與正式結算使用同一套計番與付款計算。
 *
 * - 沒有達到起和番數時不能和牌。
 * - 和別人的牌時，無論由誰打出，三位對手付款的總和都相同。
 * - 和絕張依目前亮出的牌計入。最後一張牌、槓上開花與搶槓和要等和牌當下才能確定，不列入。
 * - 沒有宣告，也沒有因為打過或放過而不能和的牌。
 *
 * @param config 規則設定。
 */
class GuobiaoPositionRules(config: GuobiaoRuleConfig) : PositionRules {
    private val handValueCalculator = GuobiaoHandValueCalculator(config.minimumWinConstraint)

    override fun winValue(
        view: PositionView,
        hand: Hand,
        winningTile: TileValue,
        isTsumo: Boolean,
        declarations: Set<GameAction.Extension>,
    ): WinValue {
        val self = view.evaluator
        val result = handValueCalculator.calculate(
            context = GuobiaoHandValueContext(
                hand = hand,
                winningTileValue = winningTile,
                isTsumo = isTsumo,
                roundWind = view.snapshot.prevalentWind,
                seatWind = self.seatWind,
                flowers = self.tileAreas.firstOrNull { it.id == GuobiaoPlayerTileAreaIds.FLOWERS }?.tiles.orEmpty().mapNotNull { it.tile },
                situation = GuobiaoWinSituation(isLastOfItsKind = isLastOfItsKind(view, hand, winningTile)),
            ),
        )
        if (!result.isWinningHand) return WinValue.NotWinnable
        val opponentIds = view.snapshot.players.map { it.id }.filter { it != self.id }
        val payment = GuobiaoPaymentCalculator.calculate(
            opponentIds = opponentIds,
            totalFan = result.totalFan,
            discarderId = if (isTsumo) null else opponentIds.first(),
        )
        return WinValue.Points(payment.totalGained)
    }

    override fun declarationEffect(view: PositionView, action: GameAction.Extension): DeclarationEffect = DeclarationEffect.NONE

    /** 補花後，那張花牌擺在自己面前，和牌時多算一番。 */
    override fun afterTileSetAside(view: PositionView, tileId: Uuid): PositionView = view.withTileSetAside(tileId, GuobiaoPlayerTileAreaIds.FLOWERS)

    /**
     * 判斷和牌張的另外三張是否已經亮在桌面上。
     *
     * @param view 目前看得到的局面。
     * @param hand 假設的手牌，用來排除還在手中的牌。
     * @param winningTile 和牌張。
     * @return 另外三張都已亮出、且手中沒有同一種牌時為 true。
     */
    private fun isLastOfItsKind(view: PositionView, hand: Hand, winningTile: TileValue): Boolean {
        if (hand.standingTiles.any { it.tile == winningTile.tile }) return false
        val shown = view.snapshot.players.flatMap { player ->
            val melds = player.hand.melds.filter { it.type != MeldType.ClosedKan }
            player.discardPile.entries.map { it.tile } + melds.flatMap { it.tiles }
        }
        return shown.filter { it.tile == winningTile.tile }.distinctBy { it.id }.size == 3
    }
}
