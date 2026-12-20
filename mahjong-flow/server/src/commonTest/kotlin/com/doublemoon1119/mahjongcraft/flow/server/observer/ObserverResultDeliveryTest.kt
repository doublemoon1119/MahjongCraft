package com.doublemoon1119.mahjongcraft.flow.server.observer

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.MatchResult
import com.doublemoon1119.mahjongcraft.flow.common.game.model.MatchResultPlayer
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoundResult
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoundResultKind
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ScoreRankingPlayer
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ScoreRankingPresentation
import com.doublemoon1119.mahjongcraft.flow.common.observer.model.ObserverResultSendOutcome
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverConnection
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverResultSender
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverVenueSource
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.result.MatchResultFact
import com.doublemoon1119.mahjongcraft.flow.server.state.result.MatchResultFactSink
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證局結算與終局依序、只送給有資格的收件者，並在暫停、換場、中止、重試、上限與移除時正確取捨。 */
class ObserverResultDeliveryTest {
    /** 場地。 */
    private val venueId = Uuid.random()

    /** 東家真人。 */
    private val hostId = Uuid.random()

    /** 南家真人。 */
    private val guestId = Uuid.random()

    /** 登記前已揭曉的局結算不送；登記後揭曉的在下一刻送出。 */
    @Test
    fun `rounds revealed before registration are not sent and later ones are sent on the next tick`() = runTest {
        val fixture = Fixture()
        val game = fixture.start(game())
        fixture.reveal()
        val connection = fixture.connect(hostId)

        fixture.delivery.drain()
        assertTrue(fixture.sender.sent.isEmpty())

        assertEquals(1, fixture.reveal())
        assertTrue(fixture.sender.sent.isEmpty())
        fixture.delivery.drain()
        assertEquals(listOf<Sent>(Sent.Round(connection, game.matchId, 1)), fixture.sender.sent)
    }

    /** 局結算依揭曉順序送出；終局只經由收下的事實送出，排在該場所有局結算之後。 */
    @Test
    fun `rounds are sent in order and the admitted final last`() = runTest {
        val fixture = Fixture()
        val game = fixture.start(game())
        val connection = fixture.connect(hostId)
        fixture.reveal()
        fixture.reveal()
        fixture.finish()

        fixture.delivery.drain()
        assertTrue(fixture.sender.sent.isEmpty(), "Results wait while the match's own final is still pending")

        assertEquals(1, fixture.drain())
        fixture.delivery.drain()
        assertEquals(
            expected = listOf(Sent.Round(connection, game.matchId, 0), Sent.Round(connection, game.matchId, 1), Sent.Match(connection, game.matchId)),
            actual = fixture.sender.sent,
        )
    }

    /** 暫時送不出的一筆擋住之後的結果，下一刻重試；永遠送不出的一筆越過。 */
    @Test
    fun `a deferred result blocks later ones and a skipped one is passed over`() = runTest {
        val fixture = Fixture()
        val game = fixture.start(game())
        val connection = fixture.connect(hostId)
        fixture.reveal()
        fixture.reveal()
        fixture.reveal()
        fixture.sender.outcomes += ObserverResultSendOutcome.Deferred(packets = 0)

        fixture.delivery.drain()
        assertTrue(fixture.sender.sent.isEmpty())

        fixture.sender.outcomes += ObserverResultSendOutcome.Skipped
        fixture.delivery.drain()
        assertEquals(listOf<Sent>(Sent.Round(connection, game.matchId, 1), Sent.Round(connection, game.matchId, 2)), fixture.sender.sent)
    }

    /** 局結算與終局只送給各自受眾中的連線。 */
    @Test
    fun `results only reach their own audience`() = runTest {
        val fixture = Fixture()
        val game = fixture.start(game())
        val host = fixture.connect(hostId)
        fixture.connect(Uuid.random())
        fixture.reveal()
        fixture.finish()
        fixture.drain()

        fixture.delivery.drain()
        assertEquals(listOf(Sent.Round(host, game.matchId, 0), Sent.Match(host, game.matchId)), fixture.sender.sent)
    }

    /** 載入代數、場次、開局世代或局與目前的權威狀態不同時不收下。 */
    @Test
    fun `a reveal for another load, match, opening or round is refused`() = runTest {
        val fixture = Fixture()
        val game = fixture.start(game())
        val generation = fixture.store.published.value.loadGeneration
        val result = fixture.roundResult(game)
        val source = fixture.source

        assertNull(fixture.delivery.reveal(venueId, generation + 1, game.matchId, game.openingGeneration, game.tableState.roundSerial, source, result))
        assertNull(fixture.delivery.reveal(venueId, generation, Uuid.random(), game.openingGeneration, game.tableState.roundSerial, source, result))
        assertNull(fixture.delivery.reveal(venueId, generation, game.matchId, game.openingGeneration + 1, game.tableState.roundSerial, source, result))
        assertNull(fixture.delivery.reveal(venueId, generation, game.matchId, game.openingGeneration, game.tableState.roundSerial + 1, source, result))
        assertEquals(0, fixture.reveal())
    }

    /** 同一筆事實只收下一次；屬於別的載入代數的事實不收下。 */
    @Test
    fun `a fact is admitted once and only for its own load`() = runTest {
        val fixture = Fixture()
        fixture.start(game())
        fixture.finish()
        val fact = fixture.store.pendingMatchResultFacts(1).single()

        assertFalse(fixture.delivery.admitMatch(fact.copy(loadGeneration = fact.loadGeneration + 1), fixture.source))
        assertTrue(fixture.delivery.admitMatch(fact, fixture.source))
        assertFalse(fixture.delivery.admitMatch(fact, fixture.source))
    }

    /** 終局事實不大於登記時的水位時不送給新連線；一直在線的收件者恰好收到一次。 */
    @Test
    fun `a final registered before the watermark is not sent to a later connection`() = runTest {
        val fixture = Fixture()
        val game = fixture.start(game())
        val host = fixture.connect(hostId)
        fixture.finish()
        val guest = fixture.connect(guestId)
        fixture.drain()

        repeat(3) { fixture.delivery.drain() }
        assertEquals(listOf<Sent>(Sent.Match(host, game.matchId)), fixture.sender.sent)
        assertTrue(fixture.sender.attempts.none { it.connection === guest })
    }

    /** 水位讀完之後才登記的終局送給新連線，即使連線登記時事實已登記。 */
    @Test
    fun `a final registered after the watermark is read is sent to the new connection`() = runTest {
        val fixture = Fixture()
        val game = fixture.start(game())
        val watermark = fixture.store.matchResultWatermark()
        fixture.finish()
        val guest = fixture.audience.connect(guestId).also { fixture.delivery.register(it, watermark) }
        fixture.drain()

        fixture.delivery.drain()
        assertEquals(listOf<Sent>(Sent.Match(guest, game.matchId)), fixture.sender.sent)
    }

    /** 較早一場的終局事實還沒確認時，較晚一場的局結算等它；收下並確認後不必再揭曉，下一刻依序送出。 */
    @Test
    fun `a later match waits for an earlier pending final and resumes after admission`() = runTest {
        val fixture = Fixture()
        val first = fixture.start(game())
        val host = fixture.connect(hostId)
        fixture.reveal()
        fixture.finish()
        val second = fixture.start(game())
        fixture.reveal()

        repeat(2) { fixture.delivery.drain() }
        assertTrue(fixture.sender.sent.isEmpty())

        fixture.drain()
        fixture.delivery.drain()
        assertEquals(
            expected = listOf(Sent.Round(host, first.matchId, 0), Sent.Match(host, first.matchId), Sent.Round(host, second.matchId, 0)),
            actual = fixture.sender.sent,
        )
    }

    /** 較早一場的終局被丟棄（只確認不收下）時，等待中的帳本不需要新的通知就恢復。 */
    @Test
    fun `a dropped earlier final releases the waiting ledger`() = runTest {
        val fixture = Fixture()
        fixture.start(game())
        val host = fixture.connect(hostId)
        fixture.finish()
        val second = fixture.start(game())
        fixture.reveal()
        fixture.delivery.drain()
        assertTrue(fixture.sender.sent.isEmpty())

        fixture.store.acknowledgeMatchResult(fixture.store.pendingMatchResultFacts(1).single().sequence)
        fixture.delivery.drain()
        assertEquals(listOf<Sent>(Sent.Round(host, second.matchId, 0)), fixture.sender.sent)
    }

    /** 已收下但還沒確認的事實讓同一場暫停；確認後送出一次。 */
    @Test
    fun `an admitted fact that is not yet acknowledged holds its match`() = runTest {
        val fixture = Fixture()
        val game = fixture.start(game())
        val host = fixture.connect(hostId)
        fixture.finish()
        val fact = fixture.store.pendingMatchResultFacts(1).single()
        assertTrue(fixture.delivery.admitMatch(fact, fixture.source))

        fixture.delivery.drain()
        assertTrue(fixture.sender.sent.isEmpty())

        fixture.store.acknowledgeMatchResult(fact.sequence)
        repeat(2) { fixture.delivery.drain() }
        assertEquals(listOf<Sent>(Sent.Match(host, game.matchId)), fixture.sender.sent)
    }

    /** 中止的一場：還沒送出的局結算先送，下一場不等它的終局，送完後中止的一場被移除。 */
    @Test
    fun `an aborted match is passed over after its pending rounds`() = runTest {
        val fixture = Fixture()
        val aborted = fixture.start(game())
        val host = fixture.connect(hostId)
        fixture.reveal()
        fixture.sender.outcomes += ObserverResultSendOutcome.Deferred(packets = 0)
        fixture.delivery.drain()

        val next = fixture.start(game())
        fixture.reveal()
        fixture.delivery.drain()
        assertEquals(listOf<Sent>(Sent.Round(host, aborted.matchId, 0), Sent.Round(host, next.matchId, 0)), fixture.sender.sent)

        fixture.delivery.drain()
        assertEquals(listOf(aborted.matchId), fixture.listener.retired)
    }

    /**
     * 同一場較晚揭曉的局結算：終局已送出的連線不送；終局沒有資格而停在終局之前的連線照常送。
     */
    @Test
    fun `a late round follows the position relative to the final`() = runTest {
        val fixture = Fixture()
        val game = fixture.start(game())
        val guest = fixture.connect(guestId)
        fixture.reveal()
        fixture.finish()
        fixture.drain()
        fixture.delivery.drain()
        val host = fixture.connect(hostId)

        assertEquals(1, fixture.reveal())
        repeat(2) { fixture.delivery.drain() }
        assertEquals(
            expected = listOf(Sent.Round(guest, game.matchId, 0), Sent.Match(guest, game.matchId), Sent.Round(host, game.matchId, 1)),
            actual = fixture.sender.sent,
        )
    }

    /** 回房後，所有連線都已越過的舊場被移除並通知；沒有任何連線的場地回房後也會移除。 */
    @Test
    fun `finished matches are retired once every ledger has passed them`() = runTest {
        val fixture = Fixture()
        val game = fixture.start(game())
        fixture.connect(hostId)
        fixture.reveal()
        fixture.finish()
        fixture.drain()
        fixture.delivery.drain()
        assertTrue(fixture.listener.retired.isEmpty(), "The current match is kept")

        fixture.store.putRoom(venueId, testRoom(venueId, hostId, listOf(guestId)).copy(lastMatchId = game.matchId))
        fixture.delivery.drain()
        assertEquals(listOf(game.matchId), fixture.listener.retired)

        val empty = Fixture()
        val unattended = empty.start(game())
        empty.reveal()
        empty.store.putRoom(venueId, testRoom(venueId, hostId, listOf(guestId)))
        empty.delivery.drain()
        assertEquals(listOf(unattended.matchId), empty.listener.retired)
    }

    /** 一條連線一直暫時送不出時舊場保留，另一條連線照常收到；恢復後依序收到每一場的終局，之後舊場移除。 */
    @Test
    fun `a deferred connection keeps old matches until it catches up`() = runTest {
        val fixture = Fixture()
        val host = fixture.connect(hostId)
        val guest = fixture.connect(guestId)
        fixture.sender.script = { call -> ObserverResultSendOutcome.Deferred(packets = 0).takeIf { call.connection === guest } }
        val matches = List(3) {
            fixture.start(game()).also {
                fixture.finish()
                fixture.drain()
                fixture.delivery.drain()
            }
        }
        fixture.store.putRoom(venueId, testRoom(venueId, hostId, listOf(guestId)))
        repeat(3) { fixture.delivery.drain() }
        assertEquals(matches.map<Game, Sent> { Sent.Match(host, it.matchId) }, fixture.sender.sent)
        assertTrue(fixture.listener.retired.isEmpty())

        fixture.sender.script = { null }
        repeat(3) { fixture.delivery.drain() }
        assertEquals(matches.map<Game, Sent> { Sent.Match(guest, it.matchId) }, fixture.sender.sent.filter { it.connection === guest })
        assertEquals(matches.map { it.matchId }, fixture.listener.retired)
    }

    /** 讀檔時清掉所有結果並通知移除；同一場從揭曉順序 0 重新開始照送。 */
    @Test
    fun `a reload clears every result`() = runTest {
        val fixture = Fixture()
        val game = fixture.start(game())
        val host = fixture.connect(hostId)
        fixture.reveal()
        val ended = game.copy(isMatchOver = true, matchResult = fixture.matchResult(game))

        fixture.store.load(AuthoritativeStateSnapshot(games = mapOf(venueId to ended)))
        fixture.delivery.drain()
        assertTrue(fixture.sender.sent.isEmpty())
        assertEquals(listOf(game.matchId), fixture.listener.retired)
        assertEquals(0, fixture.store.pendingMatchResultFacts(1).size)

        fixture.store.load(AuthoritativeStateSnapshot(games = mapOf(venueId to game)))
        assertEquals(0, fixture.reveal())
        fixture.delivery.drain()
        assertEquals(listOf<Sent>(Sent.Round(host, game.matchId, 0)), fixture.sender.sent)
        assertEquals(fixture.store.published.value.loadGeneration, fixture.sender.loadGenerations.single())
    }

    /** 場地有待交付的失效時同一來源的結果先不送；來源已換成別的時直接越過，即使還有待交付的失效。 */
    @Test
    fun `an invalidation holds results but a replaced source skips them`() = runTest {
        val fixture = Fixture()
        val game = fixture.start(game())
        val host = fixture.connect(hostId)
        fixture.reveal()
        fixture.invalidated += venueId

        fixture.delivery.drain()
        assertTrue(fixture.sender.attempts.isEmpty())

        fixture.invalidated.clear()
        fixture.delivery.drain()
        assertEquals(listOf<Sent>(Sent.Round(host, game.matchId, 0)), fixture.sender.sent)

        fixture.reveal()
        fixture.invalidated += venueId
        fixture.sender.replaced += fixture.source
        fixture.delivery.drain()
        fixture.invalidated.clear()
        fixture.sender.replaced.clear()
        fixture.delivery.drain()
        assertEquals(1, fixture.sender.attempts.size)
    }

    /** 終局的交付進度：收下與送出之前是待處理，送出之後是已越過；換載入代數時不再保存。 */
    @Test
    fun `the match result delivery state follows admission and the connection's position`() = runTest {
        val fixture = Fixture()
        val game = fixture.start(game())
        val host = fixture.connect(hostId)
        val generation = fixture.store.published.value.loadGeneration

        fun state() = fixture.delivery.matchResultDeliveryState(host, venueId, generation, game.matchId)

        assertEquals(ObserverResultDeliveryState.PENDING, state(), "The current match has no saved result yet")
        fixture.finish()
        assertEquals(ObserverResultDeliveryState.PENDING, state(), "The final is not admitted yet")
        fixture.drain()
        assertEquals(ObserverResultDeliveryState.PENDING, state(), "The final is admitted but not sent")
        fixture.delivery.drain()
        assertEquals(listOf<Sent>(Sent.Match(host, game.matchId)), fixture.sender.sent)
        assertEquals(ObserverResultDeliveryState.PASSED, state())
        assertEquals(ObserverResultDeliveryState.GONE, fixture.delivery.matchResultDeliveryState(host, venueId, generation + 1, game.matchId))
        fixture.connect(hostId)
        assertEquals(ObserverResultDeliveryState.NOT_REGISTERED, state(), "A replaced connection has no ledger")
    }

    /** 中止的一場確定沒有終局：連線越過它之後是不再保存。 */
    @Test
    fun `an aborted match reports its final as gone once passed`() = runTest {
        val fixture = Fixture()
        val aborted = fixture.start(game())
        val host = fixture.connect(hostId)
        fixture.reveal()
        val generation = fixture.store.published.value.loadGeneration

        fun state() = fixture.delivery.matchResultDeliveryState(host, venueId, generation, aborted.matchId)

        fixture.delivery.drain()
        assertEquals(ObserverResultDeliveryState.PENDING, state(), "The current match's final is not passed")
        fixture.start(game())
        fixture.delivery.drain()
        assertEquals(ObserverResultDeliveryState.GONE, state())
    }

    /** 交付進度依連線的位置回報：處理之前是待處理，送出或越過之後是已越過；沒有帳本或已換線的連線是沒有登記。 */
    @Test
    fun `the delivery state follows the connection's position`() = runTest {
        val fixture = Fixture()
        val game = fixture.start(game())
        val old = fixture.connect(hostId)
        val guest = fixture.connect(guestId)
        fixture.reveal()
        fixture.reveal()
        val generation = fixture.store.published.value.loadGeneration

        fun state(connection: ObserverConnection, sequence: Int) = fixture.delivery.roundDeliveryState(connection, venueId, generation, game.matchId, sequence)

        assertEquals(ObserverResultDeliveryState.PENDING, state(old, 0))
        fixture.sender.outcomes += ObserverResultSendOutcome.Skipped
        fixture.delivery.drain()
        assertEquals(ObserverResultDeliveryState.PASSED, state(old, 0), "A permanently skipped round is passed")
        assertEquals(ObserverResultDeliveryState.PASSED, state(old, 1))
        assertEquals(ObserverResultDeliveryState.PASSED, state(guest, 1))
        assertEquals(ObserverResultDeliveryState.GONE, state(old, 2), "A sequence that was never revealed is not held")
        assertEquals(ObserverResultDeliveryState.GONE, fixture.delivery.roundDeliveryState(old, venueId, generation + 1, game.matchId, 0))

        val replacement = fixture.connect(hostId)
        assertEquals(ObserverResultDeliveryState.NOT_REGISTERED, state(old, 0), "A replaced connection has no ledger")
        assertEquals(ObserverResultDeliveryState.PENDING, state(replacement, 0), "A new ledger has not processed the venue yet")
        fixture.delivery.unregister(guest)
        assertEquals(ObserverResultDeliveryState.NOT_REGISTERED, state(guest, 1))
    }

    /** 封包不夠、待交付的失效與未確認的終局事實都讓交付進度留在待處理，送出之後才越過。 */
    @Test
    fun `the delivery state stays pending while a round cannot be sent yet`() = runTest {
        val fixture = Fixture()
        val game = fixture.start(game())
        val host = fixture.connect(hostId)
        val generation = fixture.store.published.value.loadGeneration

        fun state(sequence: Int) = fixture.delivery.roundDeliveryState(host, venueId, generation, game.matchId, sequence)

        fixture.reveal()
        fixture.sender.outcomes += ObserverResultSendOutcome.BudgetShort
        fixture.delivery.drain()
        assertEquals(ObserverResultDeliveryState.PENDING, state(0), "Short of packets")
        fixture.sender.outcomes += ObserverResultSendOutcome.Deferred(packets = 1)
        fixture.delivery.drain()
        assertEquals(ObserverResultDeliveryState.PENDING, state(0), "Deferred after a partial send")
        fixture.invalidated += venueId
        fixture.delivery.drain()
        assertEquals(ObserverResultDeliveryState.PENDING, state(0), "A pending invalidation")
        fixture.invalidated.clear()
        fixture.delivery.drain()
        assertEquals(ObserverResultDeliveryState.PASSED, state(0))

        fixture.reveal()
        fixture.finish()
        fixture.delivery.drain()
        assertEquals(ObserverResultDeliveryState.PENDING, state(1), "Paused by the match's unacknowledged final")
        fixture.drain()
        fixture.delivery.drain()
        assertEquals(ObserverResultDeliveryState.PASSED, state(1))
    }

    /** 重新載入之後，舊載入代數的交付進度都是已不保存。 */
    @Test
    fun `the delivery state of a reloaded generation is gone`() = runTest {
        val fixture = Fixture()
        val game = fixture.start(game())
        val host = fixture.connect(hostId)
        fixture.reveal()
        val generation = fixture.store.published.value.loadGeneration
        fixture.delivery.drain()
        assertEquals(ObserverResultDeliveryState.PASSED, fixture.delivery.roundDeliveryState(host, venueId, generation, game.matchId, 0))

        fixture.store.load(AuthoritativeStateSnapshot(games = mapOf(venueId to game)))
        assertEquals(ObserverResultDeliveryState.GONE, fixture.delivery.roundDeliveryState(host, venueId, generation, game.matchId, 0), "Before the delivery has synchronised")
        fixture.delivery.drain()
        assertEquals(ObserverResultDeliveryState.GONE, fixture.delivery.roundDeliveryState(host, venueId, generation, game.matchId, 0))
    }

    /** 換線後舊連線的帳本移除，新連線從登記之後開始；登出只移除那一條。 */
    @Test
    fun `replaced and unregistered connections get nothing`() = runTest {
        val fixture = Fixture()
        val game = fixture.start(game())
        val old = fixture.connect(hostId)
        val guest = fixture.connect(guestId)
        fixture.reveal()
        val replacement = fixture.connect(hostId)
        fixture.delivery.unregister(guest)

        fixture.delivery.drain()
        assertTrue(fixture.sender.attempts.isEmpty())

        fixture.reveal()
        fixture.delivery.drain()
        assertEquals(listOf<Sent>(Sent.Round(replacement, game.matchId, 1)), fixture.sender.sent)
        assertTrue(fixture.sender.attempts.none { it.connection === old || it.connection === guest })
    }

    /** 待交付的工作超過一刻的封包上限時，之後幾刻依序全部送完，每刻不超過上限。 */
    @Test
    fun `work beyond the packet limit is spread over later ticks`() = runTest {
        val fixture = Fixture()
        val game = fixture.start(game())
        val connections = List(40) { fixture.connect(if (it == 0) hostId else Uuid.random()) }
        fixture.reveal(result = fixture.roundResult(game).copy(ranking = connections.map { it.observerId }.toRanking()))

        fixture.delivery.drain()
        assertTrue(fixture.sender.packets <= ObserverResultDelivery.DRAIN_PACKET_LIMIT)
        fixture.delivery.drain()
        assertEquals(connections.toSet(), fixture.sender.sent.map { it.connection }.toSet())
        assertEquals(connections.size, fixture.sender.sent.size)
    }

    /** 封包數不夠時那一項留在最前面：前面每項都丟錯用掉封包，需要兩個封包的健康結果下一刻第一個送出，恰好一次。 */
    @Test
    fun `a result short of packets is retried first on the next tick`() = runTest {
        val fixture = Fixture()
        val game = fixture.start(game())
        val failing = List(ObserverResultDelivery.DRAIN_PACKET_LIMIT - 1) { fixture.connect(Uuid.random()) }
        val healthy = fixture.connect(hostId)
        fixture.sender.script = { call -> ObserverResultSendOutcome.Deferred(packets = 1).takeIf { call.connection in failing } }
        fixture.reveal(result = fixture.roundResult(game).copy(ranking = (failing + healthy).map { it.observerId }.toRanking()))

        fixture.delivery.drain()
        assertTrue(fixture.sender.sent.isEmpty())
        fixture.delivery.drain()
        assertEquals(listOf<Sent>(Sent.Round(healthy, game.matchId, 0)), fixture.sender.sent)
    }

    /** 封包數不夠而優先處理過的項目再次不夠時排到最後，排在後面的收件者不會一直等它的積壓送完。 */
    @Test
    fun `a backlogged item does not keep the head of the queue`() = runTest {
        val fixture = Fixture()
        val game = fixture.start(game())
        val host = fixture.connect(hostId)
        repeat(BACKLOG_ROUNDS) { fixture.reveal() }
        fixture.delivery.drain()
        val guest = fixture.connect(guestId)
        fixture.finish()
        fixture.drain()

        repeat(2) { fixture.delivery.drain() }
        assertTrue(Sent.Match(guest, game.matchId) in fixture.sender.sent)
        assertTrue(Sent.Match(host, game.matchId) !in fixture.sender.sent, "The host still has a backlog")
    }

    /** 局結算送出途中登記了同一場的終局：局結算照常送出，終局等取用後在它之後送出。 */
    @Test
    fun `a final committed while a round is being sent follows it`() = runTest {
        val fixture = Fixture()
        val game = fixture.start(game())
        val host = fixture.connect(hostId)
        fixture.reveal()
        fixture.sender.script = { _ ->
            fixture.sender.script = { null }
            fixture.store.commitBlocking { fixture.finish() }
            null
        }

        fixture.delivery.drain()
        fixture.drain()
        fixture.delivery.drain()
        assertEquals(listOf<Sent>(Sent.Round(host, game.matchId, 0), Sent.Match(host, game.matchId)), fixture.sender.sent)
    }

    /** 終局永遠送不出（越過）的連線，之後揭曉的同場局結算也不送。 */
    @Test
    fun `a skipped final passes later rounds of its match`() = runTest {
        val fixture = Fixture()
        val game = fixture.start(game())
        val host = fixture.connect(hostId)
        fixture.reveal()
        fixture.finish()
        fixture.drain()
        fixture.sender.outcomes += ObserverResultSendOutcome.Sent(ROUND_PACKETS)
        fixture.sender.outcomes += ObserverResultSendOutcome.Skipped
        fixture.delivery.drain()

        fixture.reveal()
        repeat(2) { fixture.delivery.drain() }
        assertEquals(listOf<Sent>(Sent.Round(host, game.matchId, 0), Sent.Match(host, game.matchId)), fixture.sender.attempts)
        assertEquals(listOf(game.matchId), fixture.listener.lateRounds)
    }

    /** 場地最後一場移除時，場地的目前一場與每條連線的位置一起清掉；之後再開新的一場照常送出，場地消失時不重複通知已移除的場次。 */
    @Test
    fun `a venue emptied by retirement starts over cleanly`() = runTest {
        val fixture = Fixture()
        val first = fixture.start(game())
        val host = fixture.connect(hostId)
        fixture.reveal()
        fixture.finish()
        fixture.drain()
        fixture.delivery.drain()
        fixture.store.putRoom(venueId, testRoom(venueId, hostId, listOf(guestId)))
        fixture.delivery.drain()
        assertEquals(listOf(first.matchId), fixture.listener.retired)
        assertFalse(fixture.delivery.hasVenueState(venueId))

        val second = fixture.start(game())
        fixture.reveal()
        fixture.delivery.drain()
        fixture.store.putRoom(venueId, null)
        fixture.delivery.drain()
        assertEquals(Sent.Round(host, second.matchId, 0), fixture.sender.sent.last())
        assertEquals(listOf(first.matchId, second.matchId), fixture.listener.retired)
    }

    /** 兩個場地都有大量可以移除的場次時，同一刻輪流移除，不會由一個場地用完所有檢查。 */
    @Test
    fun `retirement takes turns across venues`() = runTest {
        val fixture = Fixture()
        val host = fixture.connect(hostId)
        fixture.sender.script = { ObserverResultSendOutcome.Deferred(packets = 0) }
        val otherVenueId = Uuid.random()
        val matches = listOf(venueId, otherVenueId).associateWith { id ->
            List(ObserverResultDelivery.RETIREMENT_CHECK_LIMIT) {
                fixture.start(game(id)).also {
                    fixture.finish()
                    fixture.drain()
                    fixture.delivery.drain()
                }.matchId
            }.also { fixture.store.putRoom(id, testRoom(id, hostId, listOf(guestId))) }
        }
        fixture.delivery.unregister(host)

        fixture.delivery.drain()
        val half = ObserverResultDelivery.RETIREMENT_CHECK_LIMIT / 2
        assertEquals(checkNotNull(matches[venueId]).take(half), fixture.listener.retired.filter { it in checkNotNull(matches[venueId]) })
        assertEquals(checkNotNull(matches[otherVenueId]).take(half), fixture.listener.retired.filter { it in checkNotNull(matches[otherVenueId]) })
    }

    /**
     * 兩個場地交錯揭曉局結算與登記終局，期間有連線加入、換成新連線：
     *
     * - 每條連線在每個場地依揭曉順序收到，終局排在該場局結算之後；
     * - 新連線只收到登記之後揭曉的局結算，與水位之後登記的終局；
     * - 被換掉的連線之後不再收到。
     */
    @Test
    fun `results of several venues keep their order while connections come and go`() = runTest {
        val fixture = Fixture()
        val otherVenueId = Uuid.random()
        val first = fixture.start(game())
        val second = fixture.start(game(otherVenueId))
        val oldHost = fixture.connect(hostId)
        fixture.revealIn(first)
        fixture.revealIn(second)
        fixture.revealIn(first)
        fixture.delivery.drain()

        val guest = fixture.connect(guestId)
        fixture.revealIn(second)
        fixture.finishIn(first)
        val host = fixture.connect(hostId)
        fixture.finishIn(second)
        fixture.drain()
        repeat(3) { fixture.delivery.drain() }

        fun Sent.matchId() = when (this) {
            is Sent.Round -> matchId
            is Sent.Match -> matchId
        }
        fun received(connection: ObserverConnection, game: Game) = fixture.sender.sent.filter { it.connection === connection && it.matchId() == game.matchId }
        assertEquals(listOf<Sent>(Sent.Round(oldHost, first.matchId, 0), Sent.Round(oldHost, first.matchId, 1)), received(oldHost, first))
        assertEquals(listOf<Sent>(Sent.Round(oldHost, second.matchId, 0)), received(oldHost, second))
        assertEquals(listOf<Sent>(Sent.Match(guest, first.matchId)), received(guest, first))
        assertEquals(listOf(Sent.Round(guest, second.matchId, 1), Sent.Match(guest, second.matchId)), received(guest, second))
        assertEquals(emptyList(), received(host, first))
        assertEquals(listOf<Sent>(Sent.Match(host, second.matchId)), received(host, second))
    }

    /** 一條連線保留了 300 場以上沒有資格的歷史時，新連線仍在幾刻內收到之後有資格的終局一次。 */
    @Test
    fun `a long ineligible history is walked within the visit limit`() = runTest {
        val fixture = Fixture()
        val pinned = fixture.connect(hostId)
        fixture.sender.script = { call -> ObserverResultSendOutcome.Deferred(packets = 0).takeIf { call.connection === pinned } }
        repeat(HISTORY_MATCHES) {
            fixture.start(game())
            fixture.finish()
            fixture.drain()
        }
        val guest = fixture.connect(guestId)
        val last = fixture.start(game())
        fixture.finish()
        fixture.drain()

        repeat(4) { fixture.delivery.drain() }
        assertEquals(listOf<Sent>(Sent.Match(guest, last.matchId)), fixture.sender.sent)
    }

    /** 一項送出丟錯時記錄並稍後重試，不影響同一刻的其他收件者。 */
    @Test
    fun `a failing item is isolated and retried`() = runTest {
        val fixture = Fixture()
        val game = fixture.start(game())
        val host = fixture.connect(hostId)
        val guest = fixture.connect(guestId)
        fixture.sender.script = { call -> if (call.connection === host) error("send failure") else null }
        fixture.reveal()

        fixture.delivery.drain()
        assertEquals(listOf<Sent>(Sent.Round(guest, game.matchId, 0)), fixture.sender.sent)
        assertEquals(listOf(hostId), fixture.listener.failures)

        fixture.sender.script = { null }
        fixture.delivery.drain()
        assertEquals(listOf<Sent>(Sent.Round(guest, game.matchId, 0), Sent.Round(host, game.matchId, 0)), fixture.sender.sent)
    }

    /** 卡住的交付錯誤只屬於那條連線與場地，送出成功、場地不再保存或重新載入後清掉。 */
    @Test
    fun `a delivery failure is reported until the position advances`() = runTest {
        val fixture = Fixture()
        val game = fixture.start(game())
        val host = fixture.connect(hostId)
        val guest = fixture.connect(guestId)
        val failure = IllegalStateException("send failure")
        fixture.sender.script = { call -> if (call.connection === host) throw failure else null }
        fixture.reveal()

        fixture.delivery.drain()
        assertSame(failure, fixture.delivery.deliveryFailure(host, venueId))
        assertNull(fixture.delivery.deliveryFailure(guest, venueId), "Another connection")
        assertNull(fixture.delivery.deliveryFailure(host, Uuid.random()), "Another venue")
        fixture.delivery.drain()
        assertSame(failure, fixture.delivery.deliveryFailure(host, venueId), "A repeated failure stays reported")

        fixture.sender.script = { null }
        val deferredFailure = IllegalStateException("identity dispatch failure")
        fixture.sender.outcomes += ObserverResultSendOutcome.Deferred(packets = 1, failure = deferredFailure)
        fixture.delivery.drain()
        assertSame(deferredFailure, fixture.delivery.deliveryFailure(host, venueId), "A failure the sender attached to a deferral")
        fixture.delivery.drain()
        assertNull(fixture.delivery.deliveryFailure(host, venueId), "Cleared once the round is sent")

        fixture.sender.script = { throw failure }
        fixture.reveal()
        fixture.delivery.drain()
        assertSame(failure, fixture.delivery.deliveryFailure(host, venueId))
        fixture.store.load(AuthoritativeStateSnapshot(games = mapOf(venueId to game)))
        fixture.delivery.drain()
        assertNull(fixture.delivery.deliveryFailure(host, venueId), "Cleared by a reload")
    }

    /** 不可隔離的失敗原樣往外丟，那一項仍在待重試中。 */
    @Test
    fun `a fatal failure propagates and keeps the item`() = runTest {
        val fixture = Fixture()
        val game = fixture.start(game())
        val host = fixture.connect(hostId)
        fixture.sender.script = { throw OutOfMemoryError("fatal") }
        fixture.reveal()

        assertFailsWith<OutOfMemoryError> { fixture.delivery.drain() }
        fixture.sender.script = { null }
        fixture.delivery.drain()
        assertEquals(listOf<Sent>(Sent.Round(host, game.matchId, 0)), fixture.sender.sent)
    }

    /** 一個場地有很多連線時，每條都依登記順序恰好收到一次。 */
    @Test
    fun `every ledger of a crowded venue is expanded`() = runTest {
        val fixture = Fixture()
        val game = fixture.start(game())
        val connections = List(CROWD) { fixture.connect(if (it == 0) hostId else Uuid.random()) }
        fixture.reveal(result = fixture.roundResult(game).copy(ranking = connections.map { it.observerId }.toRanking()))

        repeat(CROWD * ROUND_PACKETS / ObserverResultDelivery.DRAIN_PACKET_LIMIT + 2) { fixture.delivery.drain() }
        assertEquals(connections, fixture.sender.sent.map { it.connection })
    }

    /** 場地從權威狀態消失時整個移除。 */
    @Test
    fun `a vanished venue is retired`() = runTest {
        val fixture = Fixture()
        val game = fixture.start(game())
        fixture.connect(hostId)
        fixture.reveal()
        fixture.sender.outcomes += ObserverResultSendOutcome.Deferred(packets = 0)
        fixture.delivery.drain()

        fixture.store.putRoom(venueId, null)
        fixture.delivery.drain()
        assertEquals(listOf(game.matchId), fixture.listener.retired)
        assertEquals(1, fixture.sender.attempts.size)
    }

    /**
     * 建立兩人對局。
     *
     * @param id 場地。
     * @return 對局。
     */
    private fun game(id: Uuid = venueId): Game = testGame(id = id, hostId = hostId, secondId = guestId)

    /**
     * 以玩家順序為座位與名次的排行。
     *
     * @receiver 玩家。
     * @return 排行。
     */
    private fun List<Uuid>.toRanking(): ScoreRankingPresentation = ScoreRankingPresentation(
        players = mapIndexed { index, playerId ->
            ScoreRankingPlayer(
                playerId = playerId,
                seatIndex = index,
                isAi = false,
                previousScore = 0,
                currentScore = 0,
                previousRank = index + 1,
                currentRank = index + 1,
            )
        },
    )

    /** 送出的一筆結果。 */
    private sealed interface Sent {
        /** 收件連線。 */
        val connection: ObserverConnection

        /**
         * 一筆局結算。
         *
         * @property connection 收件連線。
         * @property matchId 場次。
         * @property index 同一場內的揭曉順序。
         */
        data class Round(override val connection: ObserverConnection, val matchId: Uuid, val index: Int) : Sent

        /**
         * 一筆終局。
         *
         * @property connection 收件連線。
         * @property matchId 場次。
         */
        data class Match(override val connection: ObserverConnection, val matchId: Uuid) : Sent
    }

    /** 依序記錄送出結果的送出管道。 */
    private class RecordingResultSender : ObserverResultSender {
        /** 依序送出的結果。 */
        val sent = mutableListOf<Sent>()

        /** 每次被要求送出的結果，包括沒送出的。 */
        val attempts = mutableListOf<Sent>()

        /** 送出結果時帶的載入代數。 */
        val loadGenerations = mutableListOf<Long>()

        /** 排出的封包總數。 */
        var packets = 0

        /** 已換成別的來源。 */
        val replaced = mutableSetOf<ObserverVenueSource>()

        /** 接下來幾次送出的結果。用完之後交給 [script]。 */
        val outcomes = ArrayDeque<ObserverResultSendOutcome>()

        /** 依送出內容決定結果；`null` 時照預算送出。 */
        var script: (Sent) -> ObserverResultSendOutcome? = { null }

        override fun hasSameSource(source: ObserverVenueSource): Boolean = source !in replaced

        override fun sendRoundResult(
            connection: ObserverConnection,
            venueId: Uuid,
            loadGeneration: Long,
            matchId: Uuid,
            sequence: Int,
            result: RoundResult,
            source: ObserverVenueSource,
            packetBudget: Int,
        ): ObserverResultSendOutcome = send(Sent.Round(connection, matchId, sequence), loadGeneration, packetBudget, ROUND_PACKETS)

        override fun sendMatchResult(
            connection: ObserverConnection,
            venueId: Uuid,
            loadGeneration: Long,
            result: MatchResult,
            source: ObserverVenueSource,
            packetBudget: Int,
        ): ObserverResultSendOutcome = send(Sent.Match(connection, result.matchId), loadGeneration, packetBudget, 1)

        /**
         * 依指定結果或預算送出一筆。
         *
         * @param call 要送出的結果。
         * @param loadGeneration 結果所屬的載入代數。
         * @param packetBudget 最多可以排出的封包數。
         * @param needed 這一筆的封包數。
         * @return 送出的結果。
         */
        private fun send(call: Sent, loadGeneration: Long, packetBudget: Int, needed: Int): ObserverResultSendOutcome {
            attempts += call
            (outcomes.removeFirstOrNull() ?: script(call))?.let { outcome ->
                if (outcome is ObserverResultSendOutcome.Deferred) packets += outcome.packets
                return outcome
            }
            if (packetBudget < needed) return ObserverResultSendOutcome.BudgetShort
            sent += call
            loadGenerations += loadGeneration
            packets += needed
            return ObserverResultSendOutcome.Sent(needed)
        }
    }

    /** 記錄移除與失敗通知。 */
    private class RecordingListener : ObserverResultDeliveryListener {
        /** 依序移除的場次。 */
        val retired = mutableListOf<Uuid>()

        /** 依序較晚揭曉局結算的場次。 */
        val lateRounds = mutableListOf<Uuid>()

        /** 依序送出失敗的玩家。 */
        val failures = mutableListOf<Uuid>()

        override fun matchRetired(venueId: Uuid, loadGeneration: Long, matchId: Uuid) {
            retired += matchId
        }

        override fun lateRoundRevealed(venueId: Uuid, matchId: Uuid) {
            lateRounds += matchId
        }

        override fun deliveryFailed(venueId: Uuid, observerId: Uuid, failure: Throwable) {
            failures += observerId
        }
    }

    /** 測試環境。 */
    private class Fixture {
        /** 權威狀態。 */
        val store = AuthoritativeStateStore()

        /** 玩家目前的連線。 */
        val audience = FakeAudience()

        /** 送出管道。 */
        val sender = RecordingResultSender()

        /** 移除與失敗通知。 */
        val listener = RecordingListener()

        /** 有待交付失效的場地。 */
        val invalidated = mutableSetOf<Uuid>()

        /** 揭曉與登記事實時捕捉的來源。 */
        val source = TestVenueSource(Uuid.random())

        /** 受測的結果交付。 */
        val delivery = ObserverResultDelivery(store = store, audience = audience, sender = sender, invalidations = { it in invalidated }, listener = listener)

        /** 最近開始的對局，供省略參數的揭曉使用。 */
        private var current: Game? = null

        init {
            store.setMatchResultFactSink(
                sink = object : MatchResultFactSink {
                    override fun capture(venueId: Uuid, game: Game): Any = source

                    override fun available() = Unit
                },
            )
        }

        /**
         * 把對局放進場地。
         *
         * @param game 對局。
         * @return 放進去的對局。
         */
        suspend fun start(game: Game): Game {
            store.putGame(game)
            current = game
            return game
        }

        /**
         * 登記玩家的新連線，水位在連線成為目前連線之前讀。
         *
         * @param observerId 玩家。
         * @return 新連線。
         */
        fun connect(observerId: Uuid): ObserverConnection {
            val watermark = store.matchResultWatermark()
            return audience.connect(observerId).also { delivery.register(it, watermark) }
        }

        /**
         * 以目前權威狀態揭曉一筆局結算。
         *
         * @param result 局結算內容。省略時為包含該場所有玩家排行的局結算。
         * @return 同一場內的揭曉順序。
         */
        fun reveal(result: RoundResult? = null): Int? {
            val game = checkNotNull(store.published.value.snapshot.games.values.lastOrNull { it.matchId == current?.matchId })
            return delivery.reveal(
                venueId = game.id,
                loadGeneration = store.published.value.loadGeneration,
                matchId = game.matchId,
                openingGeneration = game.openingGeneration,
                roundSerial = game.tableState.roundSerial,
                source = source,
                result = result ?: roundResult(game),
            )
        }

        /**
         * 以目前權威狀態揭曉指定對局的一筆局結算。
         *
         * @param game 場地上的對局。
         * @return 同一場內的揭曉順序。
         */
        fun revealIn(game: Game): Int? {
            val current = checkNotNull(store.published.value.snapshot.games[game.id])
            return delivery.reveal(
                venueId = current.id,
                loadGeneration = store.published.value.loadGeneration,
                matchId = current.matchId,
                openingGeneration = current.openingGeneration,
                roundSerial = current.tableState.roundSerial,
                source = source,
                result = roundResult(current),
            )
        }

        /**
         * 固定指定對局的終局結果，store 登記一筆終局事實。
         *
         * @param game 場地上的對局。
         */
        suspend fun finishIn(game: Game) {
            store.putGame(game.copy(isMatchOver = true, matchResult = matchResult(game)))
        }

        /**
         * 固定目前對局的終局結果，store 登記一筆終局事實。
         *
         * @param result 終局結果。省略時為所有玩家依座位排名。
         */
        suspend fun finish(result: MatchResult? = null) {
            val game = checkNotNull(current)
            store.putGame(game.copy(isMatchOver = true, matchResult = result ?: matchResult(game)))
        }

        /**
         * 取用一批終局事實，最多 [DRAIN_LIMIT] 筆、每個場地至多一筆，逐筆收下並確認。
         *
         * @return 取用的筆數。
         */
        fun drain(): Int {
            val facts: List<MatchResultFact> = store.pendingMatchResultFacts(DRAIN_LIMIT)
            facts.forEach { fact ->
                delivery.admitMatch(fact, checkNotNull(fact.attachment) as ObserverVenueSource)
                store.acknowledgeMatchResult(fact.sequence)
            }
            return facts.size
        }

        /**
         * 一筆所有玩家都列在排行中的局結算。
         *
         * @param game 對局。
         * @return 局結算。
         */
        fun roundResult(game: Game): RoundResult = RoundResult(
            ruleModuleId = "test:rule",
            outcomeId = "test:outcome",
            kind = RoundResultKind.WIN,
            roundContinues = false,
            ranking = ScoreRankingPresentation(
                players = game.tableState.players.mapIndexed { index, player ->
                    ScoreRankingPlayer(
                        playerId = player.id,
                        seatIndex = index,
                        isAi = player.id in game.aiPlayerIds,
                        previousScore = 25000,
                        currentScore = 25000,
                        previousRank = index + 1,
                        currentRank = index + 1,
                    )
                },
            ),
        )

        /**
         * 對局的終局結果。
         *
         * @param game 對局。
         * @return 依座位排名的終局結果。
         */
        fun matchResult(game: Game): MatchResult = MatchResult(
            matchId = game.matchId,
            players = game.tableState.players.mapIndexed { index, player ->
                MatchResultPlayer(playerId = player.id, isAi = player.id in game.aiPlayerIds, finalScore = 25000, rank = index + 1)
            },
        )
    }

    /** 測試常數。 */
    private companion object {
        /** 一筆局結算的封包數：身分與正文。 */
        const val ROUND_PACKETS = 2

        /** 一次取用的事實上限。 */
        const val DRAIN_LIMIT = 16

        /** 保留的歷史場數。 */
        const val HISTORY_MATCHES = 300

        /** 積壓的局結算數，超過兩刻的封包上限。 */
        const val BACKLOG_ROUNDS = 100

        /** 擁擠場地的連線數。 */
        const val CROWD = 256
    }
}
