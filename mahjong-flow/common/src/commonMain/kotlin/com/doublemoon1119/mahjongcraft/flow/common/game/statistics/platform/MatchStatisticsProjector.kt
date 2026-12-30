package com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform

import com.doublemoon1119.mahjongcraft.flow.api.event.v0.RoundWinDetail
import com.doublemoon1119.mahjongcraft.flow.api.event.v0.RoundWinGroup
import com.doublemoon1119.mahjongcraft.flow.api.event.v0.WinGroupSource
import com.doublemoon1119.mahjongcraft.flow.api.event.v0.WinMethod
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.StatisticsAction
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.StatisticsActionType
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.StatisticsWin
import com.doublemoon1119.mahjongcraft.flow.common.game.event.GameWinEventProjector
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryWinDetails
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.CommittedGameFacts
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.publicViews
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.TileFaceView
import com.doublemoon1119.mahjongcraft.logic.registry.ComponentRegistry
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TilePose
import com.doublemoon1119.mahjongcraft.logic.tile.component.BuiltInTileComponents
import com.doublemoon1119.mahjongcraft.logic.tile.component.resolution.platform.resolveTileComponents
import kotlin.uuid.Uuid

/**
 * 由一次權威交易提交的事實取得對局數據需要的內容。
 *
 * - 和牌只取和牌結算。規則的特殊結果（例如日麻的流局滿貫）不算和牌。
 * - 自摸與放銃依和牌事件的分類決定，與成就使用相同的判斷。
 *
 * @property moduleRegistry 取得對局的規則模組，用來查詢規則 ID。
 * @property evaluator 計算登記的統計項目。
 * @property componentRegistry 牌面特徵的投影定義。
 */
@MahjongCraftPlatformApi
class MatchStatisticsProjector(
    private val moduleRegistry: MahjongModuleRegistry,
    private val evaluator: PlayerStatisticsItemEvaluator,
    private val componentRegistry: ComponentRegistry,
) {
    /**
     * 取得 [facts] 中與對局數據有關的內容。
     *
     * @param facts 一次權威交易對單一場地提交的事實。
     * @return 對局數據更新。沒有相關內容時為 null。
     */
    fun project(facts: CommittedGameFacts): MatchStatisticsUpdate? {
        val game = facts.game ?: checkNotNull(facts.previousGame)
        val started = facts.facts.any { it.fact is HistoryFact.MatchStarted }
        val ruleModuleId = moduleRegistry.getModule(game.tableState.config).id
        val groups = winGroups(facts)
        val win = roundWin(facts, groups)
        val ending = ending(facts, ruleModuleId)
        val wins = groups.flatMap { group -> group.winners.map { win(facts, group.outcomeId, it) } }.distinctBy { it.playerId }
        val contributions = contributions(facts, wins, ending, ruleModuleId)
        if (!started && win == null && contributions.isEmpty() && ending == null) return null
        return MatchStatisticsUpdate(
            matchId = game.matchId,
            ruleModuleId = ruleModuleId,
            // 移除對局的交易沒有交易後的對局，修訂要大於移除前，才能與存檔中移除前的對局分辨。
            revision = facts.game?.decisionRevision ?: (game.decisionRevision + 1L),
            participants = if (started) game.tableState.players.map { StatisticsParticipant(it.id, game.isAi(it.id)) } else null,
            win = win,
            contributions = contributions,
            winRecords = winRecords(facts.game?.tableState?.takeIf { wins.isNotEmpty() }, wins, ruleModuleId),
            ending = ending,
        )
    }

    /**
     * 不列入進行中的對局，之後的內容都不再計算。
     *
     * @param game 目前的對局。
     * @return 讓對局中途終止的對局數據更新。
     */
    fun abort(game: Game): MatchStatisticsUpdate = MatchStatisticsUpdate(
        matchId = game.matchId,
        ruleModuleId = moduleRegistry.getModule(game.tableState.config).id,
        revision = game.decisionRevision,
        ending = MatchStatisticsEnding.Aborted,
    )

    /**
     * 取得和牌結算，不含規則的特殊結果。
     *
     * @param facts 已提交交易。
     * @return 依發生順序排列的和牌結算。
     */
    private fun winGroups(facts: CommittedGameFacts): List<RoundWinGroup> = GameWinEventProjector.project(facts) { _, _, _ -> emptyList() }.filter { it.source == WinGroupSource.WIN_SETTLEMENT }

    /**
     * 取得交易所在的局。
     *
     * @param facts 已提交交易。
     * @return 本場對局開始的第幾局，從 0 起算。
     */
    private fun roundSerial(facts: CommittedGameFacts): Int = (facts.previousGame ?: checkNotNull(facts.game)).tableState.roundSerial

    /**
     * 計算這筆交易列入的統計項目。
     *
     * @param facts 已提交交易。
     * @param wins 這筆交易中各個贏家的和牌。
     * @param ending 這筆交易結束對局的方式。
     * @param ruleModuleId 規則模組 ID。
     * @return 列入的項目，同一位玩家的同一個項目只有一筆。
     */
    private fun contributions(
        facts: CommittedGameFacts,
        wins: List<SettledWin>,
        ending: MatchStatisticsEnding?,
        ruleModuleId: String,
    ): List<StatisticsContribution> {
        val previous = facts.previousGame?.tableState ?: return emptyList()
        val roundSerial = roundSerial(facts)
        val awaitsRobbing = previous.pendingRobbingReaction != null
        val awaitsReaction = awaitsRobbing || previous.pendingReaction != null
        val actions = facts.facts.mapNotNull { draft -> action(draft, awaitsReaction = awaitsReaction, awaitsRobbing = awaitsRobbing) }
            .flatMap { (playerId, action) -> evaluator.onAction(ruleModuleId, playerId, roundSerial, action) }
        val won = wins.flatMap { evaluator.onWin(ruleModuleId = ruleModuleId, playerId = it.playerId, roundSerial = roundSerial, win = it.win) }
        val match = if (ending is MatchStatisticsEnding.Completed) {
            val reasonId = facts.facts.firstNotNullOf { (it.fact as? HistoryFact.MatchCompleted)?.reasonId }
            evaluator.onMatchCompleted(ruleModuleId, previous.config, reasonId, ending)
        } else {
            emptyList()
        }
        return (actions + won + match).distinctBy { it.playerId to it.itemId }
    }

    /**
     * 取得一次和牌的內容。
     *
     * @param facts 已提交交易。
     * @param outcomeId 和牌結算原因識別碼。
     * @param winner 贏家的公開詳情。
     * @return 和牌內容。
     */
    private fun win(facts: CommittedGameFacts, outcomeId: String, winner: RoundWinDetail): SettledWin {
        val before = checkNotNull(facts.previousGame).tableState.players.first { it.id == winner.playerId }
        val after = checkNotNull(facts.game).tableState.players.first { it.id == winner.playerId }
        val (settlement, details) = facts.facts.firstNotNullOf { draft ->
            val fact = (draft.fact as? HistoryFact.WinSettled)?.takeIf { it.outcomeId == outcomeId }
            fact?.winDetails?.firstOrNull { it.playerId == winner.playerId }?.let { fact to it }
        }
        return SettledWin(
            details = details,
            win = StatisticsWin(
                outcomeId = outcomeId,
                method = winner.method,
                turn = winTurn(discardCount = before.discardPile.entries.size, method = winner.method),
                scoreChange = after.score - before.score,
                paymentReasons = settlement.paymentReasonsByPlayerId[winner.playerId].orEmpty(),
                detailFields = winner.detailFields,
            ),
        )
    }

    /**
     * 記下各個贏家的和牌內容。
     *
     * @param table 交易後的桌況。沒有和牌時為 null。
     * @param wins 各個贏家的和牌。
     * @param ruleModuleId 規則模組 ID。
     * @return 和牌內容。
     */
    private fun winRecords(table: TableState?, wins: List<SettledWin>, ruleModuleId: String): List<StatisticsWinRecord> {
        if (table == null) return emptyList()
        val module = moduleRegistry.getModule(table.config)
        val resolvedById = module.resolveTileComponents(table, componentRegistry).associateBy { it.area.tile.id }

        /** 取得一張牌的公開牌面。牌已經不在桌上時為 null。 */
        fun face(tileId: Uuid): TileFaceView? = resolvedById[tileId]?.let { resolved ->
            TileFaceView(
                tile = resolved.area.tile.tile,
                views = resolved.publicViews(ruleModuleId, table, componentRegistry),
                appearanceId = resolved.components[BuiltInTileComponents.APPEARANCE],
            )
        }
        return wins.map { settled ->
            evaluator.recordWin(ruleModuleId, settled.playerId, settled.win) { size ->
                val hand = settled.details.hand
                StatisticsWonHand(
                    size = size,
                    points = settled.win.points,
                    standingTiles = hand?.standingTileIds.orEmpty().mapNotNull(::face).sortedWith(compareBy(module.tileOrder) { it.tile }),
                    winningTile = hand?.winningTileId?.let(::face),
                    melds = table.players.first { it.id == settled.playerId }.hand.melds.map { meld ->
                        val tiles = meld.tiles.mapNotNull { tile -> face(tile.id)?.let { tile.id to it } }
                        StatisticsWonMeld(
                            tiles = tiles.map { it.second },
                            faceDownIndexes = tiles.indices.filterTo(mutableSetOf()) { resolvedById.getValue(tiles[it].first).pose == TilePose.FACE_DOWN },
                        )
                    },
                    detailFields = settled.details.detailFields,
                )
            }
        }
    }

    /**
     * 取得一項事實中已成立的動作。
     *
     * @param draft 已提交的事實。
     * @param awaitsReaction 交易前是否正在等待回應。此時接受的動作只是玩家的回應，是否成立以裁定為準。
     * @param awaitsRobbing 等待的是否為搶槓。此時裁定的槓在宣告時已經列入。
     * @return 執行者與動作。不列入統計時為 null。
     */
    private fun action(draft: HistoryEventDraft, awaitsReaction: Boolean, awaitsRobbing: Boolean): Pair<Uuid, StatisticsAction>? = when (val fact = draft.fact) {
        is HistoryFact.ReactionResolved -> {
            val type = when (fact.resolvedAction) {
                is GameAction.Chi -> StatisticsActionType.CHI
                is GameAction.Pon -> StatisticsActionType.PON
                is GameAction.Kan -> StatisticsActionType.OPEN_KAN.takeUnless { awaitsRobbing }
                else -> null
            }
            val playerId = fact.actorPlayerId
            if (type == null || playerId == null) null else playerId to StatisticsAction(type)
        }
        is HistoryFact.ActionAccepted -> {
            val action = when (val accepted = fact.action) {
                is GameAction.Kan -> StatisticsAction(StatisticsActionType.SELF_KAN)
                is GameAction.Extension -> StatisticsAction(StatisticsActionType.EXTENSION, extensionActionId = accepted.value.id)
                else -> null
            }
            val playerId = draft.actorPlayerId
            if (awaitsReaction || action == null || playerId == null) null else playerId to action
        }
        else -> null
    }

    /**
     * 合併同一筆交易的和牌結算。一炮多響的各個贏家在同一筆交易中結算。
     *
     * @param facts 已提交交易。
     * @param groups 這筆交易的和牌結算。
     * @return 和牌結算。沒有時為 null。
     */
    private fun roundWin(facts: CommittedGameFacts, groups: List<RoundWinGroup>): RoundWinRecord? {
        val winners = groups.flatMap { it.winners }
        if (winners.isEmpty()) return null
        return RoundWinRecord(
            roundSerial = roundSerial(facts),
            winnerIds = winners.mapTo(mutableSetOf()) { it.playerId },
            selfDrawnWinnerIds = winners.filter { it.method == WinMethod.SELF_DRAW }.mapTo(mutableSetOf()) { it.playerId },
            discarderIds = groups.flatMapTo(mutableSetOf()) { it.discarderPlayerIds },
        )
    }

    /**
     * 判斷這筆交易是否結束對局。
     *
     * @param facts 已提交交易。
     * @param ruleModuleId 規則模組 ID。
     * @return 結束方式。對局還在進行，或打完的對局之後才被移除時為 null。
     */
    private fun ending(facts: CommittedGameFacts, ruleModuleId: String): MatchStatisticsEnding? = facts.facts.firstNotNullOfOrNull { draft ->
        when (val fact = draft.fact) {
            is HistoryFact.MatchCompleted -> MatchStatisticsEnding.Completed(
                roundCount = checkNotNull(facts.game).tableState.roundSerial + 1,
                finalRanksByPlayerId = fact.finalRanksByPlayerId,
                finalScoresByPlayerId = fact.finalScoresByPlayerId,
                itemKinds = evaluator.kindsOf(ruleModuleId),
            )
            is HistoryFact.MatchAborted -> MatchStatisticsEnding.Aborted.takeIf { facts.previousGame?.isMatchOver != true }
            else -> null
        }
    }

    /**
     * 一位贏家在一次結算中的和牌。
     *
     * @property details 保存的和牌詳情與手牌。
     * @property win 提供規則判斷的和牌內容。
     */
    private class SettledWin(val details: HistoryWinDetails, val win: StatisticsWin) {
        /** 和牌的玩家。 */
        val playerId: Uuid get() = details.playerId
    }
}
