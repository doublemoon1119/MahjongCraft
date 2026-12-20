package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.settlement

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ExhaustiveDrawHandDisclosure
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ExhaustiveDrawSettlementPlayerPresentation
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ExhaustiveDrawSettlementPresentationRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.MatchResult
import com.doublemoon1119.mahjongcraft.flow.common.game.model.MatchResultPlayer
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoundResult
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ScoreRankingPlayer
import com.doublemoon1119.mahjongcraft.flow.common.observer.model.ObserverResultSendOutcome
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverAudienceSource
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverConnection
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverResultSender
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverVenueSource
import com.doublemoon1119.mahjongcraft.flow.server.observer.ObserverResultDelivery
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateUpdate
import com.doublemoon1119.mahjongcraft.flow.server.state.result.MatchResultFactSink
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.AiCharacterMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.AiCharacterSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.ResultMatchKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.ServerHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue.PresentationServerThread
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.network.ResultNameDescriptors
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.connection.ObserverConnectionRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.delivery.FakeTableStateDeliveryEnvironment
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.delivery.TableStateDelivery
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.delivery.TableStateDeliveryEnvironment
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.delivery.TableStateTicket
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationEntry
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.rules.testing.registerBundledRuleModules
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.testMatchSeed
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證結算揭曉記下名稱描述、終局事實依登記時的桌子來源取用，身分不符、桌子來源換過或沒有桌子時不送。 */
class ObserverResultPublicationTest {
    /** 真人玩家。 */
    private val hostId = Uuid.random()

    /** AI 玩家。 */
    private val aiId = Uuid.random()

    /** 對局，南家是 AI。 */
    private val game = Game(
        tableState = FakeRiichiTableStateFactory.create(
            players = listOf(FakeMahjongPlayerFactory.create(seatWind = Wind.EAST, id = hostId), FakeMahjongPlayerFactory.create(seatWind = Wind.SOUTH, id = aiId)),
            config = RiichiRuleConfig(),
        ),
        flowConfig = GameFlowConfig(),
        matchSeed = testMatchSeed(0),
        aiPlayerStrategyKeys = mapOf(aiId to "example:ai"),
    )

    /** 排定時記下的身分揭曉後記下名稱描述，下一刻送出。 */
    @Test
    fun `a reveal sends the round result on the next tick`() = runTest {
        val fixture = fixture()
        val identity = assertNotNull(fixture.publication.capture(game.id, game.matchId, game.openingGeneration, game.tableState.roundSerial))

        fixture.publication.revealDraw(identity, fixture.ticket(), game, drawRequest())
        fixture.delivery.drain()

        assertEquals(listOf("round 0"), fixture.sender.sent)
        assertNotNull(fixture.names.find(game.id, ResultMatchKey(identity.loadGeneration, game.matchId)))
    }

    /** 排定時場地已不是這一場，或產生結算的提交與目前的開局世代、局不同時不揭曉。 */
    @Test
    fun `a stale identity is not revealed`() = runTest {
        val fixture = fixture()
        val identity = assertNotNull(fixture.publication.capture(game.id, game.matchId, game.openingGeneration, game.tableState.roundSerial))
        assertNull(fixture.publication.capture(game.id, Uuid.random(), game.openingGeneration, game.tableState.roundSerial))
        val otherOpening = assertNotNull(fixture.publication.capture(game.id, game.matchId, game.openingGeneration + 1, game.tableState.roundSerial))
        val otherRound = assertNotNull(fixture.publication.capture(game.id, game.matchId, game.openingGeneration, game.tableState.roundSerial + 1))

        fixture.publication.revealDraw(null, fixture.ticket(), game, drawRequest())
        fixture.publication.revealDraw(otherOpening, fixture.ticket(), game, drawRequest())
        fixture.publication.revealDraw(otherRound, fixture.ticket(), game, drawRequest())
        fixture.delivery.drain()

        assertTrue(fixture.sender.sent.isEmpty())
        assertNull(fixture.names.find(game.id, ResultMatchKey(identity.loadGeneration, game.matchId)))
    }

    /** 排定後桌子換成同 UUID 的新桌子時，舊的揭曉不收下也不記名稱；新桌子的第一筆從序號 0 開始。 */
    @Test
    fun `a reveal through a replaced table is dropped`() = runTest {
        val fixture = fixture()
        val identity = assertNotNull(fixture.publication.capture(game.id, game.matchId, game.openingGeneration, game.tableState.roundSerial))
        val stale = fixture.ticket()
        fixture.environment.removeTable(game.id)
        fixture.environment.addTable(game.id)

        fixture.publication.revealDraw(identity, stale, game, drawRequest())
        fixture.delivery.drain()
        assertTrue(fixture.sender.sent.isEmpty())
        assertNull(fixture.names.find(game.id, ResultMatchKey(identity.loadGeneration, game.matchId)))

        fixture.publication.revealDraw(identity, fixture.ticket(), game, drawRequest())
        fixture.delivery.drain()
        assertEquals(listOf("round 0"), fixture.sender.sent)
    }

    /** 取用時收下終局事實、記下名稱描述並確認，事實離開收件匣；之後的交付只送出一次。 */
    @Test
    fun `a match result fact is taken and sent once`() = runTest {
        val fixture = fixture()
        fixture.endMatch()

        fixture.publication.drain()
        repeat(2) { fixture.delivery.drain() }

        assertEquals(listOf("match"), fixture.sender.sent)
        assertNotNull(fixture.names.find(game.id, fixture.matchKey()))
        assertNull(fixture.store.oldestPendingMatchResult(game.id))
    }

    /** 名稱描述建立失敗時照送，改用只有 AI 名單的描述。 */
    @Test
    fun `a match result is sent with default names when names fail`() = runTest {
        val fixture = fixture(names = ResultNameDescriptors { error("characters unavailable") })
        fixture.endMatch()

        fixture.publication.drain()
        fixture.delivery.drain()

        assertEquals(listOf("match"), fixture.sender.sent)
        assertEquals(emptyList(), assertNotNull(fixture.names.find(game.id, fixture.matchKey())).players)
    }

    /** 登記時場地沒有物理桌子時丟棄，之後有了桌子也不補送。 */
    @Test
    fun `a match result without a table is dropped`() = runTest {
        val fixture = fixture()
        fixture.environment.removeTable(game.id)
        fixture.endMatch()
        fixture.environment.addTable(game.id)

        fixture.publication.drain()
        repeat(2) { fixture.delivery.drain() }

        assertTrue(fixture.sender.sent.isEmpty())
        assertNull(fixture.names.find(game.id, fixture.matchKey()))
        assertNull(fixture.store.oldestPendingMatchResult(game.id))
    }

    /** 登記之後、取用之前桌子換成同 UUID 的新桌子，或工作階段改變時丟棄。 */
    @Test
    fun `a match result whose table or session changed is dropped`() = runTest {
        val replaced = fixture()
        replaced.endMatch()
        replaced.environment.removeTable(game.id)
        replaced.environment.addTable(game.id)
        replaced.publication.drain()
        replaced.delivery.drain()
        assertTrue(replaced.sender.sent.isEmpty())
        assertNull(replaced.store.oldestPendingMatchResult(game.id))

        val restarted = fixture()
        restarted.endMatch()
        restarted.environment.sessionId = Uuid.random()
        restarted.publication.drain()
        assertNull(restarted.store.oldestPendingMatchResult(game.id))
    }

    /** 取用時原始桌子正在移除：先不處理；移除回復後照常送出。 */
    @Test
    fun `a match result waits while its table is being removed`() = runTest {
        val fixture = fixture()
        fixture.endMatch()
        val removal = fixture.ticket()
        assertTrue(fixture.tables.beginRemoval(removal))

        fixture.publication.drain()
        fixture.delivery.drain()
        assertTrue(fixture.sender.sent.isEmpty())
        assertNotNull(fixture.store.oldestPendingMatchResult(game.id))

        fixture.tables.finishRemoval(removal)
        fixture.publication.drain()
        repeat(2) { fixture.delivery.drain() }
        assertEquals(listOf("match"), fixture.sender.sent)
    }

    /** 擷取本身失敗、原始桌子不明時丟棄，不改用目前的桌子。 */
    @Test
    fun `a match result without a capture is dropped`() = runTest {
        val fixture = fixture()
        fixture.store.setMatchResultFactSink(
            sink = object : MatchResultFactSink {
                override fun capture(venueId: Uuid, game: Game): Any? = error("capture failure")

                override fun available() = Unit
            },
        )
        fixture.endMatch()

        fixture.publication.drain()
        fixture.delivery.drain()

        assertTrue(fixture.sender.sent.isEmpty())
        assertNull(fixture.store.oldestPendingMatchResult(game.id))
    }

    /** 擷取後的喚醒在伺服器下一次處理工作時取用一次；排定之前不取用。 */
    @Test
    fun `a wake takes the match result on the server thread`() = runTest {
        val fixture = fixture()
        val thread = QueuedServerThread()
        fixture.endMatch()

        fixture.publication.wake(thread)
        assertEquals(1, thread.tasks.size)
        assertNotNull(fixture.store.oldestPendingMatchResult(game.id))

        thread.runAll()
        repeat(2) { fixture.delivery.drain() }
        assertEquals(listOf("match"), fixture.sender.sent)
        assertNull(fixture.store.oldestPendingMatchResult(game.id))
    }

    /**
     * 過期的喚醒不取用：
     *
     * - 排定之後換了伺服器工作階段，執行時不做事，事實留給新工作階段處理；
     * - 擷取所在的工作階段已不是目前的，或換工作階段時已清除，不排定。
     */
    @Test
    fun `a stale wake does nothing`() = runTest {
        val posted = fixture()
        val thread = QueuedServerThread()
        posted.endMatch()
        posted.publication.wake(thread)
        posted.environment.sessionId = Uuid.random()
        thread.runAll()
        assertNotNull(posted.store.oldestPendingMatchResult(game.id))

        val replaced = fixture()
        replaced.endMatch()
        replaced.environment.sessionId = Uuid.random()
        replaced.publication.wake(thread)
        val cleared = fixture()
        cleared.endMatch()
        cleared.publication.clear()
        cleared.publication.wake(thread)
        assertTrue(thread.tasks.isEmpty())
    }

    /** 取用時可以隔離的失敗留在收件匣，之後每次取用重試，恢復後只送出一次。 */
    @Test
    fun `an isolatable failure keeps the match result for a retry`() = runTest {
        val fixture = fixture()
        fixture.endMatch()
        fixture.lookups.failure = IllegalStateException("table lookup failed")

        repeat(2) {
            fixture.publication.drain()
            fixture.delivery.drain()
        }
        assertTrue(fixture.sender.sent.isEmpty())
        assertNotNull(fixture.store.oldestPendingMatchResult(game.id))

        fixture.lookups.failure = null
        fixture.publication.drain()
        repeat(2) { fixture.delivery.drain() }
        assertEquals(listOf("match"), fixture.sender.sent)
        assertNull(fixture.store.oldestPendingMatchResult(game.id))
    }

    /** 結果交付已收下、事實卻還沒確認（例如確認之前中斷）時，再次取用不重複收下、保留名稱描述並確認，只送出一次。 */
    @Test
    fun `a match result admitted before its acknowledgement is taken again once`() = runTest {
        val fixture = fixture()
        fixture.endMatch()
        val fact = fixture.store.pendingMatchResultFacts(1).single()
        val capture = assertIs<ObserverResultPublication.MatchResultCapture>(fact.attachment)
        assertTrue(fixture.delivery.admitMatch(fact, assertNotNull(capture.source)))

        fixture.publication.drain()
        repeat(2) { fixture.delivery.drain() }

        assertEquals(listOf("match"), fixture.sender.sent)
        assertNotNull(fixture.names.find(game.id, fixture.matchKey()))
        assertNull(fixture.store.oldestPendingMatchResult(game.id))
    }

    /**
     * 回房後在同一張桌子馬上開新的一場：
     *
     * - 前一場送出的名稱描述是終局當下凍結的，之後角色資料改變不影響；
     * - 前一場已不是場地目前的一場，送出後就不再保留，名稱描述一起移除；
     * - 新的一場用它自己終局當下的名稱描述。
     */
    @Test
    fun `a quick rematch keeps each match's frozen names until it is retired`() = runTest {
        var characters = mapOf(game.matchId to mapOf(aiId to AiCharacterSnapshot("example:first", null, "First")))
        val fixture = fixture(names = ResultNameDescriptors { AiCharacterMetadata(selections = emptyMap(), matches = characters) })
        fixture.endMatch()
        val firstKey = fixture.matchKey()
        val rematch = game.copy(matchId = Uuid.random(), isMatchOver = false, matchResult = null)
        fixture.store.update { state -> AuthoritativeStateUpdate(state.copy(games = state.games + (game.id to rematch)), Unit) }
        characters = mapOf(rematch.matchId to mapOf(aiId to AiCharacterSnapshot("example:second", null, "Second")))

        fixture.publication.drain()
        assertEquals(listOf("First"), assertNotNull(fixture.names.find(game.id, firstKey)).players.map { it.displayName })
        repeat(2) { fixture.delivery.drain() }
        assertEquals(listOf("match"), fixture.sender.sent)
        assertNull(fixture.names.find(game.id, firstKey), "The earlier match is retired once sent, with its names")

        fixture.endMatch()
        val secondKey = fixture.matchKey()
        fixture.publication.drain()
        repeat(2) { fixture.delivery.drain() }

        assertEquals(listOf("match", "match"), fixture.sender.sent)
        assertEquals(listOf("Second"), assertNotNull(fixture.names.find(game.id, secondKey)).players.map { it.displayName })
    }

    /**
     * 建立已登記真人連線、場地上有對局的測試環境。
     *
     * @param names 建立與保存結果名稱描述的元件。
     * @return 測試環境。
     */
    private suspend fun fixture(names: ResultNameDescriptors = ResultNameDescriptors { null }): Fixture {
        val store = AuthoritativeStateStore().apply { load(AuthoritativeStateSnapshot(games = mapOf(game.id to game))) }
        val connection = TestConnection(hostId)
        val environment = FakeTableStateDeliveryEnvironment().apply { addTable(game.id) }
        val lookups = FailingLookups(environment)
        val tables = TableStateDelivery(ImmediateDispatchers, lookups, ObserverConnectionRegistry())
        val sender = RecordingResultSender(tables)
        val delivery = ObserverResultDelivery(
            store = store,
            audience = SingleAudience(connection),
            sender = sender,
            invalidations = { false },
            listener = ResultRetentionListener(names),
        )
        delivery.register(connection, store.matchResultWatermark())
        val publication = ObserverResultPublication(
            store = store,
            delivery = delivery,
            names = names,
            tableStateDelivery = tables,
            moduleRegistry = MahjongModuleRegistryImpl().also(::registerBundledRuleModules),
            serverHolder = ServerHolder(),
            failurePolicy = ExtensionFailurePolicy.Default,
        )
        store.setMatchResultFactSink(publication)
        return Fixture(store, delivery, sender, environment, lookups, tables, names, publication, game.id)
    }

    /**
     * 一次只列出真人的流局結算請求。
     *
     * @return 流局結算請求。
     */
    private fun drawRequest() = ExhaustiveDrawSettlementPresentationRequest(
        reasonId = "mahjongcraft:exhaustive_draw",
        afterWins = false,
        earlierWinSettlements = emptyList(),
        players = listOf(
            element = ExhaustiveDrawSettlementPlayerPresentation(
                ranking = ScoreRankingPlayer(
                    playerId = hostId,
                    seatIndex = 0,
                    isAi = false,
                    previousScore = 25000,
                    currentScore = 25000,
                    previousRank = 1,
                    currentRank = 1,
                ),
                seatWind = Wind.EAST,
                handTileIds = emptyList(),
                drawnTileId = null,
                handDisclosure = ExhaustiveDrawHandDisclosure.CONCEALED,
                revealedHandTileIds = emptyList(),
                waitingTiles = emptyList(),
                statusId = null,
            ),
        ),
    )

    /**
     * 測試環境。
     *
     * @property store 權威狀態。
     * @property delivery 結果交付。
     * @property sender 記下送出的結果。
     * @property environment 桌子位置與 session。
     * @property lookups 可以讓查詢桌子位置失敗的環境。
     * @property tables 捕捉桌子來源。
     * @property names 名稱描述。
     * @property publication 受測的結果發布。
     * @property venueId 場地。
     */
    private class Fixture(
        val store: AuthoritativeStateStore,
        val delivery: ObserverResultDelivery,
        val sender: RecordingResultSender,
        val environment: FakeTableStateDeliveryEnvironment,
        val lookups: FailingLookups,
        val tables: TableStateDelivery,
        val names: ResultNameDescriptors,
        val publication: ObserverResultPublication,
        val venueId: Uuid,
    ) {
        /**
         * 捕捉目前的桌子來源。
         *
         * @return 桌子來源。
         */
        fun ticket() = checkNotNull(tables.capture(venueId))

        /**
         * 場地上這一場在目前載入代數的場次身分。
         *
         * @return 場次身分。
         */
        fun matchKey() = ResultMatchKey(store.published.value.loadGeneration, store.published.value.snapshot.games.getValue(venueId).matchId)

        /** 以一般提交讓場地上的對局終局並固定結果。 */
        suspend fun endMatch() {
            store.update { state ->
                val game = state.games.getValue(venueId)
                val result = MatchResult(
                    matchId = game.matchId,
                    players = game.tableState.players.mapIndexed { index, player ->
                        MatchResultPlayer(playerId = player.id, isAi = false, finalScore = 25000, rank = index + 1)
                    },
                )
                AuthoritativeStateUpdate(state.copy(games = state.games + (venueId to game.copy(isMatchOver = true, matchResult = result))), Unit)
            }
        }
    }

    /**
     * 一位玩家的連線。
     *
     * @property observerId 玩家。
     */
    private class TestConnection(override val observerId: Uuid) : ObserverConnection

    /**
     * 只有一條連線的受眾，該玩家看得到並能操作每個場地。
     *
     * @property connection 唯一的連線。
     */
    private class SingleAudience(private val connection: TestConnection) : ObserverAudienceSource {
        override fun trackingObserversById(): Map<Uuid, Set<Uuid>> = emptyMap()

        override fun isTracking(venueId: Uuid, observerId: Uuid): Boolean = observerId == connection.observerId

        override fun interactingObserversById(): Map<Uuid, Set<Uuid>> = emptyMap()

        override fun isInteracting(venueId: Uuid, observerId: Uuid): Boolean = observerId == connection.observerId

        override fun currentConnection(observerId: Uuid): ObserverConnection? = connection.takeIf { it.observerId == observerId }
    }

    /**
     * 依序記下送出的結果，來源仍相同時一律照送。
     *
     * @property tables 確認桌子來源。
     */
    private class RecordingResultSender(private val tables: TableStateDelivery) : ObserverResultSender {
        /** 送出的結果，局結算附序號。 */
        val sent = mutableListOf<String>()

        override fun hasSameSource(source: ObserverVenueSource): Boolean = tables.hasSameSource(source as TableStateTicket)

        override fun sendRoundResult(
            connection: ObserverConnection,
            venueId: Uuid,
            loadGeneration: Long,
            matchId: Uuid,
            sequence: Int,
            result: RoundResult,
            source: ObserverVenueSource,
            packetBudget: Int,
        ): ObserverResultSendOutcome {
            sent += "round $sequence"
            return ObserverResultSendOutcome.Sent(packets = 2)
        }

        override fun sendMatchResult(
            connection: ObserverConnection,
            venueId: Uuid,
            loadGeneration: Long,
            result: MatchResult,
            source: ObserverVenueSource,
            packetBudget: Int,
        ): ObserverResultSendOutcome {
            sent += "match"
            return ObserverResultSendOutcome.Sent(packets = 1)
        }
    }

    /**
     * 設定 [failure] 時查詢桌子位置拋出它的環境，其餘交給原本的環境。
     *
     * @property environment 原本的環境。
     */
    private class FailingLookups(private val environment: FakeTableStateDeliveryEnvironment) : TableStateDeliveryEnvironment by environment {
        /** 查詢桌子位置時拋出的失敗。null 時照常查詢。 */
        var failure: Exception? = null

        override fun locationEntry(tableId: Uuid): TableLocationEntry? {
            failure?.let { throw it }
            return environment.locationEntry(tableId)
        }
    }

    /** 記下排定的工作、由測試決定何時執行的伺服器執行緒。 */
    private class QueuedServerThread : PresentationServerThread {
        /** 排定還沒執行的工作。 */
        val tasks = ArrayDeque<Runnable>()

        override val isCurrentThread: Boolean = true

        override fun post(task: Runnable) {
            tasks += task
        }

        override fun execute(task: Runnable) = task.run()

        /** 依序執行目前排定的工作。 */
        fun runAll() {
            while (tasks.isNotEmpty()) tasks.removeFirst().run()
        }
    }

    /** 在呼叫端直接執行的排程器。 */
    private object ImmediateDispatchers : CoroutineDispatchers {
        override val default: CoroutineDispatcher = Dispatchers.Unconfined
        override val io: CoroutineDispatcher = Dispatchers.Unconfined
        override val main: CoroutineDispatcher = Dispatchers.Unconfined
        override val aiDecision: CoroutineDispatcher = Dispatchers.Unconfined
        override val aiDecisionParallelism: Int = 1
    }
}
