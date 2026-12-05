@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.repository.GameSnapshotRepositoryImpl
import com.doublemoon1119.mahjongcraft.flow.network.dto.command.toDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.GameUpdatePayloadDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.rule.internal.DefaultNetworkDtoRegistries
import com.doublemoon1119.mahjongcraft.flow.network.dto.snapshot.toDto
import com.doublemoon1119.mahjongcraft.flow.persistence.format.history.replay.ReplayPresentationNotes
import com.doublemoon1119.mahjongcraft.flow.server.game.policy.GameVisibilityPolicyImpl
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.module.internal.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.rules.riichi.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.logic.table.Wind
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftServerConfigState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ChannelDirection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ModPackets
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.PacketTransport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.ServerHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history.HistoryOutboxWriter
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history.HistoryRetentionCoordinator
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.MinecraftObserverConnection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.ObserverConnectionRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeTestSupport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.FakeTableStateDeliveryEnvironment
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.TableStateDelivery
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.TableStateDeliveryEnvironment
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.TableLocationEntry
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.TableLocationRegistry
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.bundledNetworkJson
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.bundledPersistenceRegistries
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.registerBundledNetworkDtos
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.registerBundledRuleModules
import com.doublemoon1119.mahjongcraft.testing.flow.common.concurrency.TestCoroutineDispatchers
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import net.minecraft.server.network.ServerGamePacketListenerImpl
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** [GameEventPublisherImpl] 的對局結束發布測試。 */
class GameEventPublisherImplTest {
    /** 記錄送給玩家的封包。 */
    private val transport = RecordingTransport()

    /** 伺服器。 */
    private val server = WorldRuntimeTestSupport.server()

    /** 目前伺服器。 */
    private val serverHolder = ServerHolder().apply { set(server) }

    /** 權威狀態。 */
    private val store = AuthoritativeStateStore()

    /** 歷史場次記錄。 */
    private val writer = historyWriter(store)

    /** 桌子位置與工作階段。 */
    private val environment = FakeTableStateDeliveryEnvironment()

    /** 可在取票時插入變化的交付環境。 */
    private val hookedEnvironment = HookedEnvironment(environment)

    /** 玩家目前的連線。 */
    private val connections = ObserverConnectionRegistry()

    /** 桌況交付。 */
    private val delivery = TableStateDelivery(TestCoroutineDispatchers(), hookedEnvironment, connections)

    /** 已登記的對局快照。 */
    private val snapshots = GameSnapshotRepositoryImpl()

    /** 與正式同步相同的裁切政策。 */
    private val visibilityPolicy = GameVisibilityPolicyImpl(
        moduleRegistry = MahjongModuleRegistryImpl().apply { registerBundledRuleModules() },
        componentRegistry = bundledCoreExtensionRegistries().componentRegistry,
    )

    /** 規則擴充資料的線路轉換。 */
    private val networkRegistries = DefaultNetworkDtoRegistries().apply { registerBundledNetworkDtos() }

    /** 受測發布器。 */
    private val publisher = GameEventPublisherImpl(
        gameSnapshotRepository = snapshots,
        visibilityPolicy = visibilityPolicy,
        tableStateDelivery = delivery,
        connections = connections,
        authoritativeStateStore = store,
        serverHolder = serverHolder,
        historyWriter = writer,
        json = bundledNetworkJson(),
        networkRegistries = networkRegistries,
    )

    /** 東家。 */
    private val hostId = Uuid.random()

    /** 南家。 */
    private val otherId = Uuid.random()

    /** 每個測試使用新的記錄用收送方式。 */
    @BeforeTest
    fun installTransport() {
        ModPackets.install(transport)
    }

    /** 結束的那一場送給有快照的在場玩家，內容屬於那一場，並記下收件連線與場次。 */
    @Test
    fun `the ended match is sent to seated players with its own content`() = runTest {
        val ended = twoPlayerGame(isMatchOver = true, otherIsAi = true)
        val connection = start(ended)
        val revision = store.state.value.gameRevisions.getValue(ended.id)

        publisher.publishMatchEnded(gameId = ended.id, matchId = ended.matchId, seatedPlayerIds = listOf(hostId, otherId), actorId = hostId)

        val payload = transport.payloads.single()
        assertEquals(listOf(connection.listener.player), transport.sent)
        assertEquals(ended.matchId.toString(), payload.historyMatchId)
        assertEquals(revision, payload.revision)
        assertEquals(ended.id.toString(), payload.gameId)
        assertEquals(hostId.toString(), payload.actorId)
        assertEquals(GameAction.MatchEnded.toDto(networkRegistries), payload.action)
        assertEquals(visibilityPolicy.snapshotFor(ended, hostId).toDto(networkRegistries), payload.snapshot)
        assertEquals(listOf(otherId.toString()), payload.aiPlayerIds)
        assertEquals(setOf(hostId, otherId), writer.recentEndedMatch(ended.matchId)?.participantIds)
        assertEquals(setOf(connection), delivery.takeRecordedRecipients(delivery.capture(ended.id) ?: error("ticket missing")))
    }

    /** 桌況交付被拒絕時，對局結束的參與者證據仍依權威狀態記下。 */
    @Test
    fun `ended match evidence is remembered even when delivery is rejected`() = runTest {
        val ended = twoPlayerGame(isMatchOver = true)
        start(ended)
        environment.sessionId = null

        publisher.publishMatchEnded(gameId = ended.id, matchId = ended.matchId, seatedPlayerIds = listOf(hostId, otherId), actorId = hostId)

        assertTrue(transport.sent.isEmpty())
        assertEquals(setOf(hostId, otherId), writer.recentEndedMatch(ended.matchId)?.participantIds)
    }

    /** 場地上的對局已不是結束狀態（例如已開新的一場）時，不記下場次，也不送出。 */
    @Test
    fun `a game that is not over is neither remembered nor published`() = runTest {
        val next = twoPlayerGame(isMatchOver = false)
        start(next)

        publisher.publishMatchEnded(gameId = next.id, matchId = next.matchId, seatedPlayerIds = listOf(hostId, otherId), actorId = hostId)

        assertTrue(transport.sent.isEmpty())
        assertNull(writer.recentEndedMatch(next.matchId))
    }

    /** 同一張桌子上另一場也已結束的對局，不會被當成這次發布的場次。 */
    @Test
    fun `another ended match at the same table is not published`() = runTest {
        val other = twoPlayerGame(isMatchOver = true)
        start(other)
        val expected = Uuid.random()

        publisher.publishMatchEnded(gameId = other.id, matchId = expected, seatedPlayerIds = listOf(hostId, otherId), actorId = hostId)

        assertTrue(transport.sent.isEmpty())
        assertNull(writer.recentEndedMatch(other.matchId))
    }

    /** 讀到結束的場次之後、取得桌子來源之前，桌子被清理並由新來源以同一個 ID 開新的一場時，舊的結束不經新來源送出。 */
    @Test
    fun `an end is not sent through a source registered after its match was removed`() = runTest {
        val ended = twoPlayerGame(isMatchOver = true)
        start(ended)
        val replacement = ended.copy(matchId = Uuid.random(), isMatchOver = false, matchEndReasonId = null)
        hookedEnvironment.beforeLocationRead = {
            runBlocking { store.load(AuthoritativeStateSnapshot(games = mapOf(replacement.id to replacement))) }
            environment.removeTable(ended.id)
            environment.addTable(ended.id)
        }

        publisher.publishMatchEnded(gameId = ended.id, matchId = ended.matchId, seatedPlayerIds = listOf(hostId, otherId), actorId = hostId)

        assertTrue(transport.sent.isEmpty())
        assertEquals(emptySet(), delivery.takeRecordedRecipients(delivery.capture(ended.id) ?: error("ticket missing")))
    }

    /**
     * 讓 [game] 成為權威對局、登記桌子位置，並讓東家以目前連線持有這場對局的快照。南家不在線。
     *
     * @param game 場地上的對局。
     * @return 東家的連線。
     */
    private suspend fun start(game: Game): MinecraftObserverConnection {
        store.load(AuthoritativeStateSnapshot(games = mapOf(game.id to game)))
        environment.addTable(game.id)
        snapshots.setSnapshot(hostId, visibilityPolicy.snapshotFor(game, hostId))
        val player = WorldRuntimeTestSupport.player(hostId, server)
        val listener = WorldRuntimeTestSupport.connect(player, server)
        return MinecraftObserverConnection(listener, hostId).also(connections::connect)
    }

    /**
     * 建立東家與南家的測試對局。
     *
     * @param isMatchOver 整場是否已結束。
     * @param otherIsAi 南家是否改由 AI 操作。
     * @return 測試對局。
     */
    private fun twoPlayerGame(isMatchOver: Boolean, otherIsAi: Boolean = false): Game = Game(
        tableState = FakeTableStateFactory.create(
            players = listOf(
                FakeMahjongPlayerFactory.create(seatWind = Wind.EAST, id = hostId),
                FakeMahjongPlayerFactory.create(seatWind = Wind.SOUTH, id = otherId),
            ),
            config = RiichiRuleConfig(),
        ),
        flowConfig = GameConfig(RiichiRuleConfig()).flowConfig,
        hostId = hostId,
        isMatchOver = isMatchOver,
        matchEndReasonId = if (isMatchOver) "test:completed" else null,
        aiPlayerStrategyKeys = if (otherIsAi) mapOf(otherId to "mahjongcraft:random") else emptyMap(),
    )

    /**
     * 建立未附加資料庫的歷史 writer。
     *
     * @param store 權威歷史來源。
     * @return 受測 writer。
     */
    private fun historyWriter(store: AuthoritativeStateStore): HistoryOutboxWriter = HistoryOutboxWriter(
        store = store,
        registries = bundledPersistenceRegistries(),
        moduleRegistry = MahjongModuleRegistryImpl(),
        locations = TableLocationRegistry(),
        presentationNotes = ReplayPresentationNotes.NONE,
        configState = MinecraftServerConfigState(),
        retentionCoordinator = HistoryRetentionCoordinator(),
        dispatchers = TestCoroutineDispatchers(),
    )

    /**
     * 讀取位置前先執行一次指定動作的交付環境。
     *
     * @property delegate 實際的環境。
     */
    private class HookedEnvironment(private val delegate: FakeTableStateDeliveryEnvironment) : TableStateDeliveryEnvironment by delegate {
        /** 下一次讀取位置前執行一次的動作。 */
        var beforeLocationRead: (() -> Unit)? = null

        override fun locationEntry(tableId: Uuid): TableLocationEntry? {
            beforeLocationRead?.also { beforeLocationRead = null }?.invoke()
            return delegate.locationEntry(tableId)
        }
    }

    /** 記錄送給玩家的對局更新。 */
    private class RecordingTransport : PacketTransport {
        /** 依送出順序記錄的收件玩家。 */
        val sent = mutableListOf<ServerPlayer>()

        /** 依送出順序記錄的對局更新。 */
        val payloads = mutableListOf<GameUpdatePayloadDto>()

        override fun declareChannel(channelId: ResourceLocation, direction: ChannelDirection) = Unit

        override fun sendToPlayer(player: ServerPlayer, channelId: ResourceLocation, buf: FriendlyByteBuf) {
            sent += player
            payloads += bundledNetworkJson().decodeFromString(GameUpdatePayloadDto.serializer(), buf.readUtf())
        }

        override fun registerServerReceiver(
            channelId: ResourceLocation,
            receiver: (MinecraftServer, ServerGamePacketListenerImpl, FriendlyByteBuf) -> Unit,
        ) = error("Not used in these tests")
    }
}
