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
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證局結算與終局結果依序、只送給受眾，並在登記、讀檔、換場與失效時正確取捨。 */
class ObserverResultDeliveryTest {
    /** 場地。 */
    private val venueId = Uuid.random()

    /** 東家真人。 */
    private val hostId = Uuid.random()

    /** 南家真人。 */
    private val guestId = Uuid.random()

    /** 登記前已揭曉的結果不送；登記後揭曉的結果在交付時馬上送出，不必等任何視圖請求。 */
    @Test
    fun `results revealed before registration are not sent and later ones are sent at once`() = runTest {
        val fixture = Fixture()
        fixture.start(game())
        fixture.reveal()
        val connection = fixture.connect(hostId)

        fixture.delivery.deliver(venueId)
        assertTrue(fixture.sender.sent.isEmpty())

        assertEquals(1, fixture.reveal())
        fixture.delivery.deliver(venueId)
        assertEquals(listOf<Sent>(Sent.Round(connection, 1)), fixture.sender.sent)
    }

    /** 局結算依揭曉順序送出，終局排在該場所有局結算之後。 */
    @Test
    fun `rounds are sent in order and the match result last`() = runTest {
        val fixture = Fixture()
        fixture.start(game())
        val connection = fixture.connect(hostId)
        fixture.reveal()
        fixture.reveal()
        fixture.finish()

        fixture.delivery.deliver(venueId)

        assertEquals(listOf<Sent>(Sent.Round(connection, 0), Sent.Round(connection, 1), Sent.Match(connection)), fixture.sender.sent)
    }

    /** 暫時送不出時停在那一筆，後面的局結算與終局都不先送；下一次重試從那一筆接續。 */
    @Test
    fun `a deferred round blocks later results until a retry`() = runTest {
        val fixture = Fixture()
        fixture.start(game())
        val connection = fixture.connect(hostId)
        fixture.reveal()
        fixture.reveal()
        fixture.finish()
        fixture.sender.outcomes += ObserverResultSendOutcome.Deferred

        fixture.delivery.deliver(venueId)
        assertTrue(fixture.sender.sent.isEmpty())

        fixture.delivery.tick()
        assertEquals(listOf<Sent>(Sent.Round(connection, 0), Sent.Round(connection, 1), Sent.Match(connection)), fixture.sender.sent)
    }

    /** 一次重試只檢查開始時已排入的項目，仍送不出的一筆排到最後，同一次重試不再檢查。 */
    @Test
    fun `a tick checks a deferred item once`() = runTest {
        val fixture = Fixture()
        fixture.start(game())
        fixture.connect(hostId)
        fixture.reveal()
        fixture.sender.outcomes += List(3) { ObserverResultSendOutcome.Deferred }
        fixture.delivery.deliver(venueId)

        fixture.delivery.tick()

        assertEquals(2, fixture.sender.calls)
        assertTrue(fixture.sender.sent.isEmpty())
    }

    /** 重試中途移除失效連線的其他項目時，同一次重試仍不會回頭再檢查已延後的項目；下一次重試再檢查。 */
    @Test
    fun `removing a stale connection mid tick does not recheck a deferred item`() = runTest {
        val fixture = Fixture()
        val stale = Uuid.random()
        val kept = game(id = Uuid.random())
        val staleGames = List(2) { game(id = Uuid.random(), hostId = stale) }
        (listOf(kept) + staleGames).forEach { fixture.start(it) }
        val connection = fixture.connect(hostId)
        fixture.connect(stale)
        (listOf(kept) + staleGames).forEach { fixture.reveal(it) }
        fixture.sender.outcomes += List(3) { ObserverResultSendOutcome.Deferred }
        (listOf(kept) + staleGames).forEach { fixture.delivery.deliver(it.id) }
        assertEquals(3, fixture.sender.calls)
        fixture.audience.connections.remove(stale)
        fixture.sender.outcomes += ObserverResultSendOutcome.Deferred

        fixture.delivery.tick()
        assertEquals(4, fixture.sender.calls)
        assertTrue(fixture.sender.sent.isEmpty())

        fixture.delivery.tick()
        assertEquals(listOf<Sent>(Sent.Round(connection, 0)), fixture.sender.sent)
    }

    /** 永遠送不出的一筆越過，後面的結果照送，之後也不重送那一筆。 */
    @Test
    fun `a skipped round is passed over`() = runTest {
        val fixture = Fixture()
        fixture.start(game())
        val connection = fixture.connect(hostId)
        fixture.reveal()
        fixture.reveal()
        fixture.sender.outcomes += ObserverResultSendOutcome.Skipped

        fixture.delivery.deliver(venueId)
        fixture.delivery.tick()

        assertEquals(listOf<Sent>(Sent.Round(connection, 1)), fixture.sender.sent)
    }

    /** 局結算只送給結算排行中的真人，終局只送給該場的真人參與者；路過的玩家、AI 都收不到。 */
    @Test
    fun `results only reach their own audience`() = runTest {
        val fixture = Fixture()
        val aiId = Uuid.random()
        fixture.start(game(secondId = aiId, secondIsAi = true))
        val host = fixture.connect(hostId)
        fixture.connect(guestId)
        fixture.connect(aiId)
        fixture.reveal()
        fixture.finish()

        fixture.delivery.deliver(venueId)

        assertEquals(listOf<Sent>(Sent.Round(host, 0), Sent.Match(host)), fixture.sender.sent)
    }

    /** 揭曉時載入代數、場次、開局世代或局已不同的結算不收下，也不計入這一場已收下的筆數。 */
    @Test
    fun `a reveal for another load, match, opening or round is refused`() = runTest {
        val fixture = Fixture()
        val game = game()
        fixture.start(game)
        val generation = fixture.store.published.value.loadGeneration

        assertNull(fixture.delivery.reveal(venueId, generation + 1, game.matchId, game.openingGeneration, game.tableState.roundSerial, fixture.source, fixture.roundResult()))
        assertNull(fixture.delivery.reveal(venueId, generation, Uuid.random(), game.openingGeneration, game.tableState.roundSerial, fixture.source, fixture.roundResult()))
        assertNull(fixture.delivery.reveal(venueId, generation, game.matchId, game.openingGeneration + 1, game.tableState.roundSerial, fixture.source, fixture.roundResult()))
        assertNull(fixture.delivery.reveal(venueId, generation, game.matchId, game.openingGeneration, game.tableState.roundSerial + 1, fixture.source, fixture.roundResult()))
        assertEquals(0, fixture.delivery.revealedRoundCount(venueId, game.matchId))
        assertEquals(0, fixture.delivery.reveal(venueId, generation, game.matchId, game.openingGeneration, game.tableState.roundSerial, fixture.source, fixture.roundResult()))
        assertEquals(1, fixture.delivery.revealedRoundCount(venueId, game.matchId))
        assertEquals(0, fixture.delivery.revealedRoundCount(venueId, Uuid.random()))
    }

    /** 還沒固定終局結果、或已公告過時不公告。 */
    @Test
    fun `a match result is published once and only after it is fixed`() = runTest {
        val fixture = Fixture()
        val game = game()
        fixture.start(game)

        assertNull(fixture.delivery.publishMatch(venueId, game.matchId, fixture.source))
        fixture.store.putGame(game.copy(isMatchOver = true, matchResult = fixture.matchResult(game)))
        assertNotNull(fixture.delivery.publishMatch(venueId, game.matchId, fixture.source))
        assertNull(fixture.delivery.publishMatch(venueId, game.matchId, fixture.source))
        assertNull(fixture.delivery.publishMatch(venueId, Uuid.random(), fixture.source))
    }

    /** 一次交付最多排出 32 個封包，剩下的留到重試。 */
    @Test
    fun `one delivery queues at most its packet limit`() = runTest {
        val fixture = Fixture()
        fixture.start(game())
        fixture.connect(hostId)
        repeat(ObserverResultDelivery.DELIVERY_PACKET_LIMIT) { fixture.reveal() }

        fixture.delivery.deliver(venueId)
        assertEquals(ObserverResultDelivery.DELIVERY_PACKET_LIMIT / ROUND_PACKETS, fixture.sender.sent.size)
        assertEquals(ObserverResultDelivery.DELIVERY_PACKET_LIMIT, fixture.sender.packets)

        fixture.delivery.tick()
        assertEquals(ObserverResultDelivery.DELIVERY_PACKET_LIMIT, fixture.sender.sent.size)
        assertEquals((0 until ObserverResultDelivery.DELIVERY_PACKET_LIMIT).toList(), fixture.sender.sent.map { (it as Sent.Round).sequence })
    }

    /** 每次重試總共最多排出 64 個封包，下一次從停下的連線接續，每條連線都能前進。 */
    @Test
    fun `a tick shares its packet limit and resumes where it stopped`() = runTest {
        val fixture = Fixture()
        val players = List(4) { Uuid.random() }
        val games = players.map { playerId -> game(id = Uuid.random(), hostId = playerId) }
        games.forEach { fixture.start(it) }
        val connections = players.map { fixture.connect(it) }
        games.forEach { game -> repeat(ObserverResultDelivery.DELIVERY_PACKET_LIMIT) { fixture.reveal(game) } }
        fixture.sender.outcomes += List(games.size) { ObserverResultSendOutcome.Deferred }
        games.forEach { fixture.delivery.deliver(it.id) }
        assertTrue(fixture.sender.sent.isEmpty())

        fixture.delivery.tick()
        assertEquals(ObserverResultDelivery.TICK_PACKET_LIMIT, fixture.sender.packets)
        assertEquals(connections.take(2).toSet(), fixture.sender.sent.map { it.connection }.toSet())

        fixture.delivery.tick()
        assertEquals(2 * ObserverResultDelivery.TICK_PACKET_LIMIT, fixture.sender.packets)
        assertEquals(connections.toSet(), fixture.sender.sent.map { it.connection }.toSet())
    }

    /** 讀檔後結果清空、已有的終局視為已公告，每條連線從讀檔後的狀態開始；同一場從序號 0 重新揭曉照送。 */
    @Test
    fun `a reload starts every ledger over from the loaded state`() = runTest {
        val fixture = Fixture()
        val game = game()
        fixture.start(game)
        val connection = fixture.connect(hostId)
        fixture.reveal()
        val ended = game.copy(isMatchOver = true, matchResult = fixture.matchResult(game))

        fixture.store.load(AuthoritativeStateSnapshot(games = mapOf(venueId to ended)))
        fixture.delivery.deliver(venueId)
        assertNull(fixture.delivery.publishMatch(venueId, game.matchId, fixture.source))
        assertTrue(fixture.sender.sent.isEmpty())

        fixture.store.load(AuthoritativeStateSnapshot(games = mapOf(venueId to game)))
        assertEquals(0, fixture.reveal())
        fixture.delivery.deliver(venueId)
        assertEquals(listOf<Sent>(Sent.Round(connection, 0)), fixture.sender.sent)
        assertEquals(fixture.store.published.value.loadGeneration, fixture.sender.loadGenerations.single())
    }

    /** 回房仍是同一場，還沒送到的終局照送；房間換成另一場後，舊場的結果不再送。 */
    @Test
    fun `results follow the venue's latest match`() = runTest {
        val fixture = Fixture()
        val game = game()
        fixture.start(game)
        val connection = fixture.connect(hostId)
        fixture.reveal()
        fixture.finish()
        fixture.sender.outcomes += ObserverResultSendOutcome.Deferred
        fixture.delivery.deliver(venueId)

        fixture.store.putRoom(venueId, testRoom(venueId, hostId, listOf(guestId)).copy(lastMatchId = game.matchId))
        fixture.delivery.tick()
        assertEquals(listOf<Sent>(Sent.Round(connection, 0), Sent.Match(connection)), fixture.sender.sent)

        val next = game()
        fixture.start(next)
        fixture.reveal(next)
        fixture.sender.outcomes += ObserverResultSendOutcome.Deferred
        fixture.delivery.deliver(venueId)
        fixture.store.putRoom(venueId, testRoom(venueId, hostId, listOf(guestId)).copy(lastMatchId = Uuid.random()))
        fixture.delivery.tick()
        assertEquals(2, fixture.sender.sent.size)
    }

    /** 場地有待交付的失效時先不送，失效交付後的重試照送。 */
    @Test
    fun `a pending invalidation holds results back`() = runTest {
        val fixture = Fixture()
        fixture.start(game())
        val connection = fixture.connect(hostId)
        fixture.reveal()
        fixture.invalidated += venueId

        fixture.delivery.deliver(venueId)
        fixture.delivery.tick()
        assertTrue(fixture.sender.sent.isEmpty())

        fixture.invalidated.clear()
        fixture.delivery.tick()
        assertEquals(listOf<Sent>(Sent.Round(connection, 0)), fixture.sender.sent)
    }

    /** 換線後新連線從當下開始，舊連線的待重試不再送；不是玩家目前連線的帳本也不送。 */
    @Test
    fun `a replaced connection gets nothing and the new one starts from now`() = runTest {
        val fixture = Fixture()
        fixture.start(game())
        val old = fixture.connect(hostId)
        fixture.reveal()
        fixture.sender.outcomes += ObserverResultSendOutcome.Deferred
        fixture.delivery.deliver(venueId)

        val replacement = fixture.connect(hostId)
        fixture.delivery.tick()
        assertTrue(fixture.sender.sent.isEmpty())

        fixture.reveal()
        fixture.delivery.deliver(venueId)
        assertEquals(listOf<Sent>(Sent.Round(replacement, 1)), fixture.sender.sent)
        assertTrue(fixture.sender.sent.none { it.connection === old })
    }

    /** 離線的連線移除後不再送；同一位玩家已換新連線時，舊連線的離線不影響新連線。 */
    @Test
    fun `unregistering only removes that connection`() = runTest {
        val fixture = Fixture()
        fixture.start(game())
        val old = fixture.connect(hostId)
        val replacement = fixture.connect(hostId)

        fixture.delivery.unregister(old)
        fixture.reveal()
        fixture.delivery.deliver(venueId)
        assertEquals(listOf<Sent>(Sent.Round(replacement, 0)), fixture.sender.sent)

        fixture.delivery.unregister(replacement)
        fixture.reveal()
        fixture.delivery.deliver(venueId)
        assertEquals(1, fixture.sender.sent.size)
    }

    /**
     * 建立兩人測試對局。
     *
     * @param id 場地。
     * @param hostId 東家真人。
     * @param secondId 南家。
     * @param secondIsAi 南家是否為 AI。
     * @return 對局。
     */
    private fun game(id: Uuid = venueId, hostId: Uuid = this.hostId, secondId: Uuid = guestId, secondIsAi: Boolean = false): Game = testGame(id = id, hostId = hostId, secondId = secondId, secondIsAi = secondIsAi)

    /** 送出的一筆結果。 */
    private sealed interface Sent {
        /** 收件連線。 */
        val connection: ObserverConnection

        /**
         * 一筆局結算。
         *
         * @property connection 收件連線。
         * @property sequence 揭曉順序。
         */
        data class Round(override val connection: ObserverConnection, val sequence: Int) : Sent

        /**
         * 一筆終局結果。
         *
         * @property connection 收件連線。
         */
        data class Match(override val connection: ObserverConnection) : Sent
    }

    /** 依序記錄送出結果的送出管道。 */
    private class RecordingResultSender : ObserverResultSender {
        /** 依序送出的結果。 */
        val sent = mutableListOf<Sent>()

        /** 送出結果時帶的載入代數。 */
        val loadGenerations = mutableListOf<Long>()

        /** 排出的封包總數。 */
        var packets = 0

        /** 送出管道被呼叫的次數，包括暫時送不出與越過的。 */
        var calls = 0

        /** 接下來幾次送出的結果。用完之後一律照預算送出。 */
        val outcomes = ArrayDeque<ObserverResultSendOutcome>()

        override fun sendRoundResult(
            connection: ObserverConnection,
            venueId: Uuid,
            loadGeneration: Long,
            matchId: Uuid,
            sequence: Int,
            result: RoundResult,
            source: ObserverVenueSource,
            packetBudget: Int,
        ): ObserverResultSendOutcome = send(packetBudget, ROUND_PACKETS) {
            sent += Sent.Round(connection, sequence)
            loadGenerations += loadGeneration
        }

        override fun sendMatchResult(
            connection: ObserverConnection,
            venueId: Uuid,
            loadGeneration: Long,
            result: MatchResult,
            source: ObserverVenueSource,
            packetBudget: Int,
        ): ObserverResultSendOutcome = send(packetBudget, 1) {
            sent += Sent.Match(connection)
            loadGenerations += loadGeneration
        }

        /**
         * 依指定結果或預算送出一筆。
         *
         * @param packetBudget 最多可以排出的封包數。
         * @param needed 這一筆的封包數。
         * @param record 送出時的記錄。
         * @return 送出的結果。
         */
        private fun send(packetBudget: Int, needed: Int, record: () -> Unit): ObserverResultSendOutcome {
            calls++
            outcomes.removeFirstOrNull()?.let { return it }
            if (packetBudget < needed) return ObserverResultSendOutcome.Deferred
            record()
            packets += needed
            return ObserverResultSendOutcome.Sent(needed)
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

        /** 有待交付失效的場地。 */
        val invalidated = mutableSetOf<Uuid>()

        /** 揭曉時捕捉的來源。 */
        val source = TestVenueSource(Uuid.random())

        /** 受測的結果交付。 */
        val delivery = ObserverResultDelivery(store = store, audience = audience, sender = sender, invalidations = { it in invalidated })

        /** 最近開始的對局，供省略參數的揭曉使用。 */
        private var current: Game? = null

        /**
         * 把對局放進場地。
         *
         * @param game 對局。
         */
        suspend fun start(game: Game) {
            store.putGame(game)
            current = game
        }

        /**
         * 登記玩家的新連線。
         *
         * @param observerId 玩家。
         * @return 新連線。
         */
        fun connect(observerId: Uuid): ObserverConnection = audience.connect(observerId).also(delivery::register)

        /**
         * 以目前權威狀態揭曉一筆局結算。
         *
         * @param game 揭曉的對局。
         * @return 揭曉順序。
         */
        fun reveal(game: Game = checkNotNull(current)): Int? = delivery.reveal(game.id, store.published.value.loadGeneration, game.matchId, game.openingGeneration, game.tableState.roundSerial, source, roundResult(game))

        /** 固定目前對局的終局結果並公告。 */
        suspend fun finish() {
            val game = checkNotNull(current)
            store.putGame(game.copy(isMatchOver = true, matchResult = matchResult(game)))
            checkNotNull(delivery.publishMatch(game.id, game.matchId, source))
        }

        /**
         * 一筆所有玩家都列在排行中的局結算。
         *
         * @param game 對局。
         * @return 局結算。
         */
        fun roundResult(game: Game = checkNotNull(current)): RoundResult = RoundResult(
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
    }
}
