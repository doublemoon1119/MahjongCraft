package com.doublemoon1119.mahjongcraft.rules.sichuan.logic

import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.judgment.DiscardReadinessAnalysis
import com.doublemoon1119.mahjongcraft.logic.judgment.DiscardReadinessAnalyzer
import com.doublemoon1119.mahjongcraft.logic.judgment.HandReadinessAnalysis
import com.doublemoon1119.mahjongcraft.logic.judgment.WaitingTileAvailability
import com.doublemoon1119.mahjongcraft.logic.judgment.WaitingTileAvailabilityIds
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.component.SichuanPlayerComponents
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleConfig
import kotlin.uuid.Uuid

/**
 * 四川麻將的手牌分析器，列出目前手牌或假想捨牌後的等待牌、剩餘張數與和牌資格。
 *
 * - 手上或副露還有定缺花色的牌時不算聽牌，因為這樣的手牌和不了。
 * - 只分析這次可以打出的牌：手上有定缺花色的牌時只能先打這些牌，血流成河鎖住手牌時只能打剛摸的牌。
 * - 放過和牌後、到下次摸牌前，番數不高於放過那一次的牌只能自摸。
 *
 * @property config 本局四川麻將規則設定。
 */
class SichuanDiscardReadinessAnalyzer internal constructor(
    private val config: SichuanRuleConfig,
) : DiscardReadinessAnalyzer {
    private val validator = SichuanLegalActionValidator(config)
    private val winEvaluation = SichuanWinEvaluation(config)
    private val unrestrictedWinEvaluation = SichuanWinEvaluation(config.copy(minimumWinConstraint = 0))

    override fun analyzeCurrentHand(
        tableState: TableState,
        player: MahjongPlayer,
        visibleTiles: List<IdentifiedTile>,
    ): HandReadinessAnalysis? {
        val waits = waits(player, player.hand)
        if (waits.isEmpty()) return null
        return HandReadinessAnalysis(
            waitingTiles = waitingTileAvailability(tableState, player, visibleTiles, waits),
            statusIndicatorId = StatusIds.PASSED_WIN.takeIf {
                player.components[SichuanPlayerComponents.PASSED_WIN_FAN] != null
            },
        )
    }

    override fun analyze(
        tableState: TableState,
        player: MahjongPlayer,
        visibleTiles: List<IdentifiedTile>,
    ): List<DiscardReadinessAnalysis> {
        val discardable = SichuanDiscardRestriction.discardableTileIds(config, tableState, player)
        return player.hand.standingTiles.mapNotNull { discard ->
            if (discardable != null && discard.id !in discardable) return@mapNotNull null
            val discardResult = player.hand.discardById(discard.id) ?: return@mapNotNull null
            val waits = waits(player, discardResult.hand)
            if (waits.isEmpty()) return@mapNotNull null
            val discardedPlayer = player.copy(
                hand = discardResult.hand,
                discardPile = player.discardPile.discardTile(discardResult.tile),
            )
            DiscardReadinessAnalysis(
                discardTileId = discard.id,
                waitingTiles = waitingTileAvailability(tableState, discardedPlayer, visibleTiles, waits),
                statusIndicatorId = StatusIds.PASSED_WIN.takeIf {
                    discardedPlayer.components[SichuanPlayerComponents.PASSED_WIN_FAN] != null
                },
            )
        }
    }

    /**
     * 一手尚未加入和牌張的手牌目前等待的牌。手上或副露還有定缺花色的牌時沒有等待牌。
     *
     * @param player 手牌的主人，用來讀取定缺花色。
     * @param hand 要分析的手牌。
     * @return 等待的牌。
     */
    private fun waits(player: MahjongPlayer, hand: Hand): List<Tile> {
        val voidSuit = player.components[SichuanPlayerComponents.VOID_SUIT]
        if (voidSuit != null && hand.allTiles.any { (it.tile as? Tile.Numeric)?.suit == voidSuit }) return emptyList()
        return validator.waits(hand).toList()
    }

    /**
     * 建立各等待牌的剩餘張數與和牌資格。
     *
     * @param tableState 目前權威桌況。
     * @param player 捨牌投影後的玩家。
     * @param visibleTiles 這位玩家看得到牌面的牌。
     * @param waits 要分析的等待牌。
     * @return 各等待牌的分析結果。
     */
    private fun waitingTileAvailability(
        tableState: TableState,
        player: MahjongPlayer,
        visibleTiles: List<IdentifiedTile>,
        waits: List<Tile>,
    ): List<WaitingTileAvailability> {
        val visibleCounts = visibleTiles.distinctBy { it.id }
            .groupingBy { it.tile }
            .eachCount()
        return waits.map { tile ->
            WaitingTileAvailability(
                tile = tile,
                remainingCount = (COPIES_PER_TILE - (visibleCounts[tile] ?: 0)).coerceAtLeast(0),
                winAvailability = winAvailability(tableState, player, IdentifiedTile(Uuid.random(), tile)),
            )
        }
    }

    /**
     * 判斷這張等待牌現在能怎麼和。
     *
     * @param tableState 目前權威桌況。
     * @param player 聽牌的玩家。
     * @param waitingTile 等待牌。
     * @return 和牌資格的狀態識別碼。
     */
    private fun winAvailability(tableState: TableState, player: MahjongPlayer, waitingTile: IdentifiedTile): String {
        val ron = winEvaluation.evaluateWaitValue(tableState, player, waitingTile, isTsumo = false)
        val passedFan = player.components[SichuanPlayerComponents.PASSED_WIN_FAN]
        return when {
            ron.isWinningHand && (passedFan == null || ron.totalFan > passedFan) -> WaitingTileAvailabilityIds.WIN_AVAILABLE
            winEvaluation.evaluateWaitValue(tableState, player, waitingTile, isTsumo = true).isWinningHand -> StatusIds.WIN_TSUMO_ONLY
            unrestrictedWinEvaluation.evaluateWaitValue(tableState, player, waitingTile, isTsumo = true).isWinningHand -> StatusIds.WIN_BELOW_MINIMUM
            else -> StatusIds.WIN_NOT_AVAILABLE
        }
    }

    /** 這個分析器產生的四川麻將狀態識別碼。 */
    object StatusIds {
        /** 玩家放過和牌，到下次摸牌前番數不更高的牌只能自摸。 */
        val PASSED_WIN: String = MahjongCraftMetadata.id("sichuan/readiness/passed_win")

        /** 這張等待牌目前只能自摸。 */
        val WIN_TSUMO_ONLY: String = MahjongCraftMetadata.id("sichuan/readiness/win_tsumo_only")

        /** 牌型成立，但尚未達到最低番數。 */
        val WIN_BELOW_MINIMUM: String = MahjongCraftMetadata.id("sichuan/readiness/win_below_minimum")

        /** 目前桌況下不能用這張牌和牌。 */
        val WIN_NOT_AVAILABLE: String = MahjongCraftMetadata.id("sichuan/readiness/win_not_available")
    }

    private companion object {
        const val COPIES_PER_TILE: Int = 4
    }
}
