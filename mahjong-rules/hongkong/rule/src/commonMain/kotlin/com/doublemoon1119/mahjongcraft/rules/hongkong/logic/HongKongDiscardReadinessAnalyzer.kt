package com.doublemoon1119.mahjongcraft.rules.hongkong.logic

import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.judgment.DiscardReadinessAnalysis
import com.doublemoon1119.mahjongcraft.logic.judgment.DiscardReadinessAnalyzer
import com.doublemoon1119.mahjongcraft.logic.judgment.HandReadinessAnalysis
import com.doublemoon1119.mahjongcraft.logic.judgment.ShantenResult
import com.doublemoon1119.mahjongcraft.logic.judgment.WaitingTileAvailability
import com.doublemoon1119.mahjongcraft.logic.judgment.WaitingTileAvailabilityIds
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.component.HongKongPlayerComponents
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongRuleConfig
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.judgment.HongKongShantenCalculator
import kotlin.uuid.Uuid

/**
 * 香港麻將的手牌分析器，列出目前手牌或假想捨牌後聽的牌、剩餘張數，以及目前能怎麼食糊。
 *
 * @param config 規則設定。
 */
class HongKongDiscardReadinessAnalyzer(config: HongKongRuleConfig) : DiscardReadinessAnalyzer {
    private val shantenCalculator = HongKongShantenCalculator()
    private val winEvaluation = HongKongWinEvaluation(config)

    override fun analyzeCurrentHand(
        tableState: TableState,
        player: MahjongPlayer,
        visibleTiles: List<IdentifiedTile>,
    ): HandReadinessAnalysis? {
        val passed = player.components[HongKongPlayerComponents.PASSED_WINS]?.tiles.orEmpty()
        return waitingTiles(tableState, player, visibleTiles, passed)?.let { HandReadinessAnalysis(waitingTiles = it, statusIndicatorId = null) }
    }

    override fun analyze(
        tableState: TableState,
        player: MahjongPlayer,
        visibleTiles: List<IdentifiedTile>,
    ): List<DiscardReadinessAnalysis> {
        val passed = player.components[HongKongPlayerComponents.PASSED_WINS]?.tiles.orEmpty()
        val drawnWin = player.hand.lastDrawn?.takeIf { drawn ->
            winEvaluation.evaluateSelfDraw(tableState, player.copy(hand = player.hand.copy(lastDrawn = null)), drawn).isWinningHand
        }
        return player.hand.standingTiles.mapNotNull { discard ->
            val discardResult = player.hand.discardById(discard.id) ?: return@mapNotNull null
            val discardedPlayer = player.copy(hand = discardResult.hand, discardPile = player.discardPile.discardTile(discardResult.tile))
            // 摸到能食糊的牌卻把它打出，也算放過這種牌。
            val passedAfterDiscard = if (drawnWin?.tile == discard.tile) passed + discard.tile else passed
            waitingTiles(tableState, discardedPlayer, visibleTiles, passedAfterDiscard)?.let { waitingTiles ->
                DiscardReadinessAnalysis(discardTileId = discard.id, waitingTiles = waitingTiles, statusIndicatorId = null)
            }
        }
    }

    /**
     * 列出手牌聽的牌。
     *
     * @param tableState 目前桌況。
     * @param player 手牌不含食糊牌的玩家。
     * @param visibleTiles 這位玩家看得到牌面的牌。
     * @param passed 過水期間不能食的牌。
     * @return 每張聽的牌的剩餘張數與食糊資格。沒有聽牌時為 null。
     */
    private fun waitingTiles(
        tableState: TableState,
        player: MahjongPlayer,
        visibleTiles: List<IdentifiedTile>,
        passed: Set<Tile>,
    ): List<WaitingTileAvailability>? {
        val waits = (shantenCalculator.calculate(player.hand) as? ShantenResult.Tenpai)?.winningTiles ?: return null
        val visibleCounts = visibleTiles.distinctBy { it.id }.groupingBy { it.tile }.eachCount()
        return waits.map { tile ->
            val waitingTile = IdentifiedTile(Uuid.random(), tile)
            WaitingTileAvailability(
                tile = tile,
                remainingCount = (COPIES_PER_TILE - (visibleCounts[tile] ?: 0)).coerceAtLeast(0),
                winAvailability = when {
                    !winEvaluation.evaluateWait(tableState, player, waitingTile, isTsumo = true).isWinningHand -> StatusIds.WIN_BELOW_MINIMUM
                    tile in passed -> StatusIds.WIN_PASSED
                    winEvaluation.evaluateWait(tableState, player, waitingTile, isTsumo = false).isWinningHand -> WaitingTileAvailabilityIds.WIN_AVAILABLE
                    else -> StatusIds.WIN_TSUMO_ONLY
                },
            )
        }
    }

    /** 這個分析器產生的香港麻將狀態識別碼。 */
    object StatusIds {
        /** 食別人打出的牌番數不足，自摸時才達到起糊番數。 */
        val WIN_TSUMO_ONLY: String = MahjongCraftMetadata.id("hongkong/readiness/win_tsumo_only")

        /** 牌型完整，但自摸也沒有達到起糊番數。 */
        val WIN_BELOW_MINIMUM: String = MahjongCraftMetadata.id("hongkong/readiness/win_below_minimum")

        /** 已經放過這種牌，下次摸牌前不能食別人打出的這種牌。 */
        val WIN_PASSED: String = MahjongCraftMetadata.id("hongkong/readiness/win_passed")
    }

    private companion object {
        /** 每種數牌與字牌的張數。 */
        const val COPIES_PER_TILE: Int = 4
    }
}
