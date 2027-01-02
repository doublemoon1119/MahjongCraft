package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.network

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.PlayerDecisionTimer
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverAudienceSource
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverConnection
import com.doublemoon1119.mahjongcraft.flow.server.game.analysis.SpectatorHandAnalysisPolicy
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.ActiveDecisionTimer
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.DecisionTimerSamples
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GameDecisionAuthorityResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.VenueDecisionTimers
import com.doublemoon1119.mahjongcraft.flow.server.game.policy.GameVisibilityPolicyImpl
import com.doublemoon1119.mahjongcraft.flow.server.game.policy.HandReadinessVisibilityPolicy
import com.doublemoon1119.mahjongcraft.flow.server.observer.DefaultObserverViewProjector
import com.doublemoon1119.mahjongcraft.flow.server.observer.ObserverViewReplicator
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.DefaultNetworkDtoRegistries
import com.doublemoon1119.mahjongcraft.format.protocol.message.BeginEpochPayloadDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.ObserverBaseDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.ObserverViewPayloadDto
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ChannelDirection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ModPackets
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.PacketTransport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.PreparedPacket
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.MahjongChannels
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.ServerHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.decision.ReadinessAnalysisDtoMapper
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.handorder.HandOrderDelivery
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.handorder.HandOrderLogs
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.NoTimerSampleSource
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.ZeroMonotonicClock
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.connection.MinecraftObserverConnection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.connection.ObserverConnectionRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.promptlessDecisionProjector
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.player.ServerPlayerIdentityStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeTestSupport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.delivery.FakeTableStateDeliveryEnvironment
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.delivery.TableStateDelivery
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.time.WorldSimulationTicks
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.emptyServerServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.handorder.HandOrderEntryPayloadDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.handorder.HandOrderResetPayloadDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.handorder.PrivateHandOrder
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.handorder.PrivateHandOrderEntry
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.rules.testing.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.rules.testing.bundledNetworkJson
import com.doublemoon1119.mahjongcraft.rules.testing.registerBundledNetworkDtos
import com.doublemoon1119.mahjongcraft.rules.testing.registerBundledRuleModules
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeHandFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import com.mojang.authlib.GameProfile
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import net.minecraft.server.network.ServerGamePacketListenerImpl
import net.minecraft.world.entity.player.Player
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTime
import kotlin.uuid.Uuid
import kotlin.uuid.toJavaUuid

/**
 * 多位玩家在同一個 tick 重新連線時，以正式的同步、送出與手牌排列交付補齊桌況的封包量與用時。
 *
 * - 每位玩家在宣告同步輪次的那一輪，依序收到同步輪次、自己紀錄的開頭、全部項目與對局視圖，不需要等之後的 tick。
 * - 紀錄開頭與項目的內容與寫入的紀錄相同，序號從 0 起連續。
 * - 重連前的連線與同一 tick 內被取代的連線收不到任何封包。
 * - 莊家在對局視圖之後收到自己的計時決策。
 * - 先跑一輪不量測的重連暖機。量測結果以 `MEASURE` 開頭的行寫到標準輸出，用時只記錄不斷言。
 * - 測試玩家沒有名稱，量測不含視圖前的玩家名稱封包。
 */
class ObserverCatchUpCostTest {
    /** 記錄送出的封包。 */
    private val transport = CountingTransport()

    /** 伺服器。測試執行緒當作它的主執行緒，讓正式的送出端照主執行緒的條件送出；沒有玩家名稱快取。 */
    private val server = WorldRuntimeTestSupport.server().also { server ->
        WorldRuntimeTestSupport.put(server, MinecraftServer::class.java, "serverThread", Thread.currentThread())
        WorldRuntimeTestSupport.put(server, MinecraftServer::class.java, "services", emptyServerServices())
    }

    /** 目前的伺服器。 */
    private val serverHolder = ServerHolder().apply { set(server) }

    /** 桌子位置與工作階段。 */
    private val environment = FakeTableStateDeliveryEnvironment()

    /** 玩家目前的連線。 */
    private val connections = ObserverConnectionRegistry()

    /** 桌子來源的有效性與收件記錄。 */
    private val delivery = TableStateDelivery(ImmediateDispatchers, environment, connections)

    /** 線路序列化設定。 */
    private val networkJson = bundledNetworkJson()

    /** 權威狀態。 */
    private val store = AuthoritativeStateStore()

    /** 手牌排列紀錄。 */
    private val logs = HandOrderLogs()

    /** 手牌排列紀錄的交付。 */
    private val handOrders = HandOrderDelivery(logs, store, delivery, connections, serverHolder, networkJson).also(connections::addListener)

    /** 內建規則。 */
    private val modules = MahjongModuleRegistryImpl().also(::registerBundledRuleModules)

    /** 內建規則的觀看政策。 */
    private val visibility = GameVisibilityPolicyImpl(modules, componentRegistry = bundledCoreExtensionRegistries().componentRegistry)

    /** 測試桌。 */
    private val venueId = Uuid.random().also(environment::addTable)

    /** 入座的四位真人。 */
    private val playerIds = List(PLAYER_COUNT) { Uuid.random() }

    /** 場次。 */
    private val matchId = Uuid.random()

    /** 決策計時器。 */
    private val timers = NoTimerSampleSource()

    /** 每個連線加入時的玩家。 */
    private val joinedPlayers = mutableMapOf<MinecraftObserverConnection, ServerPlayer>()

    /** 受測的同步：四位真人都看得到測試桌。 */
    private val replicator = ObserverViewReplicator(
        store = store,
        projector = DefaultObserverViewProjector(
            visibilityPolicy = visibility,
            handReadinessVisibilityPolicy = HandReadinessVisibilityPolicy(moduleRegistry = modules, visibilityPolicy = visibility),
            spectatorHandAnalysisPolicy = SpectatorHandAnalysisPolicy(
                moduleRegistry = modules,
                visibilityPolicy = visibility,
                componentRegistry = bundledCoreExtensionRegistries().componentRegistry,
            ),
            moduleRegistry = modules,
            failurePolicy = ExtensionFailurePolicy.Default,
            failureListener = { _, _, failure -> throw AssertionError("Unexpected degraded projection", failure) },
        ),
        decisionProjector = promptlessDecisionProjector(),
        timerSource = timers,
        clock = ZeroMonotonicClock,
        audience = TableAudience(),
        sender = ObserverViewPacketSender(
            serverHolder = serverHolder,
            tableStateDelivery = delivery,
            analysisDtoMapper = ReadinessAnalysisDtoMapper(),
            playerIdentities = PlayerIdentitySender(ServerPlayerIdentityStore(serverHolder), serverHolder, ImmediateDispatchers, networkJson),
            characterSnapshots = AuthorizedCharacters,
            json = networkJson,
            networkRegistries = DefaultNetworkDtoRegistries().also(::registerBundledNetworkDtos),
            handOrders = handOrders,
            simulationTicks = WorldSimulationTicks(),
        ),
    )

    /** 安裝記錄用的封包收送方式，讓測試桌開始一場對局，並開始計時莊家的出牌。 */
    @BeforeTest
    fun setUp() {
        ModPackets.install(transport)
        val game = game()
        runBlocking { store.load(AuthoritativeStateSnapshot(games = mapOf(venueId to game))) }
        val dealerId = playerIds.first()
        val timer = ActiveDecisionTimer(
            decision = checkNotNull(GameDecisionAuthorityResolver().resolve(game)[dealerId]) { "The dealer has no timed decision" },
            timer = PlayerDecisionTimer(playerId = dealerId, startedAt = Duration.ZERO, baseDuration = 10.seconds, reserveAtStart = 20.seconds),
            loadGeneration = store.published.value.loadGeneration,
        )
        timers.samples.value = DecisionTimerSamples(
            clearGeneration = 0L,
            venues = mapOf(venueId to VenueDecisionTimers(version = 1L, timers = mapOf(dealerId to timer))),
            removedVersions = emptyMap(),
            absentVersion = 0L,
        )
    }

    /** 短紀錄：四人同時重連，各自在宣告的那一輪補齊。 */
    @Test
    fun `players reconnecting in the same tick catch up within the announcing round`() {
        measureReconnect(entriesPerPlayer = SHORT_ENTRIES)
    }

    /** 紀錄很長時仍在宣告的那一輪補齊，量測用時隨紀錄量的變化。 */
    @Test
    fun `a long log still catches up within the announcing round`() {
        measureReconnect(entriesPerPlayer = LONG_ENTRIES)
    }

    /**
     * 先讓四位玩家連線並同步、寫入紀錄，暖機一輪重連後，全部在同一個 tick 重新連線，第一位再換一次連線，然後跑一輪同步與一次交付。
     *
     * @param entriesPerPlayer 每位玩家的紀錄項目數。
     */
    private fun measureReconnect(entriesPerPlayer: Int) = runBlocking {
        val initial = playerIds.map(::join)
        initial.forEach(replicator::requestInitialization)
        replicator.replicate()
        val source = checkNotNull(handOrders.capture(delivery.capture(venueId), matchId, openingGeneration = 0L))
        val written = playerIds.associateWith { entries(entriesPerPlayer) }
        handOrders.write(source, roundSerial = 0, entriesByPlayer = written)
        val warmedUp = playerIds.map(::join)
        warmedUp.forEach(replicator::requestInitialization)
        replicator.replicate()
        handOrders.tick(now = 0L)
        transport.sent.clear()

        val reconnected = playerIds.map(::join)
        val current = listOf(join(playerIds.first())) + reconnected.drop(1)
        (reconnected + current).forEach(replicator::requestInitialization)
        val replication = measureTime { replicator.replicate() }
        val sentByReplication = transport.sent.size
        val tick = measureTime { handOrders.tick(now = 0L) }

        assertEquals(sentByReplication, transport.sent.size, "The next tick has nothing left to send")
        val earlier = (initial + warmedUp + reconnected.first()).map { it.player() }
        assertTrue(transport.sent.none { sent -> earlier.any { it === sent.player } }, "Earlier connections receive nothing")
        val logId = checkNotNull(logs[venueId]).logId.toString()
        playerIds.zip(current).forEach { (id, connection) -> checkCatchUp(connection, checkNotNull(written[id]), logId) }
        val dealerPackets = packetsTo(current.first())
        val firstGame = dealerPackets.indexOfFirst(::isGameView)
        assertTrue(dealerPackets.drop(firstGame + 1).any { it.channelId == MahjongChannels.observerDecision.channelId }, "The dealer receives its decision after the game")
        report(entriesPerPlayer, current, replication, tick)
    }

    /**
     * 檢查一個連線依序收到同步輪次、紀錄開頭、全部項目與對局視圖，且內容與寫入的紀錄相同。
     *
     * @param connection 玩家目前的連線。
     * @param written 寫入這位玩家的紀錄項目。
     * @param logId 寫入的紀錄的識別碼。
     */
    private fun checkCatchUp(connection: MinecraftObserverConnection, written: List<PrivateHandOrderEntry>, logId: String) {
        val packets = packetsTo(connection)
        val channels = packets.map { it.channelId }
        val epochAt = channels.indexOf(MahjongChannels.beginEpoch.channelId)
        val resetAt = channels.indexOf(MahjongChannels.handOrderReset.channelId)
        val entryIndexes = channels.indices.filter { channels[it] == MahjongChannels.handOrderEntry.channelId }
        val gameAt = packets.indexOfFirst(::isGameView)
        assertEquals(1, channels.count { it == MahjongChannels.beginEpoch.channelId }, "One epoch")
        assertEquals(1, channels.count { it == MahjongChannels.handOrderReset.channelId }, "One reset")
        assertTrue(epochAt in 0 until resetAt, "The epoch precedes the reset")
        assertTrue(entryIndexes.all { it > resetAt } && gameAt > (entryIndexes.lastOrNull() ?: resetAt), "The entries follow the reset and precede the game")
        val epoch = networkJson.decodeFromString(BeginEpochPayloadDto.serializer(), packets[epochAt].body).epoch
        val reset = networkJson.decodeFromString(HandOrderResetPayloadDto.serializer(), packets[resetAt].body)
        assertEquals(
            expected = HandOrderResetPayloadDto(venueId.toString(), epoch, matchId.toString(), openingGeneration = 0L, logId, firstSequence = 0L, backfill = true),
            actual = reset,
        )
        val expected = written.mapIndexed { index, entry ->
            HandOrderEntryPayloadDto(
                venueId = venueId.toString(),
                epoch = epoch,
                logId = logId,
                sequence = index.toLong(),
                effectiveGameTime = entry.effectiveAt,
                standingTileIds = entry.order.standing.map { it?.toString() },
                drawnTileId = entry.order.drawnId?.toString(),
                unsortedTileIds = entry.order.unsortedIds.map(Uuid::toString),
            )
        }
        assertEquals(expected, entryIndexes.map { networkJson.decodeFromString(HandOrderEntryPayloadDto.serializer(), packets[it].body) })
    }

    /**
     * 送給一個連線的封包，依送出順序。
     *
     * @param connection 連線。
     * @return 封包。
     */
    private fun packetsTo(connection: MinecraftObserverConnection): List<SentPacket> = transport.sent.filter { it.player === connection.player() }

    /**
     * 封包是否是帶對局的視圖。
     *
     * @param packet 封包。
     * @return 是對局視圖時為 true。
     */
    private fun isGameView(packet: SentPacket): Boolean = packet.channelId == MahjongChannels.observerView.channelId &&
        networkJson.decodeFromString(ObserverViewPayloadDto.serializer(), packet.body).base is ObserverBaseDto.Game

    /**
     * 輸出量測結果。
     *
     * @param entriesPerPlayer 每位玩家的紀錄項目數。
     * @param current 各玩家目前的連線。
     * @param replication 同步一輪的用時。
     * @param tick 之後一次交付的用時。
     */
    private fun report(entriesPerPlayer: Int, current: List<MinecraftObserverConnection>, replication: Duration, tick: Duration) {
        current.forEachIndexed { seat, connection ->
            val packets = packetsTo(connection)
            val byChannel = packets.groupingBy { it.channelId.path }.eachCount()
            println("MEASURE entries=$entriesPerPlayer seat=$seat packets=${packets.size} bytes=${packets.sumOf { it.bytes }} channels=$byChannel")
        }
        val decisionOrder = transport.sent.withIndex().filter { it.value.channelId == MahjongChannels.observerDecision.channelId }.map { it.index }
        val firstGames = current.map { connection -> transport.sent.indexOfFirst { it.player === connection.player() && isGameView(it) } }
        println("MEASURE entries=$entriesPerPlayer total=${transport.sent.size} firstGameIndexes=$firstGames decisionIndexes=$decisionOrder replicate=$replication tick=$tick")
    }

    /**
     * 讓玩家以新的連線加入，取代先前的連線。玩家沒有名稱，所以視圖前不送名稱封包。
     *
     * @param id 玩家。
     * @return 新連線。
     */
    private fun join(id: Uuid): MinecraftObserverConnection {
        val player = WorldRuntimeTestSupport.player(id, server)
        WorldRuntimeTestSupport.put(player, Player::class.java, "gameProfile", GameProfile(id.toJavaUuid(), ""))
        return MinecraftObserverConnection(WorldRuntimeTestSupport.connect(player, server), id).also { connection ->
            connections.connect(connection)
            joinedPlayers[connection] = player
        }
    }

    /**
     * 連線加入時的玩家。連線被取代後仍可查。
     *
     * @return 玩家。
     */
    private fun MinecraftObserverConnection.player(): ServerPlayer = joinedPlayers.getValue(this)

    /**
     * 測試桌的對局：四位真人入座，莊家剛摸牌。
     *
     * @return 對局。
     */
    private fun game(): Game = Game(
        tableState = FakeRiichiTableStateFactory.create(
            id = venueId,
            players = playerIds.zip(Wind.entries) { id, wind ->
                val hand = if (wind == Wind.EAST) FakeHandFactory.create(lastDrawn = Tile.Honor.East) else Hand()
                FakeMahjongPlayerFactory.create(id = id, initialSeat = wind, hand = hand)
            },
            config = RiichiRuleConfig(),
        ),
        flowConfig = GameFlowConfig(),
        matchId = matchId,
    )

    /**
     * 一位玩家的紀錄項目。
     *
     * @param count 項目數。
     * @return 依生效時間排列的項目。
     */
    private fun entries(count: Int): List<PrivateHandOrderEntry> = List(count) { index ->
        PrivateHandOrderEntry(effectiveAt = index.toLong(), order = PrivateHandOrder(standing = List(HAND_SIZE) { Uuid.random() }, drawnId = Uuid.random(), unsortedIds = emptyList()))
    }

    /** 四位真人都追蹤測試桌的可見範圍；連線查詢交給連線登記處。 */
    private inner class TableAudience : ObserverAudienceSource {
        override fun trackingObserversById(): Map<Uuid, Set<Uuid>> = mapOf(venueId to playerIds.toSet())

        override fun isTracking(venueId: Uuid, observerId: Uuid): Boolean = venueId == this@ObserverCatchUpCostTest.venueId && observerId in playerIds

        override fun interactingObserversById(): Map<Uuid, Set<Uuid>> = emptyMap()

        override fun isInteracting(venueId: Uuid, observerId: Uuid): Boolean = false

        override fun currentConnection(observerId: Uuid): ObserverConnection? = connections.current(observerId)
    }

    /** 一律允許送出角色資料、不記錄任何狀態的角色資料交付。 */
    private object AuthorizedCharacters : AiCharacterSnapshotDelivery {
        override fun sendAuthorized(player: ServerPlayer, tableId: Uuid, source: Any): Boolean = true

        override fun forget(player: ServerPlayer, tableId: Uuid) = Unit

        override fun forgetAll(player: ServerPlayer) = Unit
    }

    /** 在呼叫端直接執行的排程器。 */
    private object ImmediateDispatchers : CoroutineDispatchers {
        override val default: CoroutineDispatcher = Dispatchers.Unconfined
        override val io: CoroutineDispatcher = Dispatchers.Unconfined
        override val main: CoroutineDispatcher = Dispatchers.Unconfined
        override val aiDecision: CoroutineDispatcher = Dispatchers.Unconfined
        override val aiDecisionParallelism: Int = 1
    }

    /**
     * 一份送出的封包。
     *
     * @property player 收件玩家。
     * @property channelId 頻道。
     * @property body 封包內容。
     * @property bytes 封包內容的位元組數。
     */
    private class SentPacket(val player: ServerPlayer, val channelId: Identifier, val body: String, val bytes: Int)

    /** 依送出順序記錄送給玩家的封包。 */
    private class CountingTransport : PacketTransport {
        /** 送出的封包。 */
        val sent = mutableListOf<SentPacket>()

        override fun declareChannel(channelId: Identifier, direction: ChannelDirection) = Unit

        override fun prepare(channelId: Identifier, buf: FriendlyByteBuf): PreparedPacket = PreparedPacket(channelId, buf)

        override fun isAvailable(player: ServerPlayer, channelId: Identifier): Boolean = true

        override fun dispatch(player: ServerPlayer, packet: PreparedPacket) = record(player, packet.channelId, packet.native as FriendlyByteBuf)

        /**
         * 記下收件玩家、頻道、讀出的文字與讀取前的位元組數。
         *
         * @param player 收件玩家。
         * @param channelId 頻道識別碼。
         * @param buf 封包內容。
         */
        private fun record(player: ServerPlayer, channelId: Identifier, buf: FriendlyByteBuf) {
            val bytes = buf.readableBytes()
            sent += SentPacket(player, channelId, buf.readUtf(), bytes)
        }

        override fun registerServerReceiver(
            channelId: Identifier,
            receiver: (MinecraftServer, ServerGamePacketListenerImpl, FriendlyByteBuf) -> Unit,
        ) = error("Not used in these tests")
    }

    private companion object {
        /** 入座的真人數。 */
        const val PLAYER_COUNT = 4

        /** 量測用的短紀錄項目數。 */
        const val SHORT_ENTRIES = 40

        /** 量測用的長紀錄。 */
        const val LONG_ENTRIES = 400

        /** 每個項目的立牌數。 */
        const val HAND_SIZE = 13
    }
}
