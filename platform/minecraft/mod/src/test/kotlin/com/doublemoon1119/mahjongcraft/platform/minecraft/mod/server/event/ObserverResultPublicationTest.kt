package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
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
import com.doublemoon1119.mahjongcraft.logic.module.internal.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.rules.riichi.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.logic.table.Wind
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.ResultMatchKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.network.ResultNameDescriptors
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.ObserverConnectionRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.FakeTableStateDeliveryEnvironment
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.TableStateDelivery
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.registerBundledRuleModules
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.testMatchSeed
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證結算揭曉與終局公告在同一次呼叫內記下名稱描述並送出，身分不符、桌子來源換過或沒有桌子時什麼都不做。 */
class ObserverResultPublicationTest {
    /** 真人玩家。 */
    private val hostId = Uuid.random()

    /** 對局。 */
    private val game = Game(
        tableState = FakeTableStateFactory.create(
            players = listOf(FakeMahjongPlayerFactory.create(seatWind = Wind.EAST, id = hostId), FakeMahjongPlayerFactory.create(seatWind = Wind.SOUTH)),
            config = RiichiRuleConfig(),
        ),
        flowConfig = GameFlowConfig(),
        matchSeed = testMatchSeed(0),
    )

    /** 排定時記下的身分揭曉後，同一次呼叫內記下名稱描述並送出。 */
    @Test
    fun `a reveal sends the round result at once`() = runTest {
        val fixture = fixture()
        val identity = assertNotNull(fixture.publication.capture(game.id, game.matchId, game.openingGeneration, game.tableState.roundSerial))

        fixture.publication.revealDraw(identity, fixture.ticket(), game, drawRequest())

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
        assertTrue(fixture.sender.sent.isEmpty())
        assertNull(fixture.names.find(game.id, ResultMatchKey(identity.loadGeneration, game.matchId)))

        fixture.publication.revealDraw(identity, fixture.ticket(), game, drawRequest())
        assertEquals(listOf("round 0"), fixture.sender.sent)
    }

    /** 終局公告在同一次呼叫內送出並記下名稱描述。 */
    @Test
    fun `an announcement sends the match result at once`() = runTest {
        val fixture = fixture()
        fixture.endMatch()

        fixture.publication.announce(game.id, game.matchId)

        assertEquals(listOf("match"), fixture.sender.sent)
        assertNotNull(fixture.names.find(game.id, ResultMatchKey(fixture.store.published.value.loadGeneration, game.matchId)))
    }

    /** 場地沒有物理桌子時不公告，之後有了桌子也不補送。 */
    @Test
    fun `an announcement without a table is skipped`() = runTest {
        val fixture = fixture()
        fixture.endMatch()
        fixture.environment.removeTable(game.id)

        fixture.publication.announce(game.id, game.matchId)
        fixture.environment.addTable(game.id)
        fixture.delivery.deliver(game.id)

        assertTrue(fixture.sender.sent.isEmpty())
        assertNull(fixture.names.find(game.id, ResultMatchKey(fixture.store.published.value.loadGeneration, game.matchId)))
    }

    /**
     * 建立已登記真人連線、場地上有對局的測試環境。
     *
     * @return 測試環境。
     */
    private suspend fun fixture(): Fixture {
        val store = AuthoritativeStateStore().apply { load(AuthoritativeStateSnapshot(games = mapOf(game.id to game))) }
        val connection = TestConnection(hostId)
        val sender = RecordingResultSender()
        val delivery = ObserverResultDelivery(store = store, audience = SingleAudience(connection), sender = sender, invalidations = { false })
        delivery.register(connection)
        val environment = FakeTableStateDeliveryEnvironment().apply { addTable(game.id) }
        val tables = TableStateDelivery(ImmediateDispatchers, environment, ObserverConnectionRegistry())
        val names = ResultNameDescriptors { null }
        val publication = ObserverResultPublication(
            store = store,
            delivery = delivery,
            names = names,
            tableStateDelivery = tables,
            moduleRegistry = MahjongModuleRegistryImpl().apply { registerBundledRuleModules() },
            dispatchers = ImmediateDispatchers,
        )
        return Fixture(store, delivery, sender, environment, tables, names, publication, game.id)
    }

    /**
     * 一次只列出真人的流局結算請求。
     *
     * @return 流局結算請求。
     */
    private fun drawRequest() = ExhaustiveDrawSettlementPresentationRequest(
        reasonId = "mahjongcraft:exhaustive_draw",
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

    /** 依序記下送出的結果，一律照送。 */
    private class RecordingResultSender : ObserverResultSender {
        /** 送出的結果，局結算附序號。 */
        val sent = mutableListOf<String>()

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

    /** 在呼叫端直接執行的排程器。 */
    private object ImmediateDispatchers : CoroutineDispatchers {
        override val default: CoroutineDispatcher = Dispatchers.Unconfined
        override val io: CoroutineDispatcher = Dispatchers.Unconfined
        override val main: CoroutineDispatcher = Dispatchers.Unconfined
        override val aiDecision: CoroutineDispatcher = Dispatchers.Unconfined
        override val aiDecisionParallelism: Int = 1
    }
}
