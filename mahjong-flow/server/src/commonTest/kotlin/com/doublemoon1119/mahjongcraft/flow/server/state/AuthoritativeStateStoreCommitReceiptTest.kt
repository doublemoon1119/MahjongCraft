package com.doublemoon1119.mahjongcraft.flow.server.state

import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.CommittedGameFacts
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryRecordingPolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.MatchResult
import com.doublemoon1119.mahjongcraft.flow.common.game.model.MatchResultPlayer
import com.doublemoon1119.mahjongcraft.flow.server.state.result.CommittedFactsListener
import com.doublemoon1119.mahjongcraft.flow.server.state.result.MatchResultFactSink
import com.doublemoon1119.mahjongcraft.flow.server.state.result.openGame
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.CommitReceiptSink
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VenueCommitReceipt
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VenueWriteKind
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VersionedGame
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.collectingCommitReceipts
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證場地對局版本、提交回執，以及提交後通知的失敗處理。 */
class AuthoritativeStateStoreCommitReceiptTest {
    /** 每次對局改變都換新版本，改回原本的內容也一樣；回執的前後版本與讀到的版本一致。 */
    @Test
    fun `every change gets a new version even when the content returns`() = runTest {
        val store = AuthoritativeStateStore()
        val sink = RecordingReceiptSink()
        val original = store.putGame(Game(FakeTableStateFactory.create(), GameFlowConfig()))
        val first = store.getGameVersioned(original.id)

        val changed = withContext(sink) { store.replaceGame(original.id) { it.copy(inactiveRoundStreak = 1) } }
        val second = store.getGameVersioned(original.id)
        withContext(sink) { store.replaceGame(original.id) { it.copy(inactiveRoundStreak = 0) } }
        val third = store.getGameVersioned(original.id)

        assertEquals(3, setOf(first.version, second.version, third.version).size)
        assertEquals(original, first.game)
        assertEquals(changed, second.game)
        assertEquals(original, third.game)
        assertEquals(
            expected = listOf(
                VenueCommitReceipt(original.id, original, changed, first.version, second.version, VenueWriteKind.REGULAR),
                VenueCommitReceipt(original.id, changed, original, second.version, third.version, VenueWriteKind.REGULAR),
            ),
            actual = sink.receipts,
        )
    }

    /** 沒有改變、換成內容相同的副本，或只改其他場地時，這個場地沒有回執，版本也不變。 */
    @Test
    fun `unchanged games keep their version and produce no receipt`() = runTest {
        val store = AuthoritativeStateStore()
        val sink = RecordingReceiptSink()
        val game = store.putGame(Game(FakeTableStateFactory.create(), GameFlowConfig()))
        val before = store.getGameVersioned(game.id)
        val other = Game(FakeTableStateFactory.create(), GameFlowConfig())

        withContext(sink) {
            store.update { state -> AuthoritativeStateUpdate(state, Unit) }
            // 同一筆交易把這個場地換成內容相同的副本，並新增另一個場地，交易本身有改變。
            store.update { state ->
                AuthoritativeStateUpdate(state.copy(games = state.games + (game.id to state.games.getValue(game.id).copy()) + (other.id to other)), Unit)
            }
        }

        assertEquals(before, store.getGameVersioned(game.id))
        assertEquals(listOf(other.id), sink.receipts.map { it.venueId })
        assertNull(sink.receipts.single().before)
    }

    /** 只改歷史資料的寫入不改變對局版本。 */
    @Test
    fun `history only writes keep the version`() = runTest {
        val store = AuthoritativeStateStore(historyRecordingEnabled = true)
        val game = store.openGame(FakeTableStateFactory.create())
        val before = store.getGameVersioned(game.id)

        assertTrue(store.applyHistoryRecordingPolicy(HistoryRecordingPolicy(enabled = false)))

        assertTrue(store.isDirty())
        assertEquals(before, store.getGameVersioned(game.id))
    }

    /** 對局移除時回執的後像為 null；之後同一個場地開下一場，得到另一個新版本。 */
    @Test
    fun `removal and reappearance each get a new version`() = runTest {
        val store = AuthoritativeStateStore()
        val sink = RecordingReceiptSink()
        val game = store.putGame(Game(FakeTableStateFactory.create(), GameFlowConfig()))
        val present = store.getGameVersioned(game.id)

        withContext(sink) { store.update { state -> AuthoritativeStateUpdate(state.copy(games = state.games - game.id), Unit) } }
        val removed = store.getGameVersioned(game.id)
        val next = withContext(sink) { store.putGame(game.copy(matchId = Uuid.random())) }
        val reappeared = store.getGameVersioned(game.id)

        assertNull(removed.game)
        assertEquals(3, setOf(present.version, removed.version, reappeared.version).size)
        assertEquals(VenueCommitReceipt(game.id, game, null, present.version, removed.version, VenueWriteKind.REGULAR), sink.receipts.first())
        assertEquals(VenueCommitReceipt(game.id, null, next, removed.version, reappeared.version, VenueWriteKind.REGULAR), sink.receipts.last())
    }

    /** 重新載入後，之前讀到的版本都不再相等，即使載入的內容相同，或場地一直沒有對局。 */
    @Test
    fun `loading invalidates every earlier version`() = runTest {
        val store = AuthoritativeStateStore()
        val game = store.putGame(Game(FakeTableStateFactory.create(), GameFlowConfig()))
        val absentVenue = Uuid.random()
        val present = store.getGameVersioned(game.id)
        val absent = store.getGameVersioned(absentVenue)

        store.load(store.snapshot())

        val reloaded = store.getGameVersioned(game.id)
        assertEquals(present.game, reloaded.game)
        assertNotEquals(present.version, reloaded.version)
        assertNotEquals(absent.version, store.getGameVersioned(absentVenue).version)
    }

    /** 載入時移除的場地，之後以同一個 ID 再出現對局，版本與載入前、載入後都不相等。 */
    @Test
    fun `a venue removed by loading and reopened gets a new version`() = runTest {
        val store = AuthoritativeStateStore()
        val game = store.putGame(Game(FakeTableStateFactory.create(), GameFlowConfig()))
        val beforeLoad = store.getGameVersioned(game.id)

        store.load(store.snapshot().copy(games = emptyMap()))
        val afterLoad = store.getGameVersioned(game.id)
        store.putGame(game)
        val reopened = store.getGameVersioned(game.id)

        assertNull(afterLoad.game)
        assertEquals(3, setOf(beforeLoad.version, afterLoad.version, reopened.version).size)
    }

    /** 不同的 store 配發的版本不相等，即使兩邊做了相同的寫入，或場地從來沒有對局。 */
    @Test
    fun `versions from different stores never match`() = runTest {
        val game = Game(FakeTableStateFactory.create(), GameFlowConfig())
        val absentVenue = Uuid.random()
        val first = AuthoritativeStateStore()
        val second = AuthoritativeStateStore()
        first.putGame(game)
        second.putGame(game)

        assertNotEquals(first.getGameVersioned(game.id).version, second.getGameVersioned(game.id).version)
        assertNotEquals(first.getGameVersioned(absentVenue).version, second.getGameVersioned(absentVenue).version)
    }

    /** 同一個 store 中，兩個都沒改變過的場地版本不相等，同一個場地讀兩次則相等。 */
    @Test
    fun `versions of different venues never match`() = runTest {
        val store = AuthoritativeStateStore()
        val first = Uuid.random()
        val second = Uuid.random()

        assertNotEquals(store.getGameVersioned(first).version, store.getGameVersioned(second).version)
        assertEquals(store.getGameVersioned(first).version, store.getGameVersioned(first).version)
    }

    /** 每一種提交通知都丟出可隔離的錯誤時，之後的通知照常進行，錯誤依序回報。 */
    @Test
    fun `isolatable callback failures do not skip later callbacks`() = runTest {
        val reporter = RecordingReporter()
        val store = AuthoritativeStateStore(failureReporter = reporter)
        val game = store.putGame(Game(FakeTableStateFactory.create(), GameFlowConfig()))
        val departing = store.putGame(Game(FakeTableStateFactory.create(), GameFlowConfig()))
        val calls = mutableListOf<CommitCallback>()
        store.installRecordingSaveTarget().onPrepare = {
            calls += CommitCallback.SAVE_HAND_OFF
            error("save")
        }
        store.setCommittedFactsListener(
            listener = object : CommittedFactsListener {
                override fun onCommitted(sequence: Long, facts: CommittedGameFacts) {
                    calls += CommitCallback.COMMITTED_FACTS
                    error("committed")
                }

                override fun onReleased(sequence: Long) {
                    calls += CommitCallback.RELEASED
                    error("released")
                }
            },
        )
        store.setMatchResultFactSink(
            sink = object : MatchResultFactSink {
                override fun capture(venueId: Uuid, game: Game): Any? {
                    calls += CommitCallback.MATCH_RESULT_CAPTURE
                    error("capture")
                }

                override fun available() {
                    calls += CommitCallback.MATCH_RESULT_AVAILABLE
                    error("available")
                }
            },
        )
        store.addDepartedMatchListener {
            calls += CommitCallback.DEPARTED_MATCHES
            error("departed")
        }
        val sink = object : CommitReceiptSink() {
            override fun onCommitted(receipt: VenueCommitReceipt) {
                if (receipt.venueId != game.id) return
                calls += CommitCallback.RECEIPT
                error("receipt")
            }
        }
        val result = MatchResult(game.matchId, game.tableState.players.mapIndexed { index, player -> MatchResultPlayer(player.id, false, 25_000, index + 1) })

        withContext(sink) {
            store.update { state ->
                AuthoritativeStateUpdate(
                    state = state.copy(games = state.games - departing.id + (game.id to game.copy(inactiveRoundStreak = 1, isMatchOver = true, matchResult = result))),
                    result = Unit,
                    historyDraftsByVenueId = mapOf(game.id to listOf(HistoryEventDraft(null, HistoryFact.ReturnedToRoom))),
                    afterAdopted = {
                        calls += CommitCallback.AFTER_ADOPTED
                        error("after adopted")
                    },
                    afterReleased = {
                        {
                            calls += CommitCallback.AFTER_RELEASED
                            error("after released")
                        }
                    },
                )
            }
        }

        assertEquals(CommitCallback.entries.toList(), calls)
        assertEquals(CommitCallback.entries.toList(), reporter.callbacks)
        assertEquals(1, store.getGame(game.id)!!.inactiveRoundStreak)
        assertNull(store.oldestPendingMatchResult(game.id)!!.attachment)
    }

    /**
     * 沒有延後容器時，不可隔離的錯誤在所有通知（包括鎖釋放後的通知）都試過之後才丟出：最外層是第一個錯誤，其餘依序附在 suppressed。
     * 交易已提交，回執照樣送出。
     */
    @Test
    fun `fatal callback failures are thrown after every callback without a deferral`() = runTest {
        val store = AuthoritativeStateStore()
        val game = store.putGame(Game(FakeTableStateFactory.create(), GameFlowConfig()))
        val sink = RecordingReceiptSink()
        val adoptedFailure = FatalError("adopted")
        val committedFailure = FatalError("committed")
        val releasedFailure = FatalError("released")
        store.setCommittedFactsListener(
            listener = object : CommittedFactsListener {
                override fun onCommitted(sequence: Long, facts: CommittedGameFacts) = throw committedFailure

                override fun onReleased(sequence: Long) = throw releasedFailure
            },
        )

        val thrown = assertFailsWith<FatalError> {
            withContext(sink) {
                store.update { state ->
                    AuthoritativeStateUpdate(
                        state = state.copy(games = state.games + (game.id to game.copy(inactiveRoundStreak = 1))),
                        result = Unit,
                        historyDraftsByVenueId = mapOf(game.id to listOf(HistoryEventDraft(null, HistoryFact.ReturnedToRoom))),
                        afterAdopted = { throw adoptedFailure },
                    )
                }
            }
        }

        assertSame(adoptedFailure, thrown)
        assertEquals(listOf<Throwable>(committedFailure, releasedFailure), thrown.suppressedExceptions)
        assertEquals(1, sink.receipts.size)
        assertTrue(store.isDirty())
        assertEquals(1, store.getGame(game.id)!!.inactiveRoundStreak)
    }

    /** 有延後容器時，交易照常回傳結果，不可隔離的錯誤留到容器的範圍結束才丟出。 */
    @Test
    fun `fatal callback failures wait for the deferring block`() = runTest {
        val store = AuthoritativeStateStore()
        val game = store.putGame(Game(FakeTableStateFactory.create(), GameFlowConfig()))
        val failure = FatalError("adopted")
        var returned = false

        val thrown = assertFailsWith<FatalError> {
            deferringCommitFailures {
                store.update { state ->
                    AuthoritativeStateUpdate(
                        state = state.copy(games = state.games + (game.id to game.copy(inactiveRoundStreak = 1))),
                        result = Unit,
                        afterAdopted = { throw failure },
                    )
                }
                returned = true
            }
        }

        assertSame(failure, thrown)
        assertTrue(returned)
    }

    /** 交易以外的寫入（例如確認已保存的歷史事件）也依同樣的規則：可隔離的錯誤回報後照常回傳，不可隔離的錯誤在提交後才丟出。 */
    @Test
    fun `writes outside transactions follow the same callback rules`() = runTest {
        val reporter = RecordingReporter()
        val store = AuthoritativeStateStore(historyRecordingEnabled = true, failureReporter = reporter)
        store.openGame(FakeTableStateFactory.create())
        store.openGame(FakeTableStateFactory.create())
        val (first, second) = store.snapshot().historyRecordingState.pendingEvents
        val target = store.installRecordingSaveTarget()
        target.onPrepare = { error("save") }

        assertEquals(1, store.acknowledgeHistoryEvents(setOf(first.matchId to first.sequence)))
        assertEquals(listOf(CommitCallback.SAVE_HAND_OFF), reporter.callbacks)

        val failure = FatalError("save")
        target.onPrepare = { throw failure }
        val thrown = assertFailsWith<FatalError> { store.acknowledgeHistoryEvents(setOf(second.matchId to second.sequence)) }

        assertSame(failure, thrown)
        assertEquals(listOf(second), store.snapshot().historyRecordingState.pendingEvents, "A fatal save preparation failure adopts nothing")
    }

    /** 多個場地的交易中，第一個場地的回執與事實通知失敗時，其他場地照常收到，鎖釋放的通知只有一次。 */
    @Test
    fun `a failure for one venue does not skip the other venues`() = runTest {
        val reporter = RecordingReporter()
        val store = AuthoritativeStateStore(failureReporter = reporter)
        val first = store.putGame(Game(FakeTableStateFactory.create(), GameFlowConfig()))
        val second = store.putGame(Game(FakeTableStateFactory.create(), GameFlowConfig()))
        val receipts = mutableListOf<Uuid>()
        val committed = mutableListOf<Uuid>()
        var released = 0
        store.setCommittedFactsListener(
            listener = object : CommittedFactsListener {
                override fun onCommitted(sequence: Long, facts: CommittedGameFacts) {
                    committed += facts.venueId
                    if (committed.size == 1) error("first committed")
                }

                override fun onReleased(sequence: Long) {
                    released++
                }
            },
        )
        val sink = object : CommitReceiptSink() {
            override fun onCommitted(receipt: VenueCommitReceipt) {
                receipts += receipt.venueId
                if (receipts.size == 1) error("first receipt")
            }
        }

        withContext(sink) {
            store.update { state ->
                AuthoritativeStateUpdate(
                    state = state.copy(
                        games = state.games +
                            (first.id to first.copy(inactiveRoundStreak = 1)) +
                            (second.id to second.copy(inactiveRoundStreak = 1)),
                    ),
                    result = Unit,
                    historyDraftsByVenueId = mapOf(
                        first.id to listOf(HistoryEventDraft(null, HistoryFact.ReturnedToRoom)),
                        second.id to listOf(HistoryEventDraft(null, HistoryFact.ReturnedToRoom)),
                    ),
                )
            }
        }

        assertEquals(setOf(first.id, second.id), receipts.toSet())
        assertEquals(listOf(first.id, second.id), committed)
        assertEquals(1, released)
        assertEquals(listOf(CommitCallback.RECEIPT, CommitCallback.COMMITTED_FACTS), reporter.callbacks)
    }

    /** 回報器自己丟出不可隔離的錯誤時，依發生順序保留，之後的通知照常進行。 */
    @Test
    fun `a fatal reporter failure keeps its place and later callbacks still run`() = runTest {
        val reporterFailure = FatalError("reporter")
        val reporter = object : AuthoritativeStateFailureReporter {
            override fun onHistoryRecordingFailed(matchId: Uuid, failure: Throwable) = Unit

            override fun onHistoryTableChangeUnavailable(matchId: Uuid, failure: Throwable) = Unit

            override fun onCommitCallbackFailed(callback: CommitCallback, failure: Throwable) = throw reporterFailure
        }
        val store = AuthoritativeStateStore(failureReporter = reporter)
        val game = store.putGame(Game(FakeTableStateFactory.create(), GameFlowConfig()))
        val committedFailure = FatalError("committed")
        var released = false
        store.setCommittedFactsListener(
            listener = object : CommittedFactsListener {
                override fun onCommitted(sequence: Long, facts: CommittedGameFacts) = throw committedFailure

                override fun onReleased(sequence: Long) {
                    released = true
                }
            },
        )

        val thrown = assertFailsWith<FatalError> {
            store.update { state ->
                AuthoritativeStateUpdate(
                    state = state.copy(games = state.games + (game.id to game.copy(inactiveRoundStreak = 1))),
                    result = Unit,
                    historyDraftsByVenueId = mapOf(game.id to listOf(HistoryEventDraft(null, HistoryFact.ReturnedToRoom))),
                    afterAdopted = { error("after adopted") },
                )
            }
        }

        assertSame(reporterFailure, thrown)
        assertEquals(listOf<Throwable>(committedFailure), thrown.suppressedExceptions)
        assertTrue(released)
    }

    /**
     * 通知期間呼叫端被取消，而其他通知丟出不可隔離的錯誤時，取消優先往外傳，錯誤附在取消上；之後的通知仍然都試過。
     */
    @Test
    fun `a caller cancelled during the callbacks gets the cancellation with the failures attached`() = runTest {
        val store = AuthoritativeStateStore()
        val game = store.putGame(Game(FakeTableStateFactory.create(), GameFlowConfig()))
        val sink = RecordingReceiptSink()
        val committedFailure = FatalError("committed")
        val releasedFailure = FatalError("released")
        val cause = CancellationException("caller")
        var committed = false
        store.setCommittedFactsListener(
            listener = object : CommittedFactsListener {
                override fun onCommitted(sequence: Long, facts: CommittedGameFacts) {
                    committed = true
                    throw committedFailure
                }

                override fun onReleased(sequence: Long) = throw releasedFailure
            },
        )
        lateinit var writer: Job
        var thrown: Throwable? = null
        // 接收者放在 launch 的情境中，直接捕捉 update 丟出的例外，不經過其他會在取消後換掉例外的邊界。
        writer = launch(sink) {
            try {
                store.update { state ->
                    AuthoritativeStateUpdate(
                        state = state.copy(games = state.games + (game.id to game.copy(inactiveRoundStreak = 1))),
                        result = Unit,
                        historyDraftsByVenueId = mapOf(game.id to listOf(HistoryEventDraft(null, HistoryFact.ReturnedToRoom))),
                        afterAdopted = { writer.cancel(cause) },
                    )
                }
            } catch (failure: Throwable) {
                thrown = failure
                throw failure
            }
        }
        writer.join()

        assertSame(cause, thrown)
        assertEquals(listOf<Throwable>(committedFailure, releasedFailure), cause.suppressedExceptions)
        assertEquals(1, sink.receipts.size)
        assertTrue(committed)
        assertEquals(1, store.getGame(game.id)!!.inactiveRoundStreak)
    }

    /** 交易在呼叫端被取消後丟出一般錯誤時，取消優先往外傳，錯誤附在取消上，狀態沒有改變。 */
    @Test
    fun `a caller cancelled before the transaction fails gets the cancellation with the failure attached`() = runTest {
        val store = AuthoritativeStateStore()
        val game = store.putGame(Game(FakeTableStateFactory.create(), GameFlowConfig()))
        val failure = IllegalStateException("transaction")
        val cause = CancellationException("caller")
        lateinit var writer: Job
        var thrown: Throwable? = null
        writer = launch {
            try {
                store.update<Unit> {
                    writer.cancel(cause)
                    throw failure
                }
            } catch (caught: Throwable) {
                thrown = caught
                throw caught
            }
        }
        writer.join()

        assertSame(cause, thrown)
        assertEquals(listOf<Throwable>(failure), cause.suppressedExceptions)
        assertEquals(game, store.getGame(game.id))
    }

    /**
     * 外層有延後容器時，提交後呼叫端被取消、通知記下不可隔離的錯誤、收尾又丟出一般錯誤，呼叫端仍拿到取消，兩個錯誤依序附在取消上。
     */
    @Test
    fun `an outer deferral keeps the cancellation ahead of a cleanup failure`() = runTest {
        val store = AuthoritativeStateStore()
        val game = store.putGame(Game(FakeTableStateFactory.create(), GameFlowConfig()))
        val adoptedFailure = FatalError("adopted")
        val cleanupFailure = IllegalStateException("cleanup")
        val cause = CancellationException("caller")
        lateinit var writer: Job
        var thrown: Throwable? = null
        writer = launch {
            try {
                deferringCommitFailures {
                    store.update { state ->
                        AuthoritativeStateUpdate(
                            state = state.copy(games = state.games + (game.id to game.copy(inactiveRoundStreak = 1))),
                            result = Unit,
                            afterAdopted = {
                                writer.cancel(cause)
                                throw adoptedFailure
                            },
                        )
                    }
                    throw cleanupFailure
                }
            } catch (caught: Throwable) {
                thrown = caught
                throw caught
            }
        }
        writer.join()

        assertSame(cause, thrown)
        val (attachedAdopted, attachedCleanup) = cause.suppressedExceptions.also { assertEquals(2, it.size) }
        assertSame(adoptedFailure, attachedAdopted)
        // 收尾的錯誤經過協程邊界，JVM 上可能換成還原堆疊後的副本，只比對型別與訊息。
        assertEquals(cleanupFailure.message, assertIs<IllegalStateException>(attachedCleanup).message)
        assertEquals(1, store.getGame(game.id)!!.inactiveRoundStreak)
    }

    /** 巢狀收集時內層先收到、外層照樣收到；收集結束後提交的交易只交給外層，後像就是交易後的對局與版本。 */
    @Test
    fun `nested collection forwards receipts and stops after the block`() = runTest {
        val store = AuthoritativeStateStore()
        val outer = RecordingReceiptSink()
        val game = store.putGame(Game(FakeTableStateFactory.create(), GameFlowConfig()))
        val order = mutableListOf<String>()
        val inner = mutableListOf<VenueCommitReceipt>()

        withContext(outer) {
            collectingCommitReceipts(onReceipt = { order += "middle" }) {
                collectingCommitReceipts(
                    onReceipt = { receipt ->
                        order += "inner"
                        inner += receipt
                    },
                ) {
                    store.replaceGame(game.id) { it.copy(inactiveRoundStreak = 1) }
                }
            }
            store.replaceGame(game.id) { it.copy(inactiveRoundStreak = 2) }
        }

        assertEquals(listOf("inner", "middle"), order)
        assertEquals(2, outer.receipts.size)
        assertEquals(outer.receipts.first(), inner.single())
        assertEquals(VersionedGame(inner.single().after, inner.single().afterVersion), inner.single().afterImage)
        assertEquals(store.getGameVersioned(game.id), outer.receipts.last().afterImage)
    }

    /** 收集者丟出時外層照樣收到回執。 */
    @Test
    fun `a failing collector still forwards to the outer sink`() = runTest {
        val store = AuthoritativeStateStore()
        val outer = RecordingReceiptSink()
        val game = store.putGame(Game(FakeTableStateFactory.create(), GameFlowConfig()))

        withContext(outer) {
            collectingCommitReceipts(onReceipt = { throw IllegalStateException("collector") }) {
                store.replaceGame(game.id) { it.copy(inactiveRoundStreak = 1) }
            }
        }

        assertEquals(1, outer.receipts.size)
    }

    /**
     * 寫入一場對局。
     *
     * @param game 要寫入的對局。
     * @return 寫入後權威狀態中的對局。
     */
    private suspend fun AuthoritativeStateStore.putGame(game: Game): Game {
        update { state -> AuthoritativeStateUpdate(state.copy(games = state.games + (game.id to game)), Unit) }
        return checkNotNull(getGame(game.id))
    }

    /**
     * 以 [change] 改寫一場對局。
     *
     * @param venueId 場地。
     * @param change 由目前的對局產生新的對局。
     * @return 寫入後權威狀態中的對局。
     */
    private suspend fun AuthoritativeStateStore.replaceGame(venueId: Uuid, change: (Game) -> Game): Game {
        update { state -> AuthoritativeStateUpdate(state.copy(games = state.games + (venueId to change(state.games.getValue(venueId)))), Unit) }
        return checkNotNull(getGame(venueId))
    }

    /**
     * 記下收到的回執。
     *
     * @property receipts 依收到順序排列的回執。
     */
    private class RecordingReceiptSink : CommitReceiptSink() {
        val receipts = mutableListOf<VenueCommitReceipt>()

        override fun onCommitted(receipt: VenueCommitReceipt) {
            receipts += receipt
        }
    }

    /**
     * 記下回報失敗的通知。
     *
     * @property callbacks 依回報順序排列的通知。
     */
    private class RecordingReporter : AuthoritativeStateFailureReporter {
        val callbacks = mutableListOf<CommitCallback>()

        override fun onHistoryRecordingFailed(matchId: Uuid, failure: Throwable) = Unit

        override fun onHistoryTableChangeUnavailable(matchId: Uuid, failure: Throwable) = Unit

        override fun onCommitCallbackFailed(callback: CommitCallback, failure: Throwable) {
            callbacks += callback
        }
    }

    /**
     * 不可隔離的測試錯誤。
     *
     * @param message 用來辨認是哪一個通知丟出的。
     */
    private class FatalError(message: String) : Error(message)
}
