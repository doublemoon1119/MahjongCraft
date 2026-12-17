package com.doublemoon1119.mahjongcraft.extension.testing.v0.rule

import com.doublemoon1119.mahjongcraft.logic.base.ExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.TileOrder
import com.doublemoon1119.mahjongcraft.logic.judgment.HandValueCalculator
import com.doublemoon1119.mahjongcraft.logic.judgment.HandValueContextCalculator
import com.doublemoon1119.mahjongcraft.logic.judgment.LegalActionValidator
import com.doublemoon1119.mahjongcraft.logic.judgment.ShantenCalculator
import com.doublemoon1119.mahjongcraft.logic.judgment.ShantenResult
import com.doublemoon1119.mahjongcraft.logic.module.ExhaustiveDrawSettlementResult
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.module.PointPotCollection
import com.doublemoon1119.mahjongcraft.logic.module.WinResolutionResult
import com.doublemoon1119.mahjongcraft.logic.module.WinSettlementResult
import com.doublemoon1119.mahjongcraft.logic.table.DiscardPile
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TileWallFactory
import kotlin.uuid.Uuid

/**
 * 最簡測試規則：沒有骰子與吃碰槓，只有摸打、自摸與牌山摸完的流局。
 *
 * - 自摸時其他每位玩家各付 [MinimalTestRuleConfig.paymentPerPlayer]。
 * - 牌山摸完時流局，不移動分數。
 *
 * @property id 規則模組識別碼。
 * @property config 規則設定。
 */
internal class MinimalTestRuleModule(
    override val id: String,
    override val config: MinimalTestRuleConfig,
) : MahjongRuleModule<MinimalTestRuleConfig> {
    override val tileOrder: TileOrder = MinimalTestTileOrder

    override fun createWallFactory(playerCount: Int): TileWallFactory = MinimalTestWallFactory

    override fun createDiscardPile(): DiscardPile<*> = MinimalTestDiscardPile()

    override fun createShantenCalculator(): ShantenCalculator = MinimalTestShantenCalculator

    override fun createLegalActionValidator(): LegalActionValidator = MinimalTestLegalActionValidator

    override fun createHandValueCalculator(): HandValueCalculator<*, *> = MinimalTestHandValueCalculator

    override fun createHandValueContextCalculator(): HandValueContextCalculator<*, *> = MinimalTestHandValueContextCalculator

    override fun declareTsumo(tableState: TableState, player: MahjongPlayer): WinResolutionResult? {
        if (player.hand.lastDrawn == null || MinimalTestShantenCalculator.calculate(player.hand) !is ShantenResult.Complete) return null
        val payments = tableState.players.filter { it.id != player.id }.associate { it.id to config.paymentPerPlayer }
        return WinResolutionResult(
            settlement = WinSettlementResult(payments.values.sum(), payments),
            handValueResult = MinimalTestHandValueResult,
        )
    }

    override fun declareRon(
        tableState: TableState,
        player: MahjongPlayer,
        winningTile: IdentifiedTile,
        discarderId: Uuid,
        isRobbingKan: Boolean,
    ): WinResolutionResult? = null

    override fun collectStickPot(tableState: TableState): PointPotCollection? = null

    override fun declareExhaustiveDraw(tableState: TableState): ExhaustiveDrawSettlementResult? = if (tableState.tileWall.remainingCount == 0) {
        ExhaustiveDrawSettlementResult(
            reason = MinimalTestExhaustiveDrawReason,
            tenpaiPlayerIds = emptySet(),
            stickPotCollectorPlayerIds = emptySet(),
            scoreDeltas = emptyMap(),
        )
    } else {
        null
    }

    override fun resolveMultiRonAbortiveDraw(declaredPlayerCount: Int): ExhaustiveDrawReason? = null
}
