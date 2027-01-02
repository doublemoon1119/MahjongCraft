package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.network

import com.doublemoon1119.mahjongcraft.flow.client.game.ClientDecisionTimerStateStore
import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.PlayerDecisionTimer
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverAudienceSource
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverConnection
import com.doublemoon1119.mahjongcraft.flow.common.time.MonotonicClock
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
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.ObserverDecisionDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.ObserverDecisionPayloadDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientDecisionPromptStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientDecisionReceiver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientMahjongStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ChannelDirection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ModPackets
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.PacketTransport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.PreparedPacket
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.MahjongChannels
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.ServerHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.GameAdvanceRotation
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.decision.DecisionTickProcessor
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.decision.ReadinessAnalysisDtoMapper
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.handorder.HandOrderDelivery
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.handorder.HandOrderLogs
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.NoTimerSampleSource
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.connection.MinecraftObserverConnection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.connection.ObserverConnectionRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.promptlessDecisionProjector
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.player.ServerPlayerIdentityStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.RecordingServerEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeTestSupport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.delivery.FakeTableStateDeliveryEnvironment
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.delivery.TableStateDelivery
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.time.TickMonotonicClock
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.time.WorldSimulationTicks
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.emptyServerServices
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import net.minecraft.server.network.ServerGamePacketListenerImpl
import net.minecraft.world.entity.player.Player
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid
import kotlin.uuid.toJavaUuid

/**
 * 以正式的世界模擬 tick、遊戲時間、校正要求、同步與送出端，驗證送到客戶端的決策倒數跟著世界模擬：
 *
 * - 凍結時立即送出停住的倒數，剩餘時間是凍結當下的時間。
 * - 凍結中每一步單步都送出停住的倒數，剩餘時間已扣掉這一步；連續的單步每一步都送，不因內容相近而略過。
 * - 凍結期間重新連線收到停住的倒數。
 * - 解除凍結時送出恢復的倒數，剩餘時間是解除那一刻遊戲時間前進之後的時間。
 */
class DecisionCountdownDeliveryTest {
    /** 記錄送出的封包。 */
    private val transport = RecordingTransport()

    /** 伺服器。測試執行緒當作它的主執行緒，讓正式的送出端照主執行緒的條件送出。 */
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

    /** 內建規則。 */
    private val modules = MahjongModuleRegistryImpl().also(::registerBundledRuleModules)

    /** 內建規則的觀看政策。 */
    private val visibility = GameVisibilityPolicyImpl(modules, componentRegistry = bundledCoreExtensionRegistries().componentRegistry)

    /** 測試桌。 */
    private val venueId = Uuid.random().also(environment::addTable)

    /** 入座的四位真人，第一位是莊家。 */
    private val playerIds = List(PLAYER_COUNT) { Uuid.random() }

    /** 決策計時器。 */
    private val timers = NoTimerSampleSource()

    /** 伺服器 tick 事件。 */
    private val events = RecordingServerEvents()

    /** 即將開始的 tick 是否模擬世界。 */
    private var simulates = true

    /** 世界是否凍結，不論是否正在單步。 */
    private var frozen = false

    /** 世界模擬的 tick。 */
    private val ticks = WorldSimulationTicks(
        simulatesThisTick = { simulates },
        ranThisTick = { simulates },
        timePace = { 1.0 },
        frozen = { frozen },
        sprinting = { false },
    )

    /** 遊戲時間。 */
    private val clock = TickMonotonicClock()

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
        clock = clock,
        audience = TableAudience(),
        sender = ObserverViewPacketSender(
            serverHolder = serverHolder,
            tableStateDelivery = delivery,
            analysisDtoMapper = ReadinessAnalysisDtoMapper(),
            playerIdentities = PlayerIdentitySender(ServerPlayerIdentityStore(serverHolder), serverHolder, ImmediateDispatchers, networkJson),
            characterSnapshots = AuthorizedCharacters,
            json = networkJson,
            networkRegistries = DefaultNetworkDtoRegistries().also(::registerBundledNetworkDtos),
            handOrders = HandOrderDelivery(HandOrderLogs(), store, delivery, connections, serverHolder, networkJson),
            simulationTicks = ticks,
        ),
    )

    /** 與決策計時排程相同的校正要求，校正在呼叫端直接執行。 */
    private val processor = DecisionTickProcessor(
        rotation = GameAdvanceRotation(TICKS_PER_CYCLE),
        launch = { block -> CoroutineScope(Dispatchers.Unconfined).launch { block() } },
        listGames = { emptyList() },
        processTable = {},
        globalWork = {},
        correctionWork = { replicator.correctAll() },
    )

    /** 安裝記錄用的封包收送方式，讓測試桌開始一場對局並開始計時莊家的出牌，再依世界執行環境的順序登記 tick。 */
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
        ticks.registerEvents(events)
        clock.registerEvents(ticks)
        ticks.onCountdownChanged { processor.requestCorrection() }
        events.onServerTickEnd { processor.tickGlobal() }
    }

    /** 凍結、連續兩步單步、凍結中重新連線與解除凍結，每一次都送出正確的剩餘時間與速率。 */
    @Test
    fun `the countdown follows freezing, each step, a rejoin and resuming`() = runBlocking {
        val dealer = join(playerIds.first())
        replicator.requestInitialization(dealer)
        replicator.replicate()
        tick(times = 2)
        assertEquals(listOf(Sample(10.seconds, 1.0)), countdowns(dealer))

        frozen = true
        simulates = false
        tick(times = 4)
        assertEquals(Sample(10.seconds - TICK * 2, 0.0), countdowns(dealer).drop(1).single(), "Freezing holds the countdown at once")

        simulates = true
        tick(times = 2)
        simulates = false
        tick(times = 3)
        assertEquals(
            expected = listOf(Sample(10.seconds - TICK * 3, 0.0), Sample(10.seconds - TICK * 4, 0.0)),
            actual = countdowns(dealer).drop(2),
            message = "Every step is sent held after its tick",
        )

        val rejoined = join(playerIds.first())
        replicator.requestInitialization(rejoined)
        replicator.replicate()
        assertEquals(listOf(Sample(10.seconds - TICK * 4, 0.0)), countdowns(rejoined), "A rejoin while frozen receives the held countdown")

        frozen = false
        simulates = true
        tick()
        assertEquals(listOf(Sample(10.seconds - TICK * 5, 1.0)), countdowns(rejoined).drop(1), "Resuming sends the running countdown after the tick")
    }

    /**
     * 用戶端依送達順序套用倒數：
     *
     * - 凍結中同一條連線重新同步，沿用同一輪次、重送停住的倒數；之後的單步照樣送達。
     * - 換成新連線之後，舊連線那一輪的倒數不能取代新一輪停住的倒數。
     */
    @Test
    fun `the client keeps the held countdown across a resync and a newer sync`() = runBlocking {
        val dealer = join(playerIds.first())
        replicator.requestInitialization(dealer)
        replicator.replicate()
        tick(times = 2)
        frozen = true
        simulates = false
        tick(times = 2)

        val sentBeforeResync = transport.sent.size
        replicator.requestInitialization(dealer)
        replicator.replicate()
        assertEquals(listOf(Sample(10.seconds - TICK * 2, 0.0)), countdowns(dealer, from = sentBeforeResync), "A resync resends the held countdown")
        simulates = true
        tick()
        simulates = false
        tick(times = 2)
        val client = ClientModel()
        sentTo(dealer).forEach(client::receive)
        assertEquals(Sample(10.seconds - TICK * 3, 0.0), client.countdown(), "The client holds the stepped countdown")

        val rejoined = join(playerIds.first())
        replicator.requestInitialization(rejoined)
        replicator.replicate()
        sentTo(rejoined).forEach(client::receive)
        sentTo(dealer).first { it.channelId == MahjongChannels.observerDecision.channelId }.let(client::receive)
        assertEquals(Sample(10.seconds - TICK * 3, 0.0), client.countdown(), "A countdown from the replaced sync does not replace the hold")
    }

    /**
     * 送給一個連線的封包，依送出順序。
     *
     * @param connection 連線。
     * @return 封包。
     */
    private fun sentTo(connection: MinecraftObserverConnection): List<SentPacket> = transport.sent.filter { it.player === connection.listener.player }

    /** 觸發伺服器 tick 的開始與結束。 */
    private fun tick(times: Int = 1) = repeat(times) {
        events.fire("tickStart", server)
        events.fire("tickEnd", server)
    }

    /**
     * 送給一個連線的決策倒數，依送出順序。
     *
     * @param connection 連線。
     * @param from 從第幾個送出的封包開始。
     * @return 剩餘的基本思考時間與速率。
     */
    private fun countdowns(connection: MinecraftObserverConnection, from: Int = 0): List<Sample> = transport.sent
        .drop(from)
        .filter { it.player === connection.listener.player && it.channelId == MahjongChannels.observerDecision.channelId }
        .map { sent ->
            val status = (networkJson.decodeFromString(ObserverDecisionPayloadDto.serializer(), sent.body).decision as ObserverDecisionDto.Active).status
            Sample(status.baseRemaining, status.pace)
        }

    /**
     * 讓玩家以新的連線加入，取代先前的連線。
     *
     * @param id 玩家。
     * @return 新連線。
     */
    private fun join(id: Uuid): MinecraftObserverConnection {
        val player = WorldRuntimeTestSupport.player(id, server)
        WorldRuntimeTestSupport.put(player, Player::class.java, "gameProfile", GameProfile(id.toJavaUuid(), ""))
        return MinecraftObserverConnection(WorldRuntimeTestSupport.connect(player, server), id).also(connections::connect)
    }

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
    )

    /** 用戶端的同步輪次與決策倒數，照正式的接收方式套用封包。 */
    private inner class ClientModel {
        /** 同步輪次。 */
        private val state = ClientMahjongStateStore(DefaultNetworkDtoRegistries().also(::registerBundledNetworkDtos))

        /** 決策倒數。 */
        private val timers = ClientDecisionTimerStateStore(
            clock = object : MonotonicClock {
                override fun now(): Duration = Duration.ZERO
            },
        )

        /** 決策提示。 */
        private val prompts = ClientDecisionPromptStore()

        /** 決策狀態的接收。 */
        private val decisions = ClientDecisionReceiver(currentEpoch = { state.currentEpoch }, timers = timers, prompts = prompts)

        /**
         * 套用一個封包：開始新的同步輪次時清掉倒數與提示；決策狀態交給正式的接收。
         *
         * @param sent 送出的封包。
         */
        fun receive(sent: SentPacket) {
            when (sent.channelId) {
                MahjongChannels.beginEpoch.channelId -> {
                    if (state.beginEpoch(networkJson.decodeFromString(BeginEpochPayloadDto.serializer(), sent.body).epoch) != null) {
                        timers.clear()
                        prompts.clear()
                    }
                }
                MahjongChannels.observerDecision.channelId -> decisions.receive(networkJson.decodeFromString(ObserverDecisionPayloadDto.serializer(), sent.body))
            }
        }

        /** @return 目前持有的倒數；沒有時為 null。 */
        fun countdown(): Sample? = timers.state?.let { Sample(it.baseRemainingAtSync, it.pace) }
    }

    /**
     * 客戶端收到的一次倒數。
     *
     * @property baseRemaining 剩餘的基本思考時間。
     * @property pace 倒數速率。
     */
    private data class Sample(val baseRemaining: Duration, val pace: Double)

    /** 四位真人都追蹤測試桌的可見範圍；連線查詢交給連線登記處。 */
    private inner class TableAudience : ObserverAudienceSource {
        override fun trackingObserversById(): Map<Uuid, Set<Uuid>> = mapOf(venueId to playerIds.toSet())

        override fun isTracking(venueId: Uuid, observerId: Uuid): Boolean = venueId == this@DecisionCountdownDeliveryTest.venueId && observerId in playerIds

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
     */
    private class SentPacket(val player: ServerPlayer, val channelId: Identifier, val body: String)

    /** 依送出順序記錄送給玩家的封包。 */
    private class RecordingTransport : PacketTransport {
        /** 送出的封包。 */
        val sent = mutableListOf<SentPacket>()

        override fun declareChannel(channelId: Identifier, direction: ChannelDirection) = Unit

        override fun prepare(channelId: Identifier, buf: FriendlyByteBuf): PreparedPacket = PreparedPacket(channelId, buf)

        override fun isAvailable(player: ServerPlayer, channelId: Identifier): Boolean = true

        override fun dispatch(player: ServerPlayer, packet: PreparedPacket) {
            sent += SentPacket(player, packet.channelId, (packet.native as FriendlyByteBuf).readUtf())
        }

        override fun registerServerReceiver(
            channelId: Identifier,
            receiver: (MinecraftServer, ServerGamePacketListenerImpl, FriendlyByteBuf) -> Unit,
        ) = error("Not used in these tests")
    }

    private companion object {
        /** 入座的真人數。 */
        const val PLAYER_COUNT = 4

        /** 校正要求與定期處理的週期 tick 數。 */
        const val TICKS_PER_CYCLE = 20

        /** 一個世界模擬的 tick 的遊戲時間。 */
        val TICK = 50.milliseconds
    }
}
