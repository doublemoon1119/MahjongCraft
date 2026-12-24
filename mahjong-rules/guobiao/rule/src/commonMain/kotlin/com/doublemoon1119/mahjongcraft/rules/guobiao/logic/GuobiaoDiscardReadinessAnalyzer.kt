package com.doublemoon1119.mahjongcraft.rules.guobiao.logic

import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.judgment.DiscardReadinessAnalysis
import com.doublemoon1119.mahjongcraft.logic.judgment.DiscardReadinessAnalyzer
import com.doublemoon1119.mahjongcraft.logic.judgment.HandReadinessAnalysis
import com.doublemoon1119.mahjongcraft.logic.judgment.ShantenResult
import com.doublemoon1119.mahjongcraft.logic.judgment.WaitingTileAvailability
import com.doublemoon1119.mahjongcraft.logic.judgment.WaitingTileAvailabilityIds
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoRuleConfig
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.judgment.GuobiaoShantenCalculator
import kotlin.uuid.Uuid

/**
 * 國標麻將的手牌分析器，列出目前手牌或假想捨牌後聽的牌、剩餘張數，以及番數是否足夠和牌。
 *
 * @param config 規則設定。
 */
class GuobiaoDiscardReadinessAnalyzer(config: GuobiaoRuleConfig) : DiscardReadinessAnalyzer {
    private val shantenCalculator = GuobiaoShantenCalculator()
    private val winEvaluation = GuobiaoWinEvaluation(config)

    override fun analyzeCurrentHand(
        tableState: TableState,
        player: MahjongPlayer,
        visibleTiles: List<IdentifiedTile>,
    ): HandReadinessAnalysis? = waitingTiles(tableState, player, visibleTiles)?.let { HandReadinessAnalysis(waitingTiles = it, statusIndicatorId = null) }

    override fun analyze(
        tableState: TableState,
        player: MahjongPlayer,
        visibleTiles: List<IdentifiedTile>,
    ): List<DiscardReadinessAnalysis> = player.hand.standingTiles.mapNotNull { discard ->
        val discardResult = player.hand.discardById(discard.id) ?: return@mapNotNull null
        val discardedPlayer = player.copy(
            hand = discardResult.hand,
            discardPile = player.discardPile.discardTile(discardResult.tile),
        )
        val tableAfterDiscard = tableState.copy(
            players = tableState.players.map { if (it.id == player.id) discardedPlayer else it },
            discardOrder = tableState.discardOrder + discard.id,
        )
        waitingTiles(tableAfterDiscard, discardedPlayer, visibleTiles)?.let { waitingTiles ->
            DiscardReadinessAnalysis(
                discardTileId = discard.id,
                waitingTiles = waitingTiles,
                statusIndicatorId = null,
            )
        }
    }

    /**
     * 列出手牌聽的牌。
     *
     * @param tableState 目前或假想捨牌後的桌況。
     * @param player 手牌不含和牌張的玩家。
     * @param visibleTiles 這位玩家看得到牌面的牌。
     * @return 每張聽的牌的剩餘張數與和牌資格。沒有聽牌時為 null。
     */
    private fun waitingTiles(
        tableState: TableState,
        player: MahjongPlayer,
        visibleTiles: List<IdentifiedTile>,
    ): List<WaitingTileAvailability>? {
        val hand = player.hand
        val waits = (shantenCalculator.calculate(Hand(tiles = hand.standingTiles, melds = hand.melds)) as? ShantenResult.Tenpai)?.winningTiles ?: return null
        val visibleCounts = visibleTiles.distinctBy { it.id }.groupingBy { it.tile }.eachCount()
        return waits.map { tile ->
            WaitingTileAvailability(
                tile = tile,
                remainingCount = (COPIES_PER_TILE - (visibleCounts[tile] ?: 0)).coerceAtLeast(0),
                winAvailability = winAvailability(tableState, player, IdentifiedTile(Uuid.random(), tile)),
            )
        }
    }

    /**
     * 判斷聽的牌目前能怎麼和。
     *
     * @param tableState 目前或假想捨牌後的桌況。
     * @param player 聽牌的玩家。
     * @param waitingTile 聽的牌。
     * @return 和牌資格的狀態識別碼。
     */
    private fun winAvailability(tableState: TableState, player: MahjongPlayer, waitingTile: IdentifiedTile): String = when {
        winEvaluation.evaluateWait(tableState, player, waitingTile, isTsumo = false).isWinningHand -> WaitingTileAvailabilityIds.WIN_AVAILABLE
        winEvaluation.evaluateWait(tableState, player, waitingTile, isTsumo = true).isWinningHand -> StatusIds.WIN_TSUMO_ONLY
        else -> StatusIds.WIN_BELOW_MINIMUM
    }

    /** 這個分析器產生的國標麻將狀態識別碼。 */
    object StatusIds {
        /** 和別人打出的牌番數不足，自摸時才達到起和番數。 */
        val WIN_TSUMO_ONLY: String = MahjongCraftMetadata.id("guobiao/readiness/win_tsumo_only")

        /** 牌型完整，但沒有達到起和番數。 */
        val WIN_BELOW_MINIMUM: String = MahjongCraftMetadata.id("guobiao/readiness/win_below_minimum")
    }

    private companion object {
        /** 每種數牌與字牌的張數。 */
        const val COPIES_PER_TILE: Int = 4
    }
}
