package com.doublemoon1119.mahjongcraft.flow.server.state

import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.CommittedGameFacts
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.MatchResult
import com.doublemoon1119.mahjongcraft.flow.common.game.model.MatchResultPlayer
import com.doublemoon1119.mahjongcraft.flow.server.state.result.CommittedFactsListener
import com.doublemoon1119.mahjongcraft.flow.server.state.result.MatchResultFact
import com.doublemoon1119.mahjongcraft.flow.server.state.result.MatchResultFactSink
import com.doublemoon1119.mahjongcraft.flow.server.state.result.MatchResultInbox
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證終局事實收件匣、到場序號與交易鎖釋放後的動作。 */
class AuthoritativeStateStoreMatchResultFactTest {
    /** 終局寫入登記一筆事實，帶序號、載入代數、到場序號、結果與擷取的資料；擷取時對局還沒採用。 */
    @Test
    fun `a final write registers one fact`() = runTest {
        val store = AuthoritativeStateStore()
        val sink = RecordingSink(store)
        store.setMatchResultFactSink(sink)
        val game = store.putGame(newGame())

        val ended = store.replaceGame(game.id) { it.withResult() }

        val fact = store.oldestPendingMatchResult(game.id)!!
        assertEquals(1L, fact.sequence)
        assertEquals(store.published.value.loadGeneration, fact.loadGeneration)
        assertEquals(game.id, fact.venueId)
        assertEquals(store.published.value.arrivalSequences.getValue(game.id), fact.arrivalSequence)
        assertEquals(ended.matchResult, fact.result)
        assertEquals("capture-${game.matchId}", fact.attachment)
        assertEquals(listOf<MatchResult?>(null), sink.adoptedResultAtCapture)
        assertEquals(1, sink.available)
        assertEquals(1L, store.matchResultWatermark())
        assertEquals(listOf(fact), store.pendingMatchResultFacts(16))
    }

    /** 同一場結束之後的其他寫入、回房移除對局、由沒有結果的新場取代，都不再登記。 */
    @Test
    fun `later writes of an ended match register nothing`() = runTest {
        val store = AuthoritativeStateStore()
        val sink = RecordingSink(store)
        store.setMatchResultFactSink(sink)
        val game = store.putGame(newGame())
        store.replaceGame(game.id) { it.withResult() }

        store.replaceGame(game.id) { it.copy(inactiveRoundStreak = 1) }
        store.replaceGame(game.id) { newGame(venue = it) }
        store.removeGame(game.id)

        assertEquals(1L, store.matchResultWatermark())
        assertEquals(1, sink.available)
    }

    /** 對局以新的場次出現時已經有結果，也登記一筆。 */
    @Test
    fun `a match that appears already ended registers a fact`() = runTest {
        val store = AuthoritativeStateStore()
        store.setMatchResultFactSink(RecordingSink(store))
        val first = store.putGame(newGame())

        val replacement = newGame(venue = first).withResult()
        store.putGame(replacement)

        assertEquals(replacement.matchId, store.oldestPendingMatchResult(first.id)?.result?.matchId)
    }

    /** 沒有設定接收者，或設定的是 [MatchResultFactSink.NONE] 時不登記。 */
    @Test
    fun `nothing is registered without a sink`() = runTest {
        val store = AuthoritativeStateStore()
        val first = store.putGame(newGame())
        store.replaceGame(first.id) { it.withResult() }
        store.setMatchResultFactSink(MatchResultFactSink.NONE)
        val second = store.putGame(newGame())
        store.replaceGame(second.id) { it.withResult() }

        assertEquals(0L, store.matchResultWatermark())
        assertTrue(store.pendingMatchResultFacts(16).isEmpty())
    }

    /** 擷取或喚醒丟錯時，事實仍在收件匣、狀態照常提交、其他通知照常進行，錯誤交給回報器。 */
    @Test
    fun `capture and wake failures keep the fact`() = runTest {
        val reporter = RecordingReporter()
        val store = AuthoritativeStateStore(failureReporter = reporter)
        store.setMatchResultFactSink(
            sink = object : MatchResultFactSink {
                override fun capture(venueId: Uuid, game: Game): Any? = error("capture")

                override fun available() = error("available")
            },
        )
        var dirtyNotified = false
        store.installRecordingSaveTarget { dirtyNotified = true }
        val game = store.putGame(newGame())
        dirtyNotified = false

        store.replaceGame(game.id) { it.withResult() }

        val fact = store.oldestPendingMatchResult(game.id)!!
        assertNull(fact.attachment)
        assertTrue(store.getGame(game.id)!!.matchResult != null)
        assertTrue(dirtyNotified)
        assertEquals(listOf(CommitCallback.MATCH_RESULT_CAPTURE, CommitCallback.MATCH_RESULT_AVAILABLE), reporter.callbacks)
    }

    /** 新狀態沒有被採用（交易在採用之前丟錯）時不登記，也不喚醒。 */
    @Test
    fun `a rejected write registers nothing`() = runTest {
        val store = AuthoritativeStateStore()
        val sink = RecordingSink(store)
        store.setMatchResultFactSink(sink)
        val game = store.putGame(newGame())

        runCatching {
            store.update { state ->
                // 開局世代不符規則，提交前被拒。
                val ended = state.games.getValue(game.id).withResult().copy(openingGeneration = 5)
                AuthoritativeStateUpdate(state.copy(games = state.games + (game.id to ended)), Unit)
            }
        }

        assertEquals(0L, store.matchResultWatermark())
        assertEquals(0, sink.available)
    }

    /** 同一場地：只取最前面的一筆；確認只移除序號相同的那一筆，確認較晚的一筆不影響較早的一筆。 */
    @Test
    fun `one venue serves its oldest fact and acknowledges exactly`() = runTest {
        val store = AuthoritativeStateStore()
        store.setMatchResultFactSink(RecordingSink(store))
        val first = store.putGame(newGame())
        store.replaceGame(first.id) { it.withResult() }
        val second = store.putGame(newGame(venue = first))
        store.replaceGame(second.id) { it.withResult() }
        val (older, newer) = listOf(1L, 2L)

        assertEquals(listOf(older), store.pendingMatchResultFacts(16).map { it.sequence })
        assertTrue(store.hasPendingMatchResult(first.id, first.matchId))
        assertTrue(store.hasPendingMatchResult(first.id, second.matchId))

        assertTrue(store.acknowledgeMatchResult(newer))
        assertFalse(store.acknowledgeMatchResult(newer))
        assertEquals(older, store.oldestPendingMatchResult(first.id)?.sequence)
        assertFalse(store.hasPendingMatchResult(first.id, second.matchId))

        assertTrue(store.acknowledgeMatchResult(older))
        assertNull(store.oldestPendingMatchResult(first.id))
        assertEquals(newer, store.matchResultWatermark())
    }

    /**
     * 跨場地輪流：
     * - 前 16 個場地的事實一直沒有確認時，下一次取用仍取到第 17 個場地；每個場地最舊的事實不受取用上限影響。
     * - 取到的場地排到最後；確認後離開，不影響其他場地的順序；新加入的場地排在最後。
     */
    @Test
    fun `facts rotate across venues`() = runTest {
        val store = AuthoritativeStateStore()
        store.setMatchResultFactSink(RecordingSink(store))
        val games = List(17) { store.putGame(newGame()) }
        games.forEach { game -> store.replaceGame(game.id) { it.withResult() } }
        val last = games.last()

        val firstPass = store.pendingMatchResultFacts(16)
        val secondPass = store.pendingMatchResultFacts(16)

        assertEquals(games.take(16).map { it.id }, firstPass.map { it.venueId })
        assertEquals(last.id, secondPass.first().venueId)
        assertTrue(store.acknowledgeMatchResult(secondPass.first().sequence))
        assertNull(store.oldestPendingMatchResult(last.id))
        assertEquals(games.first().id, store.oldestPendingMatchResult(games.first().id)?.venueId)

        // secondPass 取到最後一個場地與第 1–15 個場地，第 16 個排在最前面。
        assertEquals(games.take(15).map { it.id }, secondPass.drop(1).map { it.venueId })
        assertTrue(store.acknowledgeMatchResult(store.oldestPendingMatchResult(games.first().id)!!.sequence))
        val added = store.putGame(newGame())
        store.replaceGame(added.id) { it.withResult() }
        assertEquals(listOf(games[15].id, games[1].id, games[2].id), store.pendingMatchResultFacts(3).map { it.venueId })
        assertEquals((3..14).map { games[it].id } + added.id, store.pendingMatchResultFacts(16).take(13).map { it.venueId })
    }

    /** 剛取過的場地確認後馬上又有事實，排在其他等待中的場地之後，不會一直搶在前面。 */
    @Test
    fun `a venue that rejoins waits behind pending venues`() = runTest {
        val store = AuthoritativeStateStore()
        store.setMatchResultFactSink(RecordingSink(store))
        val waiting = store.putGame(newGame())
        var busy = store.putGame(newGame())
        store.replaceGame(waiting.id) { it.withResult() }
        store.replaceGame(busy.id) { it.withResult() }
        assertEquals(waiting.id, store.pendingMatchResultFacts(1).single().venueId)

        repeat(3) {
            assertEquals(busy.id, store.pendingMatchResultFacts(1).single().venueId)
            assertTrue(store.acknowledgeMatchResult(store.oldestPendingMatchResult(busy.id)!!.sequence))
            busy = store.putGame(newGame(venue = busy))
            store.replaceGame(busy.id) { it.withResult() }
            assertEquals(waiting.id, store.pendingMatchResultFacts(1).single().venueId)
        }
    }

    /** 同一場的結果被清掉又寫回時不再登記；沒有接收者時已經有過結果的場次、讀檔讀到的已結束場次也一樣。 */
    @Test
    fun `a match registers at most one fact`() = runTest {
        val store = AuthoritativeStateStore()
        val earlier = store.putGame(newGame())
        store.replaceGame(earlier.id) { it.withResult() }
        store.setMatchResultFactSink(RecordingSink(store))
        val game = store.putGame(newGame())
        val ended = store.replaceGame(game.id) { it.withResult() }
        assertTrue(store.acknowledgeMatchResult(1L))

        store.replaceGame(game.id) { it.copy(matchResult = null) }
        store.replaceGame(game.id) { it.copy(matchResult = ended.matchResult) }
        val earlierResult = store.getGame(earlier.id)!!.matchResult
        store.replaceGame(earlier.id) { it.copy(matchResult = null) }
        store.replaceGame(earlier.id) { it.copy(matchResult = earlierResult) }
        assertEquals(1L, store.matchResultWatermark())

        store.load(store.snapshot())
        store.replaceGame(game.id) { it.copy(matchResult = null) }
        store.replaceGame(game.id) { it.copy(matchResult = ended.matchResult) }

        assertEquals(1L, store.matchResultWatermark())
        assertTrue(store.pendingMatchResultFacts(16).isEmpty())
    }

    /** 較早一場的事實與水位在 afterAdopted 時已可見；之後的寫入發布較晚一場時，較早的事實仍在，到場序號與各自的發布樣本一致。 */
    @Test
    fun `an earlier fact is visible before the next match is published`() = runTest {
        val store = AuthoritativeStateStore()
        store.setMatchResultFactSink(RecordingSink(store))
        val first = store.putGame(newGame())
        var visibleAtAdoption: MatchResultFact? = null
        var watermarkAtAdoption = 0L

        store.update { state ->
            AuthoritativeStateUpdate(
                state = state.copy(games = state.games + (first.id to state.games.getValue(first.id).withResult())),
                result = Unit,
                afterAdopted = {
                    visibleAtAdoption = store.oldestPendingMatchResult(first.id)
                    watermarkAtAdoption = store.matchResultWatermark()
                },
            )
        }
        val firstArrival = store.published.value.arrivalSequences.getValue(first.id)
        val second = store.putGame(newGame(venue = first))
        val published = store.published.value
        store.replaceGame(second.id) { it.withResult() }

        assertEquals(1L, visibleAtAdoption?.sequence)
        assertEquals(1L, watermarkAtAdoption)
        assertEquals(second.matchId, published.snapshot.games.getValue(first.id).matchId)
        assertEquals(1L, store.oldestPendingMatchResult(first.id)?.sequence)
        assertEquals(firstArrival, store.oldestPendingMatchResult(first.id)?.arrivalSequence)
        assertTrue(store.acknowledgeMatchResult(1L))
        assertEquals(published.arrivalSequences.getValue(first.id), store.oldestPendingMatchResult(first.id)?.arrivalSequence)
    }

    /**
     * 一個寫入者依序號登記，其他執行緒同時取用並確認偶數場地的事實：確認的只有那幾筆，奇數場地的事實全部還在且依序排列，
     * 水位是最大序號。
     */
    @Test
    fun `concurrent acknowledgements keep other facts`() = runTest {
        val inbox = MatchResultInbox()
        val venues = List(4) { Uuid.random() }
        val acknowledgedVenues = setOf(venues[0], venues[2])
        val total = 2_000L
        val venueOf = { sequence: Long -> venues[(sequence % venues.size).toInt()] }
        withContext(Dispatchers.Default) {
            launch { (1L..total).forEach { sequence -> inbox.append(listOf(fact(sequence, venueOf(sequence)))) } }
            repeat(4) {
                launch {
                    while (inbox.watermark() < total || acknowledgedVenues.any { inbox.oldest(it) != null }) {
                        inbox.pending(4).filter { it.venueId in acknowledgedVenues }.forEach { inbox.acknowledge(it.sequence) }
                        yield()
                    }
                }
            }
        }

        assertEquals(total, inbox.watermark())
        venues.forEach { venueId ->
            val remaining = generateSequence(inbox.oldest(venueId)) { previous ->
                inbox.acknowledge(previous.sequence)
                inbox.oldest(venueId)
            }.map { it.sequence }.toList()
            val expected = if (venueId in acknowledgedVenues) emptyList() else (1L..total).filter { venueOf(it) == venueId }
            assertEquals(expected, remaining)
        }
    }

    /** 同一場地較晚一場的寫入者持有交易鎖時，較早一場的事實被確認；較晚一場的事實、到場序號與水位仍正確登記。 */
    @Test
    fun `acknowledging while the next writer holds the lock keeps its fact`() = runTest {
        val store = AuthoritativeStateStore()
        store.setMatchResultFactSink(RecordingSink(store))
        val first = store.putGame(newGame())
        store.replaceGame(first.id) { it.withResult() }
        val gate = CompletableDeferred<Unit>()
        val holding = CompletableDeferred<Unit>()

        val writer = launch {
            store.update { state ->
                holding.complete(Unit)
                gate.await()
                AuthoritativeStateUpdate(state.copy(games = state.games + (first.id to newGame(venue = first).withResult())), Unit)
            }
        }
        holding.await()
        assertEquals(first.matchId, store.published.value.snapshot.games.getValue(first.id).matchId)
        assertTrue(store.acknowledgeMatchResult(1L))
        gate.complete(Unit)
        writer.join()

        assertEquals(2L, store.matchResultWatermark())
        assertEquals(2L, store.oldestPendingMatchResult(first.id)?.sequence)
        assertEquals(store.published.value.arrivalSequences.getValue(first.id), store.oldestPendingMatchResult(first.id)?.arrivalSequence)
    }

    /** 取得鎖釋放後動作時丟錯：回報後，釋放通知與喚醒照常依序執行。 */
    @Test
    fun `a failing after released preparation keeps the wake`() = runTest {
        val events = mutableListOf<String>()
        val store = AuthoritativeStateStore(
            failureReporter = object : AuthoritativeStateFailureReporter {
                override fun onHistoryRecordingFailed(matchId: Uuid, failure: Throwable) = Unit

                override fun onHistoryTableChangeUnavailable(matchId: Uuid, failure: Throwable) = Unit

                override fun onCommitCallbackFailed(callback: CommitCallback, failure: Throwable) {
                    events += "failed $callback"
                }
            },
        )
        store.setMatchResultFactSink(
            sink = object : MatchResultFactSink {
                override fun capture(venueId: Uuid, game: Game): Any? = null

                override fun available() {
                    events += "available"
                }
            },
        )
        store.setCommittedFactsListener(
            listener = object : CommittedFactsListener {
                override fun onCommitted(sequence: Long, facts: CommittedGameFacts) = Unit

                override fun onReleased(sequence: Long) {
                    events += "released"
                }
            },
        )
        val game = store.putGame(newGame())

        store.update { state ->
            AuthoritativeStateUpdate(
                state = state.copy(games = state.games + (game.id to state.games.getValue(game.id).withResult())),
                result = Unit,
                historyDraftsByVenueId = mapOf(game.id to listOf(HistoryEventDraft(null, HistoryFact.ReturnedToRoom))),
                afterReleased = { error("prepare") },
            )
        }

        assertEquals(listOf("failed ${CommitCallback.AFTER_RELEASED}", "released", "available"), events)
    }

    /** 到場序號：同一場地較晚到場的一場較大；同一場的其他寫入不變；載入依場地順序重新指定。 */
    @Test
    fun `arrival sequences follow matches`() = runTest {
        val store = AuthoritativeStateStore()
        val first = store.putGame(newGame())
        val other = store.putGame(newGame())
        val firstArrival = store.published.value.arrivalSequences.getValue(first.id)

        store.replaceGame(first.id) { it.copy(inactiveRoundStreak = 1) }
        assertEquals(firstArrival, store.published.value.arrivalSequences.getValue(first.id))

        store.putGame(newGame(venue = first))
        val secondArrival = store.published.value.arrivalSequences.getValue(first.id)
        assertTrue(secondArrival > firstArrival)

        store.removeGame(other.id)
        assertEquals(setOf(first.id), store.published.value.arrivalSequences.keys)

        val third = store.putGame(newGame())
        val loaded = store.snapshot()
        store.load(loaded)
        val reloaded = store.published.value.arrivalSequences
        assertTrue(reloaded.getValue(first.id) > secondArrival)
        assertTrue(reloaded.getValue(third.id) > reloaded.getValue(first.id))
        assertEquals(loaded.games.keys, reloaded.keys)
    }

    /** 載入清空收件匣、不登記讀到的已結束對局，序號與水位不重設。 */
    @Test
    fun `load clears the inbox`() = runTest {
        val store = AuthoritativeStateStore()
        val sink = RecordingSink(store)
        store.setMatchResultFactSink(sink)
        val game = store.putGame(newGame())
        store.replaceGame(game.id) { it.withResult() }

        store.load(store.snapshot())

        assertTrue(store.pendingMatchResultFacts(16).isEmpty())
        assertEquals(1L, store.matchResultWatermark())
        assertEquals(1, sink.available)

        val next = store.putGame(newGame())
        store.replaceGame(next.id) { it.withResult() }
        assertEquals(2L, store.oldestPendingMatchResult(next.id)?.sequence)
        assertEquals(store.published.value.loadGeneration, store.oldestPendingMatchResult(next.id)?.loadGeneration)
    }

    /** 鎖釋放後的動作在鎖釋放之後執行：動作中不等待的寫入取得鎖成功；狀態沒有改變時不執行。 */
    @Test
    fun `after released runs once the lock is free`() = runTest {
        val store = AuthoritativeStateStore()
        val game = store.putGame(newGame())
        var lockAvailable: Boolean? = null
        var unchangedRan = false

        store.update { state ->
            AuthoritativeStateUpdate(
                state = state.copy(games = state.games + (game.id to state.games.getValue(game.id).copy(inactiveRoundStreak = 1))),
                result = Unit,
                afterReleased = { { lockAvailable = tryWriteWithoutWaiting(store) } },
            )
        }
        store.update { state ->
            AuthoritativeStateUpdate(
                state = state,
                result = Unit,
                afterReleased = {
                    unchangedRan = true
                    null
                },
            )
        }

        assertEquals(true, lockAvailable)
        assertFalse(unchangedRan)
    }

    /** 呼叫端在交易中被取消時，鎖釋放後的動作與喚醒仍執行；動作丟錯時回報後照常完成。 */
    @Test
    fun `after released survives cancellation and failures`() = runTest {
        val reporter = RecordingReporter()
        val store = AuthoritativeStateStore(failureReporter = reporter)
        val sink = RecordingSink(store)
        store.setMatchResultFactSink(sink)
        val game = store.putGame(newGame())
        var ran = false

        val writer = launch {
            store.update { state ->
                coroutineContext.job.cancel()
                AuthoritativeStateUpdate(
                    state = state.copy(games = state.games + (game.id to state.games.getValue(game.id).withResult())),
                    result = Unit,
                    afterReleased = {
                        {
                            ran = true
                            error("after released")
                        }
                    },
                )
            }
        }
        writer.join()

        assertTrue(writer.isCancelled)
        assertTrue(ran)
        assertEquals(1, sink.available)
        assertEquals(listOf(CommitCallback.AFTER_RELEASED), reporter.callbacks)
        assertTrue(store.getGame(game.id)!!.matchResult != null)
    }

    /**
     * 不等待鎖寫入一次（不改變狀態）。在呼叫端的協程中立即執行到第一次掛起，鎖被占用時立即失敗。
     *
     * @param store 權威儲存區。
     * @return 取得鎖時為 true。
     */
    private fun TestScope.tryWriteWithoutWaiting(store: AuthoritativeStateStore): Boolean {
        var acquired = false
        launch(start = CoroutineStart.UNDISPATCHED) {
            acquired = runCatching { store.update(waitForLock = false) { state -> AuthoritativeStateUpdate(state, Unit) } }.isSuccess
        }
        return acquired
    }

    /**
     * 建立一筆測試用的事實。
     *
     * @param sequence 序號。
     * @param venueId 場地。
     * @return 事實。
     */
    private fun fact(sequence: Long, venueId: Uuid): MatchResultFact = MatchResultFact(
        sequence = sequence,
        loadGeneration = 0L,
        venueId = venueId,
        arrivalSequence = sequence,
        result = MatchResult(matchId = Uuid.random(), players = emptyList()),
        attachment = null,
    )

    /**
     * 建立一場新的對局。
     *
     * @param venue 沿用這個對局的場地與桌況。null 時建立新的場地。
     * @return 新場次的對局，開局世代為 0。
     */
    private fun newGame(venue: Game? = null): Game = Game(venue?.tableState ?: FakeTableStateFactory.create(), GameFlowConfig())

    /** @return 寫上終局結果的對局。 */
    private fun Game.withResult(): Game = copy(
        isMatchOver = true,
        matchResult = MatchResult(
            matchId = matchId,
            players = tableState.players.mapIndexed { index, player -> MatchResultPlayer(player.id, isAi = false, finalScore = 25_000, rank = index + 1) },
        ),
    )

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
     * 移除一場對局。
     *
     * @param venueId 場地。
     */
    private suspend fun AuthoritativeStateStore.removeGame(venueId: Uuid) {
        update { state -> AuthoritativeStateUpdate(state.copy(games = state.games - venueId), Unit) }
    }

    /**
     * 記下擷取與喚醒。
     *
     * @property store 擷取時讀取發布狀態的儲存區。
     * @property adoptedResultAtCapture 每次擷取時發布狀態中這個場地的終局結果，用來確認擷取在採用之前。
     * @property available 喚醒次數。
     */
    private class RecordingSink(private val store: AuthoritativeStateStore) : MatchResultFactSink {
        val adoptedResultAtCapture = mutableListOf<MatchResult?>()
        var available = 0

        override fun capture(venueId: Uuid, game: Game): Any {
            adoptedResultAtCapture += store.published.value.snapshot.games[venueId]?.matchResult
            return "capture-${game.matchId}"
        }

        override fun available() {
            available++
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
}
