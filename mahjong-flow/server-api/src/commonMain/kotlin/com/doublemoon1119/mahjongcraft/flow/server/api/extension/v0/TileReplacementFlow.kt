package com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.TableStep
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.TableStepEvent
import com.doublemoon1119.mahjongcraft.flow.common.game.model.TileReplacementRemoval
import com.doublemoon1119.mahjongcraft.flow.common.game.model.TileReplacementRound
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TileReplacementRounds
import kotlin.uuid.Uuid

/**
 * 把 [TileReplacementRounds] 接到 [RuleDecisionResolver] 的共用處理，例如使用花牌的規則補花。
 *
 * 只做轉換，不決定何時補牌、從哪裡補牌，也不處理無牌可補時的結果。這些由各規則決定。
 */
object TileReplacementFlow {
    /**
     * 由莊家起依行牌順序排列玩家，供開局逐輪處理使用。
     *
     * @param tableState 目前桌況。
     * @return 全部玩家的識別碼，莊家在最前面。
     */
    fun openingOrder(tableState: TableState): List<Uuid> = tableState.players.indices.map { offset ->
        tableState.players[(tableState.dealerIndex + offset) % tableState.players.size].id
    }

    /**
     * 將閒家摸牌位上補到的牌併入立牌，接在最右邊。莊家保留摸牌位，供第一次行動使用。
     *
     * @param tableState 開局補牌後的桌況。
     * @return 併入後的桌況。
     */
    fun withOpeningReplacementsStanding(tableState: TableState): TableState = tableState.copy(
        players = tableState.players.map { player ->
            val drawn = player.hand.lastDrawn
            if (player.id == tableState.dealerPlayerId || drawn == null) {
                player
            } else {
                player.copy(hand = player.hand.copy(tiles = player.hand.tiles + drawn, lastDrawn = null))
            }
        },
    )

    /**
     * 將移出與補牌依原順序轉成中間步驟，一次移出或一次補牌各為一步。
     *
     * 每次移出都宣告一次 [setAsideAction]，不論移出幾張。補牌沒有宣告。
     *
     * @param steps 一次處理的牌區變化。
     * @param setAsideAction 規則用來表示移出的動作，例如補花。
     * @return 依原順序排列的中間步驟。
     */
    fun toTableSteps(steps: List<TileReplacementRounds.Step>, setAsideAction: GameAction): List<TableStep> = steps.map { step ->
        val events = when (step) {
            is TileReplacementRounds.Step.SetAside -> listOf(TableStepEvent.ActionDeclared(step.playerId, setAsideAction))
            is TileReplacementRounds.Step.Replaced -> emptyList()
        }
        TableStep(step.tableState, events)
    }

    /**
     * 依輪次整理各玩家公開移出的牌，供歷史紀錄使用。補到的牌不公開，不列入。
     *
     * 每次只傳入一個規則選擇步驟處理的內容。[steps] 中同一位玩家在同一輪移出的牌會合成一筆，所以同一位玩家在同一輪分成
     * 幾個規則選擇步驟處理時，要各自轉換，不能先串在一起。
     *
     * @param steps 一個規則選擇步驟處理的牌區變化。
     * @return 依輪次排列的紀錄。沒有移出牌時為空。
     */
    fun toReplacementRounds(steps: List<TileReplacementRounds.Step>): List<TileReplacementRound> = steps
        .filterIsInstance<TileReplacementRounds.Step.SetAside>()
        .groupBy { it.round }
        .map { (round, setAsides) ->
            TileReplacementRound(
                round = round,
                removals = setAsides.groupBy { it.playerId }.map { (playerId, playerSteps) ->
                    TileReplacementRemoval(playerId, playerSteps.flatMap { step -> step.tiles.map { it.id } })
                },
            )
        }
}
