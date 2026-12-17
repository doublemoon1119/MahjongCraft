package com.doublemoon1119.mahjongcraft.flow.server.state

import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.EndedMatchEvidence
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryOutboxEvent
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryRecordingDecision
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryRecordingState
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryRecordingTerminal
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryRecordingTransfer
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import kotlin.uuid.Uuid

/** 每次可接收的完整交易事件上限，避免隔離來源占滿共用待寫容量。 */
internal const val MAX_HISTORY_TRANSFER_BATCH: Int = 64

/**
 * 由現存序號辨識原有記錄。缺少開局證據的對局不從中途新增。
 *
 * @return 帶固定資格的待寫歷史狀態。
 */
internal fun AuthoritativeStateSnapshot.recordingWithDecisions(): HistoryRecordingState {
    val recording = historyRecordingState
    val decisions = recording.decisionsByMatchId.toMutableMap()
    games.values.forEach { game ->
        if (game.matchId !in decisions) {
            decisions[game.matchId] = if (game.matchId in recording.nextSequenceByMatchId) {
                HistoryRecordingDecision.RECORDING
            } else {
                HistoryRecordingDecision.EXCLUDED_NO_OPENING
            }
        }
    }
    return recording.copy(decisionsByMatchId = decisions)
}

/**
 * 永久停止來源並保留第一個缺口，不覆蓋已確認的停止原因。
 *
 * @param matchId 欲停止的轉移。
 * @param decision 停止原因。
 * @return 帶缺口與固定原因的新狀態。
 */
internal fun HistoryRecordingState.stopTransfer(matchId: Uuid, decision: HistoryRecordingDecision): HistoryRecordingState {
    if (decisionsByMatchId[matchId] != HistoryRecordingDecision.RECORDING) return this
    return copy(
        decisionsByMatchId = decisionsByMatchId + (matchId to decision),
        firstMissingSequenceByMatchId = firstMissingSequenceByMatchId + (matchId to (nextSequenceByMatchId[matchId] ?: 1L)),
    )
}

/**
 * 以同一個原因停止所有轉移，以及 [games] 中仍在記錄的對局。對局從目前位置起記下缺口。
 *
 * @param games 要停止記錄的對局。
 * @param decision 停止原因。
 * @return 停止後的記錄狀態。
 */
internal fun HistoryRecordingState.stopAll(games: Collection<Game>, decision: HistoryRecordingDecision): HistoryRecordingState {
    var recording = this
    recording.transfersByMatchId.keys.forEach { id -> recording = recording.stopTransfer(id, decision) }
    games.forEach { game ->
        if (recording.decisionsByMatchId[game.matchId] == HistoryRecordingDecision.RECORDING) {
            recording = recording.recordMissing(game).copy(decisionsByMatchId = recording.decisionsByMatchId + (game.matchId to decision))
        }
    }
    return recording
}

/**
 * 移除儲存端已同步、而且之後沒有再變動的記錄決策與 metadata。進行中的對局、待寫事件與轉移的場次不移除。
 *
 * - 決策候選：目前的記錄決策與 [synced] 相同（包含兩邊都沒有）時，移除決策。
 * - metadata 候選：下一序號、最早缺口、記錄決策與終點四項都與 [synced] 相同（包含兩邊都沒有）時，四項一起移除。
 *
 * @param synced 這次同步取樣、用來寫入儲存端與比對的記錄狀態。
 * @param decisionIds 可以移除記錄決策的場次。
 * @param metadataIds 可以移除全部 metadata 的場次。
 * @param liveMatchIds 權威狀態中進行中的場次。
 * @return 移除後的記錄狀態。
 */
internal fun HistoryRecordingState.withoutSynchronized(
    synced: HistoryRecordingState,
    decisionIds: Set<Uuid>,
    metadataIds: Set<Uuid>,
    liveMatchIds: Set<Uuid>,
): HistoryRecordingState {
    val protected = buildSet {
        addAll(liveMatchIds)
        pendingEvents.mapTo(this) { it.matchId }
        addAll(transfersByMatchId.keys)
    }
    val removableDecisions = (decisionIds - protected).filterTo(mutableSetOf()) { id ->
        decisionsByMatchId[id] == synced.decisionsByMatchId[id]
    }
    val removableMetadata = (metadataIds - protected).filterTo(mutableSetOf()) { id ->
        nextSequenceByMatchId[id] == synced.nextSequenceByMatchId[id] &&
            firstMissingSequenceByMatchId[id] == synced.firstMissingSequenceByMatchId[id] &&
            decisionsByMatchId[id] == synced.decisionsByMatchId[id] &&
            terminalByMatchId[id] == synced.terminalByMatchId[id]
    }
    return copy(
        nextSequenceByMatchId = nextSequenceByMatchId - removableMetadata,
        firstMissingSequenceByMatchId = firstMissingSequenceByMatchId - removableMetadata,
        decisionsByMatchId = decisionsByMatchId - removableDecisions - removableMetadata,
        terminalByMatchId = terminalByMatchId - removableMetadata,
    )
}

/**
 * 丟棄已修剪而且已離開進行中集合的場次的記錄。仍在進行中或轉移中的場次改為已修剪而停止記錄。
 *
 * @param confirmed 儲存端已確認修剪的場次。
 * @param liveMatchIds 權威狀態中進行中的場次。
 * @return 修剪後的記錄狀態。
 */
internal fun HistoryRecordingState.withoutPruned(confirmed: Set<Uuid>, liveMatchIds: Set<Uuid>): HistoryRecordingState {
    val active = liveMatchIds + transfersByMatchId.keys
    val removable = confirmed - active
    val decisions = (decisionsByMatchId - removable).toMutableMap()
    (confirmed intersect active).forEach { decisions[it] = HistoryRecordingDecision.STOPPED_PRUNED }
    return copy(
        pendingEvents = pendingEvents.filterNot { it.matchId in removable },
        nextSequenceByMatchId = nextSequenceByMatchId - removable,
        firstMissingSequenceByMatchId = firstMissingSequenceByMatchId - removable,
        decisionsByMatchId = decisions,
        terminalByMatchId = terminalByMatchId - removable,
    )
}

/**
 * 載入時中斷所有進行中的轉移：停止記錄、記下未完成的終點並清空轉移。
 *
 * @param nowMillis 有轉移要中斷時取得終點時間。
 * @return 沒有轉移的記錄狀態。
 */
internal fun HistoryRecordingState.withInterruptedTransfers(nowMillis: () -> Long): HistoryRecordingState {
    var recording = this
    recording.transfersByMatchId.forEach { (id, transfer) ->
        recording = recording.stopTransfer(id, HistoryRecordingDecision.STOPPED_TRANSFER_INTERRUPTED).copy(
            terminalByMatchId = recording.terminalByMatchId + (id to HistoryRecordingTerminal(nowMillis(), false, transfer.venueId)),
        )
    }
    return recording.copy(transfersByMatchId = emptyMap())
}

/**
 * 確認 [game] 的場次與場地還沒有記錄或轉移。
 *
 * @param game 要開始轉移的對局。
 * @throws IllegalArgumentException 場次已有記錄或轉移，或場地已有轉移。
 */
internal fun HistoryRecordingState.checkTransferStart(game: Game) {
    require(game.matchId !in nextSequenceByMatchId && game.matchId !in decisionsByMatchId && game.matchId !in transfersByMatchId) {
        "History transfer match already exists"
    }
    require(transfersByMatchId.values.none { it.venueId == game.id }) { "History transfer venue already exists" }
}

/**
 * 開始記錄 [game] 的轉移，序號從 1 開始。
 *
 * @param game 要開始轉移的對局。
 * @return 開始轉移後的記錄狀態。
 */
internal fun HistoryRecordingState.withStartedTransfer(game: Game): HistoryRecordingState = copy(
    nextSequenceByMatchId = nextSequenceByMatchId + (game.matchId to 1L),
    decisionsByMatchId = decisionsByMatchId + (game.matchId to HistoryRecordingDecision.RECORDING),
    transfersByMatchId = transfersByMatchId + (game.matchId to HistoryRecordingTransfer(game.id)),
)

/**
 * 確認一批轉移事件接續目前序號、交易完整並依序排列；第一批必須從開局開始。
 *
 * @param matchId 轉移的場次。
 * @param events 這批事件。
 * @throws IllegalArgumentException 序號不連續、交易邊界不符、交易不完整或順序錯誤，或序號已用盡。
 */
internal fun HistoryRecordingState.checkTransferBatch(matchId: Uuid, events: List<HistoryOutboxEvent>) {
    val next = nextSequenceByMatchId.getValue(matchId)
    require(events.first().sequence == next && events.zipWithNext().all { (a, b) -> a.sequence + 1 == b.sequence }) {
        "History transfer sequence is not contiguous"
    }
    require(events.first().transactionFirstSequence == next && events.all { it.transactionFirstSequence in next..it.sequence }) {
        "History transfer transaction boundary is invalid"
    }
    require(events.groupBy { it.transactionFirstSequence }.all { (first, transaction) -> transaction.first().sequence == first }) {
        "History transfer transaction is incomplete"
    }
    require(events.zipWithNext().all { (a, b) -> a.transactionFirstSequence <= b.transactionFirstSequence }) {
        "History transfer transactions are not ordered"
    }
    require(next != 1L || events.first().fact is HistoryFact.MatchStarted) { "History transfer must start with match opening" }
    require(events.last().sequence < Long.MAX_VALUE) { "History transfer sequence exhausted" }
}

/**
 * 接收一批已確認的轉移事件：加入待寫事件、推進序號，並記下這批事件與是否已收到終局。
 *
 * @param matchId 轉移的場次。
 * @param transfer 這個場次目前的轉移。
 * @param events 這批事件。
 * @return 接收後的記錄狀態。
 */
internal fun HistoryRecordingState.withTransferBatch(
    matchId: Uuid,
    transfer: HistoryRecordingTransfer,
    events: List<HistoryOutboxEvent>,
): HistoryRecordingState = copy(
    pendingEvents = pendingEvents + events,
    nextSequenceByMatchId = nextSequenceByMatchId + (matchId to events.last().sequence + 1L),
    transfersByMatchId = transfersByMatchId + (
        matchId to transfer.copy(
            lastAcceptedBatch = events.toList(),
            matchCompleted = transfer.matchCompleted || events.any { it.fact is HistoryFact.MatchCompleted },
        )
        ),
)

/**
 * 結束轉移並記下終點。只有仍在記錄、而且已收到終局與回到房間的轉移算完成，其他都以中斷停止。
 *
 * @param matchId 轉移的場次。
 * @param transfer 這個場次目前的轉移。
 * @param terminal 來源回報的終點。
 * @return 結束轉移後的記錄狀態。
 * @throws IllegalArgumentException 終點的場地不符，或要求完成卻沒有完整的終局證據。
 */
internal fun HistoryRecordingState.withFinishedTransfer(
    matchId: Uuid,
    transfer: HistoryRecordingTransfer,
    terminal: HistoryRecordingTerminal,
): HistoryRecordingState {
    require(terminal.venueId == transfer.venueId) { "History transfer terminal venue does not match" }
    val completed = terminal.completed && decisionsByMatchId[matchId] == HistoryRecordingDecision.RECORDING
    require(!completed || (transfer.matchCompleted && transfer.lastAcceptedBatch.lastOrNull()?.fact is HistoryFact.ReturnedToRoom)) {
        "History transfer cannot finish without complete match evidence"
    }
    val stopped = if (completed) this else stopTransfer(matchId, HistoryRecordingDecision.STOPPED_TRANSFER_INTERRUPTED)
    return stopped.copy(
        transfersByMatchId = stopped.transfersByMatchId - matchId,
        terminalByMatchId = stopped.terminalByMatchId + (matchId to terminal.copy(completed = completed)),
    )
}

/**
 * 記下這次提交中正式終局的場次：對局在提交後已結束，提交前不是同一場的已結束狀態。
 *
 * @param previous 提交前的權威狀態。
 * @param next 提交後的權威狀態。
 * @return 加入終局證據後的記錄狀態。
 */
internal fun HistoryRecordingState.withEndedMatches(previous: AuthoritativeStateSnapshot, next: AuthoritativeStateSnapshot): HistoryRecordingState = next.games.values
    .filter { game -> game.isMatchOver && previous.games[game.id]?.let { old -> old.matchId == game.matchId && old.isMatchOver } != true }
    .fold(this) { recording, game ->
        recording.recordEndedMatch(
            matchId = game.matchId,
            evidence = EndedMatchEvidence(
                participantIds = game.tableState.players.mapTo(mutableSetOf()) { it.id },
                decision = recording.decisionsByMatchId[game.matchId],
            ),
        )
    }
