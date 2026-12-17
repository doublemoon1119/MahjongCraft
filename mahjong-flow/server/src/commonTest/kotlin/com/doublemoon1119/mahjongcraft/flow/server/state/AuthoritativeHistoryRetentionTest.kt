package com.doublemoon1119.mahjongcraft.flow.server.state

import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryOutboxEvent
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryPruningConfirmation
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryRecordingDecision
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryRecordingState
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryRecordingTerminal
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.server.state.result.openGame
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.uuid.Uuid

/** 驗證歷史 metadata 清理與 tombstone 證明的範圍。 */
class AuthoritativeHistoryRetentionTest {
    /** 確認移除有歷史證據的對局會保存終點，載入狀態不會自行推導移除事件。 */
    @Test
    fun `game removal records terminal without load inference`() = runTest {
        val table = FakeTableStateFactory.create()
        val game = Game(table, GameFlowConfig())
        val store = AuthoritativeStateStore()
        store.load(
            state = AuthoritativeStateSnapshot(
                games = mapOf(table.id to game),
                historyRecordingState = HistoryRecordingState(nextSequenceByMatchId = mapOf(game.matchId to 2L)),
            ),
        )
        store.update { state -> AuthoritativeStateUpdate(state.copy(games = emptyMap()), Unit) }
        val terminal = store.snapshot().historyRecordingState.terminalByMatchId[game.matchId]
        assertEquals(table.id, terminal?.venueId)
        val loaded = AuthoritativeStateStore()
        loaded.load(AuthoritativeStateSnapshot())
        assertTrue(loaded.snapshot().historyRecordingState.terminalByMatchId.isEmpty())
    }

    /** 確認同一場地替換場次時，舊場次終點仍被保存。 */
    @Test
    fun `same table match replacement records old terminal`() = runTest {
        val table = FakeTableStateFactory.create()
        val oldGame = Game(table, GameFlowConfig())
        val newGame = oldGame.copy(matchId = Uuid.random())
        val store = AuthoritativeStateStore()
        store.load(
            state = AuthoritativeStateSnapshot(
                games = mapOf(table.id to oldGame),
                historyRecordingState = HistoryRecordingState(nextSequenceByMatchId = mapOf(oldGame.matchId to 2L)),
            ),
        )
        store.update { state -> AuthoritativeStateUpdate(state.copy(games = mapOf(table.id to newGame)), Unit) }
        assertEquals(table.id, store.snapshot().historyRecordingState.terminalByMatchId[oldGame.matchId]?.venueId)
    }

    /** 確認活動中的 tombstone 證明保留對局與待寫事件，只停止後續追加。 */
    @Test
    fun `active pruning proof retains game and pending event`() = runTest {
        val table = FakeTableStateFactory.create()
        val game = Game(table, GameFlowConfig())
        val event = HistoryOutboxEvent(
            matchId = game.matchId,
            venueId = game.id,
            roundNumber = 1,
            sequence = 1L,
            transactionFirstSequence = 1L,
            occurredAtEpochMillis = 1L,
            actorPlayerId = null,
            fact = HistoryFact.ReturnedToRoom,
        )
        val store = AuthoritativeStateStore()
        store.load(
            state = AuthoritativeStateSnapshot(
                games = mapOf(game.id to game),
                historyRecordingState = HistoryRecordingState(pendingEvents = listOf(event)),
            ),
        )
        store.acknowledgePrunedHistory(listOf(HistoryPruningConfirmation(game.matchId, 2L, "tombstone")))
        val state = store.snapshot()
        assertEquals(game, state.games[game.id])
        assertEquals(listOf(event), state.historyRecordingState.pendingEvents)
        assertEquals(HistoryRecordingDecision.STOPPED_PRUNED, state.historyRecordingState.decisionsByMatchId[game.matchId])
    }

    /** 確認非活動 tombstone 只移除收據涵蓋的待寫事件。 */
    @Test
    fun `inactive pruning proof preserves unrelated pending event`() = runTest {
        val first = Uuid.random()
        val second = Uuid.random()
        val table = Uuid.random()
        fun event(match: Uuid) = HistoryOutboxEvent(
            matchId = match,
            venueId = table,
            roundNumber = 1,
            sequence = 1L,
            transactionFirstSequence = 1L,
            occurredAtEpochMillis = 1L,
            actorPlayerId = null,
            fact = HistoryFact.ReturnedToRoom,
        )
        val store = AuthoritativeStateStore()
        store.load(
            state = AuthoritativeStateSnapshot(
                historyRecordingState = HistoryRecordingState(
                    pendingEvents = listOf(event(first), event(second)),
                ),
            ),
        )
        store.acknowledgePrunedHistory(listOf(HistoryPruningConfirmation(first, 2L, "tombstone")))
        assertEquals(listOf(second), store.snapshot().historyRecordingState.pendingEvents.map { it.matchId })
    }

    /** 確認 metadata acknowledgement 不會清理活動場次或待寫事件。 */
    @Test
    fun `metadata acknowledgement protects active and pending matches`() = runTest {
        val active = Uuid.random()
        val terminal = Uuid.random()
        val store = AuthoritativeStateStore()
        val table = FakeTableStateFactory.create()
        val activeGame = Game(table, GameFlowConfig(), matchId = active)
        store.load(
            state = AuthoritativeStateSnapshot(
                historyRecordingState = HistoryRecordingState(
                    nextSequenceByMatchId = mapOf(active to 2L, terminal to 3L),
                    firstMissingSequenceByMatchId = mapOf(terminal to 2L),
                    decisionsByMatchId = mapOf(active to HistoryRecordingDecision.RECORDING),
                    terminalByMatchId = mapOf(terminal to HistoryRecordingTerminal(100L, true, Uuid.random())),
                ),
                games = mapOf(table.id to activeGame),
            ),
        )

        store.acknowledgeSynchronizedHistory(store.snapshot().historyRecordingState, decisionIds = emptySet(), metadataIds = setOf(active, terminal))

        val state = store.snapshot().historyRecordingState
        assertEquals(2L, state.nextSequenceByMatchId[active])
        assertTrue(terminal !in state.nextSequenceByMatchId)
        assertTrue(terminal !in state.terminalByMatchId)
    }

    /** 同步之後四項 metadata 任一項變動的場次都留著，等下一次同步；沒變動的場次四項一起移除。 */
    @Test
    fun `metadata acknowledgement keeps matches changed after the sync`() = runTest {
        val unchanged = Uuid.random()
        val nextChanged = Uuid.random()
        val missingChanged = Uuid.random()
        val decisionChanged = Uuid.random()
        val terminalChanged = Uuid.random()
        val ids = listOf(unchanged, nextChanged, missingChanged, decisionChanged, terminalChanged)
        val terminal = HistoryRecordingTerminal(100L, true, Uuid.random())
        val synced = HistoryRecordingState(
            nextSequenceByMatchId = ids.associateWith { 3L },
            firstMissingSequenceByMatchId = ids.associateWith { 2L },
            decisionsByMatchId = ids.associateWith { HistoryRecordingDecision.RECORDING },
            terminalByMatchId = ids.associateWith { terminal },
        )
        val current = synced.copy(
            nextSequenceByMatchId = synced.nextSequenceByMatchId + (nextChanged to 4L),
            firstMissingSequenceByMatchId = synced.firstMissingSequenceByMatchId - missingChanged,
            decisionsByMatchId = synced.decisionsByMatchId + (decisionChanged to HistoryRecordingDecision.STOPPED_STORAGE_UNAVAILABLE),
            terminalByMatchId = synced.terminalByMatchId + (terminalChanged to terminal.copy(endedAtEpochMillis = 200L)),
        )
        val store = AuthoritativeStateStore()
        store.load(AuthoritativeStateSnapshot(historyRecordingState = current))

        store.acknowledgeSynchronizedHistory(synced, decisionIds = emptySet(), metadataIds = ids.toSet())

        val state = store.snapshot().historyRecordingState
        val retained = ids - unchanged
        assertEquals(retained.toSet(), state.nextSequenceByMatchId.keys)
        assertEquals(retained.toSet() - missingChanged, state.firstMissingSequenceByMatchId.keys)
        assertEquals(retained.toSet(), state.decisionsByMatchId.keys)
        assertEquals(retained.toSet(), state.terminalByMatchId.keys)
        assertEquals(
            expected = current.copy(
                nextSequenceByMatchId = current.nextSequenceByMatchId - unchanged,
                firstMissingSequenceByMatchId = current.firstMissingSequenceByMatchId - unchanged,
                decisionsByMatchId = current.decisionsByMatchId - unchanged,
                terminalByMatchId = current.terminalByMatchId - unchanged,
            ),
            actual = state,
        )
    }

    /** 記錄決策的確認只比對決策；同步之後換成別的決策，或同步時還沒有決策的場次都留著。 */
    @Test
    fun `decision acknowledgement keeps decisions changed after the sync`() = runTest {
        val unchanged = Uuid.random()
        val changed = Uuid.random()
        val added = Uuid.random()
        val synced = HistoryRecordingState(
            nextSequenceByMatchId = mapOf(unchanged to 2L, changed to 2L, added to 2L),
            decisionsByMatchId = mapOf(
                unchanged to HistoryRecordingDecision.STOPPED_STORAGE_UNAVAILABLE,
                changed to HistoryRecordingDecision.RECORDING,
            ),
        )
        val current = synced.copy(
            nextSequenceByMatchId = synced.nextSequenceByMatchId + (unchanged to 5L),
            decisionsByMatchId = synced.decisionsByMatchId +
                (changed to HistoryRecordingDecision.STOPPED_EXTERNALLY_MODIFIED) +
                (added to HistoryRecordingDecision.STOPPED_PRUNED),
        )
        val store = AuthoritativeStateStore()
        store.load(AuthoritativeStateSnapshot(historyRecordingState = current))

        store.acknowledgeSynchronizedHistory(synced, decisionIds = setOf(unchanged, changed, added), metadataIds = emptySet())

        val state = store.snapshot().historyRecordingState
        assertEquals(
            expected = mapOf(
                changed to HistoryRecordingDecision.STOPPED_EXTERNALLY_MODIFIED,
                added to HistoryRecordingDecision.STOPPED_PRUNED,
            ),
            actual = state.decisionsByMatchId,
        )
        assertEquals(current.nextSequenceByMatchId, state.nextSequenceByMatchId)
    }

    /**
     * 同一場次同時是兩類候選時，兩類都用確認前的同一份狀態判定：
     * - 全部沒變動時四項一起移除，不會因為決策先移除而被當成有變動。
     * - 只有終點變動時移除決策、保留其他 metadata。
     */
    @Test
    fun `overlapping acknowledgements are judged against one state`() = runTest {
        val unchanged = Uuid.random()
        val terminalChanged = Uuid.random()
        val terminal = HistoryRecordingTerminal(100L, true, Uuid.random())
        val synced = HistoryRecordingState(
            nextSequenceByMatchId = mapOf(unchanged to 3L, terminalChanged to 3L),
            decisionsByMatchId = mapOf(
                unchanged to HistoryRecordingDecision.STOPPED_STORAGE_UNAVAILABLE,
                terminalChanged to HistoryRecordingDecision.STOPPED_STORAGE_UNAVAILABLE,
            ),
            terminalByMatchId = mapOf(unchanged to terminal),
        )
        val current = synced.copy(terminalByMatchId = synced.terminalByMatchId + (terminalChanged to terminal))
        val store = AuthoritativeStateStore()
        store.load(AuthoritativeStateSnapshot(historyRecordingState = current))

        val both = setOf(unchanged, terminalChanged)
        store.acknowledgeSynchronizedHistory(synced, decisionIds = both, metadataIds = both)

        assertEquals(
            expected = HistoryRecordingState(
                nextSequenceByMatchId = mapOf(terminalChanged to 3L),
                terminalByMatchId = mapOf(terminalChanged to terminal),
            ),
            actual = store.snapshot().historyRecordingState,
        )
    }

    /** 仍有待寫事件或進行中轉移的場次，就算同步之後沒變動也不移除決策或 metadata。 */
    @Test
    fun `synchronized acknowledgement protects pending and transferring matches`() = runTest {
        val pending = HistoryOutboxEvent(
            matchId = Uuid.random(),
            venueId = Uuid.random(),
            roundNumber = 1,
            sequence = 1L,
            transactionFirstSequence = 1L,
            occurredAtEpochMillis = 1L,
            actorPlayerId = null,
            fact = HistoryFact.ReturnedToRoom,
        )
        val store = AuthoritativeStateStore(historyRecordingEnabled = true)
        store.load(
            state = AuthoritativeStateSnapshot(
                historyRecordingState = HistoryRecordingState(
                    pendingEvents = listOf(pending),
                    nextSequenceByMatchId = mapOf(pending.matchId to 2L),
                    decisionsByMatchId = mapOf(pending.matchId to HistoryRecordingDecision.STOPPED_STORAGE_UNAVAILABLE),
                ),
            ),
        )
        val transferred = Game(FakeTableStateFactory.create(), GameFlowConfig())
        assertTrue(store.beginHistoryTransfer(transferred))
        val transferring = transferred.matchId
        val base = store.snapshot().historyRecordingState

        val both = setOf(pending.matchId, transferring)
        store.acknowledgeSynchronizedHistory(base, decisionIds = both, metadataIds = both)

        assertEquals(base, store.snapshot().historyRecordingState)
    }

    /** 確認清理證明只影響指定的非活動場次。 */
    @Test
    fun `pruning confirmation removes only confirmed inactive metadata`() = runTest {
        val first = Uuid.random()
        val second = Uuid.random()
        val store = AuthoritativeStateStore()
        store.load(
            state = AuthoritativeStateSnapshot(
                historyRecordingState = HistoryRecordingState(
                    nextSequenceByMatchId = mapOf(first to 2L, second to 4L),
                    terminalByMatchId = mapOf(
                        first to HistoryRecordingTerminal(100L, true, Uuid.random()),
                        second to HistoryRecordingTerminal(200L, false, Uuid.random()),
                    ),
                ),
            ),
        )

        store.acknowledgePrunedHistory(listOf(HistoryPruningConfirmation(first, 300L, "archived")))

        val state = store.snapshot().historyRecordingState
        assertTrue(first !in state.nextSequenceByMatchId)
        assertTrue(first !in state.terminalByMatchId)
        assertEquals(4L, state.nextSequenceByMatchId[second])
        assertTrue(second in state.terminalByMatchId)
    }

    /** 確認清理證明拒絕無效的時間戳與原因。 */
    @Test
    fun `pruning confirmation validates proof fields`() {
        assertFailsWith<IllegalArgumentException> {
            HistoryPruningConfirmation(Uuid.random(), -1L, "archived")
        }
        assertFailsWith<IllegalArgumentException> {
            HistoryPruningConfirmation(Uuid.random(), 1L, " ")
        }
    }

    /** 停用儲存端的要求在等待鎖期間失效時，鎖內的條件擋下停用：可用性旗標與記錄決定都不變。 */
    @Test
    fun `a storage pause that becomes stale while waiting for the lock is not applied`() = runTest {
        val store = AuthoritativeStateStore(historyRecordingEnabled = true)
        val game = store.openGame(FakeTableStateFactory.create())
        val holding = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val holder = launch {
            store.update { state ->
                holding.complete(Unit)
                release.await()
                AuthoritativeStateUpdate(state, Unit)
            }
        }
        holding.await()
        var stillValid = true
        val pausing = async { store.applyHistoryStorageAvailability(false) { stillValid } }
        yield()

        stillValid = false
        release.complete(Unit)
        holder.join()

        assertFalse(pausing.await())
        assertTrue(store.isHistoryStorageAvailable)
        assertEquals(HistoryRecordingDecision.RECORDING, store.snapshot().historyRecordingState.decisionsByMatchId[game.matchId])
    }

    /** 確認、診斷與清理收據的確認在等待鎖期間失效時，鎖內的條件擋下確認，權威狀態不變。 */
    @Test
    fun `history acknowledgements that become stale while waiting for the lock are not applied`() = runTest {
        val ended = Uuid.random()
        val pending = HistoryOutboxEvent(
            matchId = Uuid.random(),
            venueId = Uuid.random(),
            roundNumber = 1,
            sequence = 1L,
            transactionFirstSequence = 1L,
            occurredAtEpochMillis = 1L,
            actorPlayerId = null,
            fact = HistoryFact.ReturnedToRoom,
        )
        val state = AuthoritativeStateSnapshot(
            historyRecordingState = HistoryRecordingState(
                nextSequenceByMatchId = mapOf(ended to 3L, pending.matchId to 2L),
                pendingEvents = listOf(pending),
                decisionsByMatchId = mapOf(ended to HistoryRecordingDecision.STOPPED_STORAGE_UNAVAILABLE),
                terminalByMatchId = mapOf(ended to HistoryRecordingTerminal(100L, true, Uuid.random())),
            ),
        )
        val requests = listOf<suspend AuthoritativeStateStore.(() -> Boolean) -> Unit>(
            { acknowledgeSynchronizedHistory(state.historyRecordingState, setOf(ended), emptySet(), it) },
            { acknowledgeSynchronizedHistory(state.historyRecordingState, emptySet(), setOf(ended), it) },
            { acknowledgePrunedHistory(listOf(HistoryPruningConfirmation(ended, 300L, "archived")), it) },
            { acknowledgeHistoryEvents(setOf(pending.matchId to pending.sequence), it) },
        )
        requests.forEach { request ->
            val store = AuthoritativeStateStore()
            store.load(state)
            assertStaleHistoryRequestIgnored(store) { shouldApply -> store.request(shouldApply) }
        }
        val rejected = AuthoritativeStateStore()
        rejected.load(state)
        assertEquals(0, rejected.acknowledgeHistoryEvents(setOf(pending.matchId to pending.sequence)) { false })
    }

    /** 確認儲存端暫停時既有場次留下缺口，恢復後不會重新開始追加。 */
    @Test
    fun `storage pause stops current match without resuming it`() = runTest {
        val store = AuthoritativeStateStore(historyRecordingEnabled = true)
        val game = store.openGame(FakeTableStateFactory.create())

        store.applyHistoryStorageAvailability(false)
        val changed = game.copy(remainingReserveByPlayerId = game.remainingReserveByPlayerId.mapValues { 1_000.milliseconds })
        store.update { state ->
            AuthoritativeStateUpdate(
                state = state.copy(games = state.games + (game.id to changed)),
                result = Unit,
                historyDraftsByVenueId = mapOf(game.id to listOf(HistoryEventDraft(null, HistoryFact.ReturnedToRoom))),
            )
        }
        store.applyHistoryStorageAvailability(true)
        val before = store.snapshot().historyRecordingState
        store.update { state ->
            AuthoritativeStateUpdate(
                state = state.copy(games = state.games + (game.id to changed.copy(automaticControlRevision = 1L))),
                result = Unit,
                historyDraftsByVenueId = mapOf(game.id to listOf(HistoryEventDraft(null, HistoryFact.ReturnedToRoom))),
            )
        }
        val after = store.snapshot().historyRecordingState
        assertEquals(listOf(1L), before.pendingEvents.map { it.sequence })
        assertEquals(listOf(1L), after.pendingEvents.map { it.sequence })
        assertEquals(HistoryRecordingDecision.STOPPED_STORAGE_UNAVAILABLE, after.decisionsByMatchId[game.matchId])
    }
}
