package com.doublemoon1119.mahjongcraft.flow.server.state

import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryStepFrame
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryTableChange
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryTableResult
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryRecordingDecision
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryRecordingPolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryRecordingTerminal
import com.doublemoon1119.mahjongcraft.flow.server.game.history.HistoryTilePresentationResolver
import com.doublemoon1119.mahjongcraft.flow.server.state.result.HistoryRecordingObserver
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import kotlin.time.Clock
import kotlin.time.TimeSource
import kotlin.uuid.Uuid

/**
 * 在權威交易中記下歷史：決定新場次是否記錄、記下離場對局的終點、把交易的歷史草稿與桌況變化加到待寫事件，並記下終局證據。
 *
 * 只在交易鎖內、狀態有改變時呼叫。
 *
 * @property historyClock 歷史事件與終點的時間來源。
 * @property maxPendingHistoryEvents 待寫歷史事件的上限。
 * @property historyRecordingObserver 觀察每次記錄的耗時與新增事件數。
 * @property recordingTimeSource 量測每次記錄耗時的時間來源。
 * @property tilePresentationResolver 解析牌張呈現。沒有時不記錄牌張呈現變化。
 * @property failureReporter 回報桌況變化或歷史記錄失敗。
 */
internal class AuthoritativeHistoryRecorder(
    private val historyClock: Clock,
    private val maxPendingHistoryEvents: Int,
    private val historyRecordingObserver: HistoryRecordingObserver?,
    private val recordingTimeSource: TimeSource,
    private val tilePresentationResolver: HistoryTilePresentationResolver?,
    private val failureReporter: AuthoritativeStateFailureReporter,
) {
    /**
     * 記下一筆交易的歷史。
     *
     * @param previous 交易前的權威狀態。
     * @param update 這筆交易，提供交易後的狀態、歷史草稿與記錄失敗。
     * @param policy 目前的新場資格政策。
     * @param storageAvailable 歷史儲存目前是否可用。
     * @return 帶有更新後歷史記錄狀態的交易後狀態。
     */
    fun record(
        previous: AuthoritativeStateSnapshot,
        update: AuthoritativeStateUpdate<*>,
        policy: HistoryRecordingPolicy,
        storageAvailable: Boolean,
    ): AuthoritativeStateSnapshot {
        var recording = update.state.recordingWithDecisions()
        update.state.games.values.forEach { game ->
            if (previous.games[game.id]?.matchId != game.matchId) {
                val hasOpening = update.historyDraftsByVenueId[game.id].orEmpty().any { it.fact is HistoryFact.MatchStarted }
                val decision = if (hasOpening) policy.decide(game) else HistoryRecordingDecision.EXCLUDED_NO_OPENING
                recording = recording.copy(decisionsByMatchId = recording.decisionsByMatchId + (game.matchId to decision))
            }
        }
        val timestamp = historyClock.now().toEpochMilliseconds()
        val previousHistory = previous.historyRecordingState
        val removedOrReplaced = previous.games.values.filter { old ->
            val replacement = update.state.games[old.id]
            replacement == null || replacement.matchId != old.matchId
        }
        val terminals = removedOrReplaced.filter { old ->
            old.matchId in previousHistory.nextSequenceByMatchId ||
                old.matchId in previousHistory.pendingEvents.map { it.matchId } ||
                old.matchId in previousHistory.firstMissingSequenceByMatchId ||
                previousHistory.decisionsByMatchId[old.matchId] == HistoryRecordingDecision.RECORDING ||
                previousHistory.decisionsByMatchId[old.matchId] == HistoryRecordingDecision.STOPPED_CONFIG_DISABLED ||
                previousHistory.decisionsByMatchId[old.matchId] == HistoryRecordingDecision.STOPPED_STORAGE_UNAVAILABLE ||
                previousHistory.decisionsByMatchId[old.matchId] == HistoryRecordingDecision.STOPPED_EXTERNALLY_MODIFIED
        }.associate { old ->
            old.matchId to HistoryRecordingTerminal(timestamp, old.isMatchOver, old.id)
        }
        recording = recording.copy(terminalByMatchId = recording.terminalByMatchId + terminals)
        if (!storageAvailable) {
            update.state.games.values.forEach { game ->
                if (previous.games[game.id] != game &&
                    recording.decisionsByMatchId[game.matchId] == HistoryRecordingDecision.RECORDING
                ) {
                    recording = recording.recordMissing(game).copy(
                        decisionsByMatchId = recording.decisionsByMatchId +
                            (game.matchId to HistoryRecordingDecision.STOPPED_STORAGE_UNAVAILABLE),
                    )
                }
            }
        }
        val recordingMark = historyRecordingObserver?.let { recordingTimeSource.markNow() }
        val withDrafts = update.historyDraftsByVenueId.entries.fold(recording) { recording, entry ->
            val game = update.state.games[entry.key] ?: previous.games[entry.key]
                ?: error("History event references unknown venue ${entry.key}")
            val completedReturn = game.isMatchOver && entry.value.all { it.fact is HistoryFact.ReturnedToRoom }
            if (!storageAvailable || (!policy.enabled && !completedReturn) || recording.decisionsByMatchId[game.matchId] != HistoryRecordingDecision.RECORDING) return@fold recording
            val before = previous.games[entry.key]?.tableState
            val after = update.state.games[entry.key]?.tableState
            val hasSnapshot = entry.value.any { it.fact is HistoryFact.MatchStarted || it.fact is HistoryFact.RoundStarted }
            val resultDraft = if (after != null && before != after && !hasSnapshot) {
                val change = if (before == null) {
                    null
                } else {
                    runCatching { HistoryTableChange.between(before, after) }
                        .onFailure { failureReporter.onHistoryTableChangeUnavailable(game.matchId, it) }
                        .getOrNull()
                }
                HistoryEventDraft(
                    actorPlayerId = null,
                    fact = HistoryFact.TableChanged(
                        result = change?.let(HistoryTableResult::Change)
                            ?: HistoryTableResult.Checkpoint("mahjongcraft:unsupported_structural_change", after),
                    ),
                )
            } else {
                null
            }
            runCatching {
                val (stepDrafts, semanticDrafts) = entry.value.partition { it.fact is HistoryFact.TableStepsPresented }
                val stepsDraft = stepsDraft(game.matchId, before, after, hasSnapshot, stepDrafts)
                val presentationDraft = tilePresentationDraft(before, after, hasSnapshot)
                recording.append(game, semanticDrafts + listOfNotNull(stepsDraft, presentationDraft, resultDraft), timestamp, maxPendingHistoryEvents)
            }.getOrElse { failure ->
                failureReporter.onHistoryRecordingFailed(game.matchId, failure)
                recording.recordMissing(game)
            }
        }
        if (recordingMark != null && update.historyDraftsByVenueId.isNotEmpty()) {
            val appended = (withDrafts.pendingEvents.size - recording.pendingEvents.size).coerceAtLeast(0)
            historyRecordingObserver.onHistoryRecorded(recordingMark.elapsedNow(), appended)
        }
        val recordingState = update.historyRecordingFailures.entries.fold(withDrafts) { recording, (venueId, failure) ->
            val game = update.state.games[venueId] ?: previous.games[venueId]
            val skipsRecording = game == null ||
                (!policy.enabled && !game.isMatchOver) ||
                recording.decisionsByMatchId[game.matchId] != HistoryRecordingDecision.RECORDING
            if (skipsRecording) {
                recording
            } else {
                failureReporter.onHistoryRecordingFailed(game.matchId, failure)
                recording.recordMissing(game)
            }
        }
        val active = update.state.games.values.mapTo(mutableSetOf()) { it.matchId } + recordingState.transfersByMatchId.keys
        return update.state.copy(
            historyRecordingState = recordingState.withEndedMatches(previous = previous, next = update.state).copy(
                decisionsByMatchId = recordingState.decisionsByMatchId.filter { (matchId, decision) ->
                    matchId in active ||
                        decision == HistoryRecordingDecision.RECORDING ||
                        decision == HistoryRecordingDecision.STOPPED_CONFIG_DISABLED ||
                        decision == HistoryRecordingDecision.STOPPED_STORAGE_UNAVAILABLE ||
                        decision == HistoryRecordingDecision.STOPPED_TRANSFER_INTERRUPTED ||
                        decision == HistoryRecordingDecision.STOPPED_PRUNED ||
                        decision == HistoryRecordingDecision.STOPPED_EXTERNALLY_MODIFIED
                },
            ),
        )
    }

    /**
     * 整理交易的分段呈現：補上每段的牌張呈現變化，放在語意事實之後、牌張呈現與桌況結果之前。
     *
     * 以下情況不記錄：開局交易、對局新建或移除、超過 [HistoryStepFrame.MAX_PER_TRANSACTION] 段（回報後略過）、同一交易有多筆分段呈現
     * （只保留最後一筆）。
     *
     * @param matchId 這筆交易的場次，回報時使用。
     * @param before 交易前的桌況。
     * @param after 交易後的桌況。
     * @param hasSnapshot 本交易是否保存開局完整桌況。
     * @param drafts 使用案例交出的分段呈現。
     * @return 要寫入的分段呈現。不記錄時為 null。
     */
    private fun stepsDraft(
        matchId: Uuid,
        before: TableState?,
        after: TableState?,
        hasSnapshot: Boolean,
        drafts: List<HistoryEventDraft>,
    ): HistoryEventDraft? {
        val fact = drafts.lastOrNull()?.fact as? HistoryFact.TableStepsPresented ?: return null
        if (hasSnapshot || before == null || after == null || fact.frames.isEmpty()) return null
        if (fact.frames.size > HistoryStepFrame.MAX_PER_TRANSACTION) {
            failureReporter.onHistoryTableChangeUnavailable(
                matchId = matchId,
                failure = IllegalStateException("A transaction presented ${fact.frames.size} steps; the replay keeps at most $HistoryStepFrame.MAX_PER_TRANSACTION"),
            )
            return null
        }
        val resolver = tilePresentationResolver
        var state: TableState = before
        var presentations = resolver?.resolve(before).orEmpty()
        val frames = fact.frames.map { frame ->
            state = when (val result = frame.result) {
                is HistoryTableResult.Change -> result.change.applyTo(state)
                is HistoryTableResult.Checkpoint -> result.tableState
            }
            if (resolver == null) return@map frame
            val current = resolver.resolve(state)
            val changes = current.filter { (tileId, presentation) -> presentations[tileId] != presentation }
            presentations = current
            frame.copy(presentations = changes)
        }
        return HistoryEventDraft(actorPlayerId = null, fact = HistoryFact.TableStepsPresented(frames))
    }

    /**
     * 建立牌張呈現變化：開局交易列出所有牌，其他交易只列出呈現改變的牌。
     *
     * @param before 交易前的桌況。新對局為 null。
     * @param after 交易後的桌況。對局移除時為 null。
     * @param hasSnapshot 本交易是否保存開局完整桌況。
     * @return 呈現變化的歷史事件。沒有解算器、沒有桌況或沒有變化時為 null。
     */
    private fun tilePresentationDraft(
        before: TableState?,
        after: TableState?,
        hasSnapshot: Boolean,
    ): HistoryEventDraft? {
        val resolver = tilePresentationResolver ?: return null
        if (after == null || (!hasSnapshot && before == after)) return null
        val current = resolver.resolve(after)
        val previous = if (hasSnapshot || before == null) emptyMap() else resolver.resolve(before)
        val changes = current.filter { (tileId, presentation) -> previous[tileId] != presentation }
        if (changes.isEmpty()) return null
        return HistoryEventDraft(actorPlayerId = null, fact = HistoryFact.TilePresentationChanged(changes))
    }
}
