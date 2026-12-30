package com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform

import com.doublemoon1119.mahjongcraft.flow.api.event.v0.WinMethod
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.StatisticsAction
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.StatisticsActionType
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.StatisticsWin
import com.doublemoon1119.mahjongcraft.flow.common.game.event.GameWinEventProjector
import com.doublemoon1119.mahjongcraft.flow.common.game.event.WinSettlementMethods
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryFactTypeKeys
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryActionTypeKeys
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryReplayFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryReplayPlayerIdentity
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryRoundOutcome
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryRoundState
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryWinDetailField
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryWinDetailValue
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryWinnerDetails
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailField
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailValue
import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import com.doublemoon1119.mahjongcraft.logic.base.TileOrder
import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig
import kotlin.uuid.Uuid

/**
 * 由一場打完的牌譜取得對局數據內容，結果與 [MatchStatisticsProjector] 由對局當下的事實取得的相同。
 *
 * 依序以 [visit] 傳入整場的交易，再以 [calculate] 取得對局數據。一個實例只用於一場對局。
 *
 * @property ruleModuleId 規則模組 ID。
 * @property ruleConfig 這場對局的規則設定。
 * @property tileOrder 這個規則的牌序。
 * @property evaluator 計算登記的統計項目。
 */
@MahjongCraftPlatformApi
class ReplayStatisticsProjector(
    private val ruleModuleId: String,
    private val ruleConfig: MahjongRuleConfig,
    private val tileOrder: TileOrder,
    private val evaluator: PlayerStatisticsItemEvaluator,
) {
    /** 已經傳入的交易，等到知道座位上的玩家後才計算。 */
    private val transactions = mutableListOf<ReplayStatisticsTransaction>()

    /**
     * 收下一筆交易。必須依先後順序呼叫。
     *
     * @param transaction 牌譜的交易。
     */
    fun visit(transaction: ReplayStatisticsTransaction) {
        transactions += transaction
    }

    /**
     * 計算整場對局的對局數據。
     *
     * @param matchId 場次 UUID。
     * @param endedAtEpochMillis 對局結束時間的 UTC 毫秒時間戳。
     * @param players 牌譜保存的全部玩家。
     * @param participants 開局時的全部玩家與當時是否由 AI 操控。
     * @param finalRanksByPlayerId 最終名次。
     * @param finalScoresByPlayerId 最終分數。
     * @return 對局數據。牌譜沒有整場結束的事實時為 null。
     */
    fun calculate(
        matchId: Uuid,
        endedAtEpochMillis: Long,
        players: List<HistoryReplayPlayerIdentity>,
        participants: List<StatisticsParticipant>,
        finalRanksByPlayerId: Map<Uuid, Int>,
        finalScoresByPlayerId: Map<Uuid, Int>,
    ): CompletedMatchStatistics? {
        val playerIdsBySeat = players.associate { it.initialSeatIndex to it.playerId }
        val reasonId = transactions.asSequence().flatMap { it.facts }
            .filterIsInstance<HistoryReplayFact.Completion>()
            .firstOrNull { it.typeKey == HistoryFactTypeKeys.MATCH_COMPLETED }
            ?.outcome?.reasonId ?: return null
        val result = MatchStatisticsEnding.Completed(
            roundCount = transactions.maxOf { it.roundNumber },
            finalRanksByPlayerId = finalRanksByPlayerId,
            finalScoresByPlayerId = finalScoresByPlayerId,
            itemKinds = evaluator.kindsOf(ruleModuleId),
        )
        val wins = transactions.associateWith { wins(it, playerIdsBySeat) }
        return CompletedMatchStatistics.calculate(
            matchId = matchId,
            ruleModuleId = ruleModuleId,
            endedAtEpochMillis = endedAtEpochMillis,
            participants = participants,
            wins = transactions.mapNotNull { roundWin(it, playerIdsBySeat) },
            contributions = transactions.flatMap { contributions(it, wins.getValue(it), playerIdsBySeat) } + evaluator.onMatchCompleted(ruleModuleId, ruleConfig, reasonId, result),
            winRecords = wins.flatMap { (transaction, settled) ->
                settled.map { won -> evaluator.recordWin(ruleModuleId, playerIdsBySeat.getValue(won.details.seatIndex), won.win) { size -> won.hand(size, transaction.stateAfterWin, tileOrder) } }
            },
            result = result,
        )
    }

    /**
     * 合併一筆交易的和牌結算。
     *
     * @param transaction 牌譜的交易。
     * @param playerIdsBySeat 以座位索引的玩家。
     * @return 和牌結算。這筆交易沒有和牌時為 null。
     */
    private fun roundWin(transaction: ReplayStatisticsTransaction, playerIdsBySeat: Map<Int, Uuid>): RoundWinRecord? {
        val settlements = transaction.winSettlements()
        if (settlements.isEmpty()) return null
        val methods = methods(transaction, settlements)
        val winnerSeats = settlements.flatMapTo(mutableSetOf()) { it.beneficiarySeats }
        val discarderSeats = if (methods.isDiscardWin) settlements.flatMapTo(mutableSetOf()) { it.responsibleSeats } else emptySet()
        return RoundWinRecord(
            roundSerial = transaction.roundNumber - 1,
            winnerIds = winnerSeats.mapTo(mutableSetOf()) { playerIdsBySeat.getValue(it) },
            selfDrawnWinnerIds = winnerSeats.filter { methods.methodOf(it) == WinMethod.SELF_DRAW }.mapTo(mutableSetOf()) { playerIdsBySeat.getValue(it) },
            discarderIds = discarderSeats.mapTo(mutableSetOf()) { playerIdsBySeat.getValue(it) },
        )
    }

    /**
     * 計算一筆交易列入的統計項目。
     *
     * @param transaction 牌譜的交易。
     * @param settledWins 這筆交易中各個贏家的和牌。
     * @param playerIdsBySeat 以座位索引的玩家。
     * @return 列入的項目，同一位玩家的同一個項目只有一筆。
     */
    private fun contributions(transaction: ReplayStatisticsTransaction, settledWins: List<SettledWin>, playerIdsBySeat: Map<Int, Uuid>): List<StatisticsContribution> {
        val roundSerial = transaction.roundNumber - 1
        val actions = transaction.facts.mapNotNull { fact -> action(fact, awaitsReaction = transaction.awaitsReaction, awaitsRobbing = transaction.awaitsRobbing) }
            .flatMap { (seat, action) -> evaluator.onAction(ruleModuleId, playerIdsBySeat.getValue(seat), roundSerial, action) }
        val wins = settledWins.flatMap { evaluator.onWin(ruleModuleId, playerIdsBySeat.getValue(it.details.seatIndex), roundSerial, it.win) }
        return (actions + wins).distinctBy { it.playerId to it.itemId }
    }

    /**
     * 取得一筆交易中各個贏家的和牌。
     *
     * @param transaction 牌譜的交易。
     * @param playerIdsBySeat 以座位索引的玩家。
     * @return 每位贏家一筆。
     */
    private fun wins(transaction: ReplayStatisticsTransaction, playerIdsBySeat: Map<Int, Uuid>): List<SettledWin> {
        val settlements = transaction.winSettlements()
        val methods = methods(transaction, settlements)
        return settlements.flatMap { outcome ->
            outcome.winnerDetails.map { winner ->
                val seat = winner.seatIndex
                val method = methods.methodOf(seat)
                val fields = winner.detailFields.map { it.toSettlementField() }
                SettledWin(
                    details = winner,
                    detailFields = fields,
                    win = StatisticsWin(
                        outcomeId = outcome.reasonId,
                        method = method,
                        turn = winTurn(discardCount = transaction.discardCountsBySeat.getValue(seat), method = method),
                        scoreChange = outcome.scoreChangesBySeat.getValue(seat),
                        paymentReasons = outcome.paymentReasonsBySeat[seat].orEmpty(),
                        detailFields = GameWinEventProjector.detailFields(playerIdsBySeat.getValue(seat), fields),
                    ),
                )
            }
        }.distinctBy { it.details.seatIndex }
    }

    /**
     * 取得一項事實中已成立的動作。
     *
     * @param fact 牌譜的事實。
     * @param awaitsReaction 交易前是否正在等待回應。此時接受的動作只是玩家的回應，是否成立以裁定為準。
     * @param awaitsRobbing 等待的是否為搶槓。此時裁定的槓在宣告時已經列入。
     * @return 執行者的座位與動作。不列入統計時為 null。
     */
    private fun action(fact: HistoryReplayFact, awaitsReaction: Boolean, awaitsRobbing: Boolean): Pair<Int, StatisticsAction>? = when (fact) {
        is HistoryReplayFact.Reaction -> {
            val type = when (fact.actionType) {
                HistoryActionTypeKeys.CHI -> StatisticsActionType.CHI
                HistoryActionTypeKeys.PON -> StatisticsActionType.PON
                HistoryActionTypeKeys.KAN -> StatisticsActionType.OPEN_KAN.takeUnless { awaitsRobbing }
                else -> null
            }
            val seat = fact.resolvedActorSeat
            if (type == null || seat == null) null else seat to StatisticsAction(type)
        }
        is HistoryReplayFact.KnownAction -> {
            val action = when (fact.actionType) {
                HistoryActionTypeKeys.KAN -> StatisticsAction(StatisticsActionType.SELF_KAN)
                HistoryActionTypeKeys.EXTENSION -> fact.extensionTypeId?.let { StatisticsAction(StatisticsActionType.EXTENSION, extensionActionId = it) }
                else -> null
            }
            val seat = fact.actorSeat
            if (awaitsReaction || action == null || seat == null) null else seat to action
        }
        else -> null
    }

    /**
     * 判斷一筆交易中各個贏家的和牌方式。
     *
     * @param transaction 牌譜的交易。
     * @param settlements 這筆交易的和牌結算。
     * @return 以座位辨識贏家的和牌方式。
     */
    private fun methods(transaction: ReplayStatisticsTransaction, settlements: List<HistoryRoundOutcome>) = WinSettlementMethods(
        selfDrawActors = transaction.facts.filterIsInstance<HistoryReplayFact.KnownAction>()
            .filter { it.actionType == HistoryActionTypeKeys.TSUMO }
            .mapNotNullTo(mutableSetOf()) { it.actorSeat },
        ronResolved = transaction.facts.any { it is HistoryReplayFact.Reaction && it.actionType == HistoryActionTypeKeys.RON },
        outcomeIds = settlements.map { it.reasonId },
    )

    /** 這筆交易的和牌結算。 */
    private fun ReplayStatisticsTransaction.winSettlements(): List<HistoryRoundOutcome> = facts.filterIsInstance<HistoryReplayFact.Completion>()
        .filter { it.typeKey == HistoryFactTypeKeys.WIN_SETTLED }
        .map { checkNotNull(it.outcome) { "A replay win must have an outcome" } }

    /**
     * 一位贏家在一次結算中的和牌。
     *
     * @property details 牌譜的和牌詳情與手牌。
     * @property detailFields 換成對局中格式的和牌詳情。
     * @property win 提供規則判斷的和牌內容。
     */
    private class SettledWin(val details: HistoryWinnerDetails, val detailFields: List<WinSettlementDetailField>, val win: StatisticsWin) {
        /**
         * 取得和牌的牌面。
         *
         * @param size 和牌的大小。
         * @param state 結算後的桌況。
         * @param tileOrder 規則的牌序。
         * @return 和牌的大小、牌面與詳情。
         */
        fun hand(size: Int, state: HistoryRoundState?, tileOrder: TileOrder): StatisticsWonHand {
            val faces = checkNotNull(state) { "A replay win must have the table after it" }.tileCatalog.tiles
            return StatisticsWonHand(
                size = size,
                points = win.points,
                standingTiles = details.hand?.standingTiles.orEmpty().map { faces[it.tileIndex] }.sortedWith(compareBy(tileOrder) { it.tile }),
                winningTile = details.hand?.winningTile?.let { faces[it.tileIndex] },
                melds = state.players.first { it.initialSeatIndex == details.seatIndex }.melds.map { meld ->
                    StatisticsWonMeld(
                        tiles = meld.tiles.map { faces[it.tileIndex] },
                        faceDownIndexes = meld.tiles.indices.filterTo(mutableSetOf()) { meld.tiles[it] in meld.faceDownTileIds },
                    )
                },
                detailFields = detailFields,
            )
        }
    }
}

/** 換成對局中的和牌詳情欄位。 */
private fun HistoryWinDetailField.toSettlementField(): WinSettlementDetailField = WinSettlementDetailField(
    id = id,
    value = when (val current = value) {
        is HistoryWinDetailValue.Quantities -> WinSettlementDetailValue.Quantities(current.quantities)
        is HistoryWinDetailValue.Entries -> WinSettlementDetailValue.Entries(current.entries)
        is HistoryWinDetailValue.TileFaces -> WinSettlementDetailValue.TileFaces(current.faces)
    },
)

/**
 * 計算和牌時的巡數。
 *
 * @param discardCount 玩家和牌前這一局打出的牌數。
 * @param method 和牌方式。
 * @return 從 1 開始的巡數。
 */
internal fun winTurn(discardCount: Int, method: WinMethod): Int = (if (method == WinMethod.SELF_DRAW) discardCount + 1 else discardCount).coerceAtLeast(1)
