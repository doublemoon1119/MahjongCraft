package com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform

import com.doublemoon1119.mahjongcraft.flow.api.event.v0.WinMethod
import com.doublemoon1119.mahjongcraft.flow.common.game.event.WinSettlementMethods
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryFactTypeKeys
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryActionTypeKeys
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryReplayFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryReplayPlayerIdentity
import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi

/** 由牌譜的一筆交易取得和牌結算，結果與 [MatchStatisticsProjector] 由對局當下的事實取得的相同。 */
@MahjongCraftPlatformApi
object ReplayRoundWinProjector {
    /**
     * 合併同一筆交易的和牌結算。
     *
     * @param roundNumber 牌譜保存的局序號，從 1 開始。
     * @param facts 這筆交易的事實。
     * @param players 牌譜保存的全部玩家。
     * @return 和牌結算。這筆交易沒有和牌時為 null。
     */
    fun project(roundNumber: Int, facts: List<HistoryReplayFact>, players: List<HistoryReplayPlayerIdentity>): RoundWinRecord? {
        val settlements = facts.filterIsInstance<HistoryReplayFact.Completion>()
            .filter { it.typeKey == HistoryFactTypeKeys.WIN_SETTLED }
            .map { checkNotNull(it.outcome) { "A replay win must have an outcome" } }
        if (settlements.isEmpty()) return null
        val methods = WinSettlementMethods(
            selfDrawActors = facts.filterIsInstance<HistoryReplayFact.KnownAction>()
                .filter { it.actionType == HistoryActionTypeKeys.TSUMO }
                .mapNotNullTo(mutableSetOf()) { it.actorSeat },
            ronResolved = facts.any { it is HistoryReplayFact.Reaction && it.actionType == HistoryActionTypeKeys.RON },
            outcomeIds = settlements.map { it.reasonId },
        )
        val playerIdsBySeat = players.associate { it.initialSeatIndex to it.playerId }
        val winnerSeats = settlements.flatMapTo(mutableSetOf()) { it.beneficiarySeats }
        val discarderSeats = if (methods.isDiscardWin) settlements.flatMapTo(mutableSetOf()) { it.responsibleSeats } else emptySet()
        return RoundWinRecord(
            roundSerial = roundNumber - 1,
            winnerIds = winnerSeats.mapTo(mutableSetOf()) { playerIdsBySeat.getValue(it) },
            selfDrawnWinnerIds = winnerSeats.filter { methods.methodOf(it) == WinMethod.SELF_DRAW }.mapTo(mutableSetOf()) { playerIdsBySeat.getValue(it) },
            discarderIds = discarderSeats.mapTo(mutableSetOf()) { playerIdsBySeat.getValue(it) },
        )
    }
}
