package com.doublemoon1119.mahjongcraft.flow.server.game.analysis

import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.HandReadinessSnapshot
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.SpectatorHandAnalysis
import com.doublemoon1119.mahjongcraft.flow.server.game.turn.DiscardPlacement
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.judgment.LegalActionContext
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.registry.ComponentRegistry
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TableStateSnapshot
import com.doublemoon1119.mahjongcraft.logic.table.visibleTilesOutsideDrawPool
import kotlin.uuid.Uuid

/**
 * 依完整的桌況分析各家聽的牌與會放銃的牌，供旁觀與牌譜使用。結果包含各家的手牌內容，不能交給對局中的玩家。
 *
 * - 玩家剛摸進一張牌時，依摸牌前的手牌分析。
 * - 和牌後還能繼續和牌的玩家仍然分析，本局已經結束的玩家不分析。
 *
 * @property moduleRegistry 取得這一局規則的手牌分析器與合法動作判定器。
 * @param componentRegistry 正式組件定義與純效果來源。
 */
class TableHandAnalyzer(private val moduleRegistry: MahjongModuleRegistry, componentRegistry: ComponentRegistry) {
    /** 把假設要打出的牌放到牌河。 */
    private val placement = DiscardPlacement(componentRegistry)

    /**
     * 分析一份桌況。
     *
     * @param tableState 本局還在進行的權威桌況。
     * @param snapshotOf 取得一位玩家自己看到的桌況，剩餘張數只扣除其中看得到的牌。
     * @return 各家聽的牌與會放銃的牌。規則不提供手牌分析時為 null。
     */
    fun analyze(tableState: TableState, snapshotOf: (Uuid) -> TableStateSnapshot): SpectatorHandAnalysis? {
        val module = moduleRegistry.getModule(tableState.config)
        val readiness = readinessOf(tableState, module, snapshotOf) ?: return null
        return SpectatorHandAnalysis(readiness = readiness, dealInTileIds = dealInTileIds(tableState, module, readiness))
    }

    /**
     * 分析各家的手牌。
     *
     * @param tableState 目前的權威桌況。
     * @param module 對局採用的規則模組。
     * @param snapshotOf 取得一位玩家自己看到的桌況。
     * @return 已經聽牌的各家的分析。規則不提供手牌分析時為 null。
     */
    private fun readinessOf(tableState: TableState, module: MahjongRuleModule<*>, snapshotOf: (Uuid) -> TableStateSnapshot): Map<Uuid, HandReadinessSnapshot>? {
        val analyzer = module.createDiscardReadinessAnalyzer() ?: return null
        val interpretation = module.createTileInterpretationPolicy()
        return buildMap {
            tableState.playingPlayers().forEach { player ->
                val waiting = tableState.withoutDrawnTile(player.id)
                val analysis = analyzer.analyzeCurrentHand(
                    tableState = waiting,
                    player = waiting.players.first { it.id == player.id },
                    visibleTiles = snapshotOf(player.id).visibleTilesOutsideDrawPool(interpretation),
                )
                if (analysis != null) put(player.id, HandReadinessSnapshot(module.id, analysis))
            }
        }
    }

    /**
     * 找出各家手牌中，現在打出會讓別家和牌的牌。振聽、無役、起和限制等資格由規則的合法動作判定決定。
     *
     * @param tableState 目前的權威桌況。
     * @param module 對局採用的規則模組。
     * @param readiness 已經聽牌的各家的分析。
     * @return 會放銃的牌。
     */
    private fun dealInTileIds(tableState: TableState, module: MahjongRuleModule<*>, readiness: Map<Uuid, HandReadinessSnapshot>): Set<Uuid> {
        val validator = module.createLegalActionValidator()
        val interpretation = module.createTileInterpretationPolicy()
        val waitsByPlayerId = readiness.mapValues { (_, snapshot) -> snapshot.analysis.waitingTiles.mapTo(mutableSetOf()) { interpretation.canonicalize(it.tile) } }
        return buildSet {
            tableState.playingPlayers().forEach { discarder ->
                discarder.hand.standingTiles.forEach { tile ->
                    val face = interpretation.canonicalize(tile.tile)
                    val winners = waitsByPlayerId.filter { (playerId, waits) -> playerId != discarder.id && face in waits }.keys
                    if (winners.isNotEmpty()) {
                        val discarded = tableState.afterDiscard(discarder, tile, module)
                        val dealsIn = winners.any { winnerId ->
                            val context = LegalActionContext.discardReaction(
                                tableState = discarded.withoutDrawnTile(winnerId),
                                playerId = winnerId,
                                discarderId = discarder.id,
                                discardedTile = tile,
                            )
                            validator.getLegalActions(context).any { it is GameAction.Ron }
                        }
                        if (dealsIn) add(tile.id)
                    }
                }
            }
        }
    }

    /** 本局還在進行的玩家，包含和牌後還能繼續和牌的玩家。 */
    private fun TableState.playingPlayers(): List<MahjongPlayer> = players.filter { it.id !in finishedPlayerIds }

    /** 指定玩家還沒摸進這張牌時的桌況。別家打牌時，和牌的一方手上不會有還沒處理的摸牌。 */
    private fun TableState.withoutDrawnTile(playerId: Uuid): TableState = copy(
        players = players.map { if (it.id == playerId) it.copy(hand = it.hand.copy(lastDrawn = null)) else it },
    )

    /** 指定玩家打出一張手牌後的桌況。 */
    private fun TableState.afterDiscard(player: MahjongPlayer, tile: IdentifiedTile, module: MahjongRuleModule<*>): TableState {
        val hand = checkNotNull(player.hand.discardById(tile.id)) { "The tile must be in the discarder's hand." }.hand
        val discarder = placement.place(state = this, player = player, tile = tile, remainingHand = hand, module = module)
        return copy(players = players.map { if (it.id == player.id) discarder else it }, discardOrder = discardOrder + tile.id)
    }
}
