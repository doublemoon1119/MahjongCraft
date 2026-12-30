package com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform

import com.doublemoon1119.mahjongcraft.flow.api.event.v0.WinGroupSource
import com.doublemoon1119.mahjongcraft.flow.api.event.v0.WinMethod
import com.doublemoon1119.mahjongcraft.flow.common.game.event.GameWinEventProjector
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.CommittedGameFacts
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry

/**
 * 由一次權威交易提交的事實取得戰績需要的內容。
 *
 * - 和牌只取和牌結算。規則的特殊結果（例如日麻的流局滿貫）不算和牌。
 * - 自摸與放銃依和牌事件的分類決定，與成就使用相同的判斷。
 *
 * @property moduleRegistry 取得對局的規則模組，用來查詢規則 ID。
 */
@MahjongCraftPlatformApi
class MatchStatisticsProjector(private val moduleRegistry: MahjongModuleRegistry) {
    /**
     * 取得 [facts] 中與戰績有關的內容。
     *
     * @param facts 一次權威交易對單一場地提交的事實。
     * @return 戰績更新。沒有相關內容時為 null。
     */
    fun project(facts: CommittedGameFacts): MatchStatisticsUpdate? {
        val game = facts.game ?: checkNotNull(facts.previousGame)
        val started = facts.facts.any { it.fact is HistoryFact.MatchStarted }
        val win = roundWin(facts)
        val ending = ending(facts)
        if (!started && win == null && ending == null) return null
        return MatchStatisticsUpdate(
            matchId = game.matchId,
            ruleModuleId = moduleRegistry.getModule(game.tableState.config).id,
            // 移除對局的交易沒有交易後的對局，修訂要大於移除前，才能與存檔中移除前的對局分辨。
            revision = facts.game?.decisionRevision ?: (game.decisionRevision + 1L),
            participants = if (started) game.tableState.players.map { StatisticsParticipant(it.id, game.isAi(it.id)) } else null,
            win = win,
            ending = ending,
        )
    }

    /**
     * 不列入進行中的對局，之後的內容都不再計算。
     *
     * @param game 目前的對局。
     * @return 讓對局中途終止的戰績更新。
     */
    fun abort(game: Game): MatchStatisticsUpdate = MatchStatisticsUpdate(
        matchId = game.matchId,
        ruleModuleId = moduleRegistry.getModule(game.tableState.config).id,
        revision = game.decisionRevision,
        ending = MatchStatisticsEnding.Aborted,
    )

    /**
     * 合併同一筆交易的和牌結算。一炮多響的各個贏家在同一筆交易中結算。
     *
     * @param facts 已提交交易。
     * @return 和牌結算。沒有時為 null。
     */
    private fun roundWin(facts: CommittedGameFacts): RoundWinRecord? {
        val groups = GameWinEventProjector.project(facts) { _, _, _ -> emptyList() }.filter { it.source == WinGroupSource.WIN_SETTLEMENT }
        val winners = groups.flatMap { it.winners }
        if (winners.isEmpty()) return null
        return RoundWinRecord(
            roundSerial = (facts.previousGame ?: checkNotNull(facts.game)).tableState.roundSerial,
            winnerIds = winners.mapTo(mutableSetOf()) { it.playerId },
            selfDrawnWinnerIds = winners.filter { it.method == WinMethod.SELF_DRAW }.mapTo(mutableSetOf()) { it.playerId },
            discarderIds = groups.flatMapTo(mutableSetOf()) { it.discarderPlayerIds },
        )
    }

    /**
     * 判斷這筆交易是否結束對局。
     *
     * @param facts 已提交交易。
     * @return 結束方式。對局還在進行，或打完的對局之後才被移除時為 null。
     */
    private fun ending(facts: CommittedGameFacts): MatchStatisticsEnding? = facts.facts.firstNotNullOfOrNull { draft ->
        when (val fact = draft.fact) {
            is HistoryFact.MatchCompleted -> MatchStatisticsEnding.Completed(
                roundCount = checkNotNull(facts.game).tableState.roundSerial + 1,
                finalRanksByPlayerId = fact.finalRanksByPlayerId,
                finalScoresByPlayerId = fact.finalScoresByPlayerId,
            )
            is HistoryFact.MatchAborted -> MatchStatisticsEnding.Aborted.takeIf { facts.previousGame?.isMatchOver != true }
            else -> null
        }
    }
}
