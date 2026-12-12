@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.network

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PlayerDecisionPhase
import com.doublemoon1119.mahjongcraft.flow.common.game.model.internal.DecisionTimeStatus
import com.doublemoon1119.mahjongcraft.flow.common.game.model.internal.PlayerAutomaticControlSnapshot
import com.doublemoon1119.mahjongcraft.flow.common.observer.model.ObserverBase
import com.doublemoon1119.mahjongcraft.flow.common.observer.model.ObserverDecisionDelivery
import com.doublemoon1119.mahjongcraft.flow.common.observer.model.ObserverView
import com.doublemoon1119.mahjongcraft.flow.common.observer.model.ObserverViewUpdate
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.RoomSnapshot
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.ObserverAutomaticControlDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.ObserverBaseDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.ObserverViewPayloadDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.toDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.rule.internal.DefaultNetworkDtoRegistries
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.logic.rules.riichi.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.logic.table.Wind
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.DecisionTimerStatusDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.ObserverDecisionDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.ObserverDecisionPayloadDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.PlayerDecisionPhaseDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ChannelDirection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ModPackets
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.PacketTransport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.PreparedPacket
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.MahjongChannels
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.ServerHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.ReadinessAnalysisDtoMapper
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.handorder.HandOrderDelivery
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.handorder.HandOrderLogs
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.MinecraftObserverConnection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.ObserverConnectionRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.player.ServerPlayerIdentityStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.RecordingServerEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeTestSupport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.FakeTableStateDeliveryEnvironment
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.TableStateDelivery
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.TableStateTicket
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.time.WorldSimulationTicks
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.PrivateHandOrder
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.PrivateHandOrderEntry
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.bundledNetworkJson
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.registerBundledNetworkDtos
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import net.minecraft.server.network.ServerGamePacketListenerImpl
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/** 驗證視圖送出器只送給玩家目前的連線、只送仍有效的桌子、只送已確定的移除，並在清掉桌子內容時忘記已送過的角色資料。 */
class ObserverViewPacketSenderTest {
    /** 記錄送給玩家的封包。 */
    private val transport = RecordingTransport()

    /** 伺服器。 */
    private val server = WorldRuntimeTestSupport.server()

    /** 目前的伺服器。 */
    private val serverHolder = ServerHolder().apply { set(server) }

    /** 桌子位置與工作階段。 */
    private val environment = FakeTableStateDeliveryEnvironment()

    /** 玩家目前的連線。 */
    private val connections = ObserverConnectionRegistry()

    /** 桌子來源的有效性。 */
    private val delivery = TableStateDelivery(ImmediateDispatchers, environment, connections)

    /** 記錄忘記角色資料的呼叫。 */
    private val characters = RecordingCharacterDelivery()

    /** 權威狀態。 */
    private val store = AuthoritativeStateStore()

    /** 手牌排列紀錄的交付。 */
    private val handOrders = HandOrderDelivery(HandOrderLogs(), store, delivery, connections, serverHolder, bundledNetworkJson()).also(connections::addListener)

    /** 伺服器 tick 事件。 */
    private val tickEvents = RecordingServerEvents()

    /** 下一個伺服器 tick 是否模擬世界。 */
    private var simulates = true

    /** 決策倒數的速率來源。 */
    private val simulationTicks = WorldSimulationTicks(
        simulatesThisTick = { simulates },
        ranThisTick = { simulates },
        timePace = { 0.5 },
        frozen = { false },
        sprinting = { false },
    ).also { it.registerEvents(tickEvents) }

    /** 受測的送出器。 */
    private val sender = ObserverViewPacketSender(
        serverHolder = serverHolder,
        tableStateDelivery = delivery,
        analysisDtoMapper = ReadinessAnalysisDtoMapper(),
        playerIdentities = PlayerIdentitySender(ServerPlayerIdentityStore(serverHolder), serverHolder, ImmediateDispatchers, bundledNetworkJson()),
        characterSnapshots = characters,
        json = bundledNetworkJson(),
        networkRegistries = DefaultNetworkDtoRegistries().apply { registerBundledNetworkDtos() },
        handOrders = handOrders,
        simulationTicks = simulationTicks,
    )

    /** 測試桌。 */
    private val tableId = Uuid.random().also(environment::addTable)

    /** 玩家。 */
    private val playerId = Uuid.random()

    /** 每個測試使用新的記錄用收送方式。 */
    @BeforeTest
    fun installTransport() {
        ModPackets.install(transport)
    }

    @Test
    fun `a new epoch reaches the current connection and forgets every sent character`() {
        val connection = join()

        assertTrue(sender.beginEpoch(connection, epoch = 3L))

        assertEquals(listOf(connection.player() to MahjongChannels.beginEpoch.channelId), transport.sent)
        assertEquals(listOf(connection.player()), characters.forgottenAll)
    }

    /** 宣告同步輪次時，手牌排列的 reset 與補送項目排在輪次封包之後、之後的視圖之前。 */
    @Test
    fun `hand order backfill follows the epoch and precedes later views`() {
        val matchId = Uuid.random()
        val game = Game(
            tableState = FakeTableStateFactory.create(
                id = tableId,
                players = listOf(
                    FakeMahjongPlayerFactory.create(id = playerId, initialSeat = Wind.EAST),
                    FakeMahjongPlayerFactory.create(id = Uuid.random(), initialSeat = Wind.SOUTH),
                ),
                config = RiichiRuleConfig(),
            ),
            flowConfig = GameFlowConfig(),
            matchId = matchId,
        )
        runBlocking { store.load(AuthoritativeStateSnapshot(games = mapOf(tableId to game))) }
        val connection = join()
        val source = checkNotNull(handOrders.capture(delivery.capture(tableId), matchId, openingGeneration = 0L))
        val entry = PrivateHandOrderEntry(effectiveAt = 0L, order = PrivateHandOrder(standing = listOf(Uuid.random()), drawnId = null, unsortedIds = emptyList()))
        handOrders.write(source, roundSerial = 0, entriesByPlayer = mapOf(playerId to listOf(entry)))

        assertTrue(sender.beginEpoch(connection, epoch = 3L))
        assertTrue(sender.send(connection, tableId, epoch = 3L, update = full(ObserverView(ObserverBase.Vacant, automaticControl = null)), source = null))

        val channels = listOf(MahjongChannels.beginEpoch, MahjongChannels.handOrderReset, MahjongChannels.handOrderEntry, MahjongChannels.observerView)
        assertEquals(channels.map { connection.player() to it.channelId }, transport.sent)
    }

    @Test
    fun `nothing is sent to a replaced connection`() {
        val old = join()
        join()

        assertFalse(sender.beginEpoch(old, epoch = 3L))
        assertFalse(sender.send(old, tableId, epoch = 3L, update = full(ObserverView(ObserverBase.Vacant, automaticControl = null)), source = null))
        assertTrue(transport.sent.isEmpty())
    }

    @Test
    fun `an empty table view forgets the table's characters so they are sent again later`() {
        val connection = join()

        assertTrue(sender.send(connection, tableId, epoch = 3L, update = full(ObserverView(ObserverBase.Vacant, automaticControl = null)), source = null))
        assertTrue(sender.send(connection, tableId, epoch = 3L, update = full(ObserverView.HIDDEN), source = null))

        assertEquals(List(2) { connection.player() to MahjongChannels.observerView.channelId }, transport.sent)
        assertEquals(List(2) { connection.player() to tableId }, characters.forgotten)
    }

    @Test
    fun `a removed table only receives hidden`() {
        val connection = join()
        environment.removeTable(tableId)

        assertFalse(sender.send(connection, tableId, epoch = 3L, update = full(ObserverView(ObserverBase.Vacant, automaticControl = null)), source = null))
        assertTrue(sender.send(connection, tableId, epoch = 3L, update = full(ObserverView.HIDDEN), source = null))

        assertEquals(listOf(connection.player() to MahjongChannels.observerView.channelId), transport.sent)
    }

    @Test
    fun `a removal reaches only the current connection and forgets the table's characters`() {
        val old = join()
        val current = join()
        val ticket = commitRemoval()

        assertTrue(runBlocking { sender.invalidateVenue(setOf(old, current), tableId, ticket.requestId) })

        assertEquals(listOf(current.player() to MahjongChannels.observerView.channelId), transport.sent)
        assertEquals(removed(), bundledNetworkJson().decodeFromString(ObserverViewPayloadDto.serializer(), transport.payloads.single()))
        assertEquals(listOf(current.player() to tableId), characters.forgotten)
    }

    /** 只開始清理、還沒確定的移除一封都不送，也不取走收件記錄。 */
    @Test
    fun `an uncommitted removal sends nothing`() {
        val recipient = join()
        val ticket = delivery.capture(tableId) ?: error("table ticket missing")
        assertTrue(delivery.sendRecorded(ticket, recipient) {})
        assertTrue(delivery.beginRemoval(ticket))
        environment.removeTable(tableId)

        assertFalse(runBlocking { sender.invalidateVenue(setOf(recipient), tableId, ticket.requestId) })
        assertTrue(transport.sent.isEmpty())
    }

    /**
     * 確定移除後同 ID 重新登記，舊移除仍送給收過舊內容的玩家；新登記之後才收件的玩家不在舊移除的收件者中，留給新登記的移除。
     */
    @Test
    fun `a committed removal is sent after the same ID is registered again`() {
        val oldRecipient = join()
        val newRecipient = join(Uuid.random())
        val old = delivery.capture(tableId) ?: error("table ticket missing")
        assertTrue(delivery.sendRecorded(old, oldRecipient) {})
        commitRemoval(old)
        environment.addTable(tableId)
        val replacement = delivery.capture(tableId) ?: error("table ticket missing")
        assertTrue(delivery.sendRecorded(replacement, newRecipient) {})

        assertTrue(runBlocking { sender.invalidateVenue(emptySet(), tableId, old.requestId) })
        assertSentRemovalTo(oldRecipient)

        delivery.settleRemoval(old)
        transport.sent.clear()
        commitRemoval(replacement)
        assertTrue(runBlocking { sender.invalidateVenue(emptySet(), tableId, replacement.requestId) })
        assertSentRemovalTo(newRecipient)
    }

    /**
     * 舊移除取得票據後在交付鎖前等待，期間同 ID 的新來源登記並確定移除：舊移除恢復後一封都不送，新來源的移除接手舊移除的收件者，
     * 而且只送一次。
     */
    @Test
    fun `a removal superseded while waiting for the delivery lock sends nothing`() = runBlocking {
        val recipient = join()
        val old = delivery.capture(tableId) ?: error("table ticket missing")
        assertTrue(delivery.sendRecorded(old, recipient) {})
        commitRemoval(old)
        val otherTableId = Uuid.random().also(environment::addTable)
        val other = delivery.capture(otherTableId) ?: error("table ticket missing")
        val release = CompletableDeferred<Unit>()
        val holder = launch(start = CoroutineStart.UNDISPATCHED) {
            delivery.prepareAndSend<Unit>(
                ticket = other,
                prepare = {
                    release.await()
                    null
                },
                send = {},
            )
        }
        val oldDelivery = async(start = CoroutineStart.UNDISPATCHED) { sender.invalidateVenue(setOf(recipient), tableId, old.requestId) }

        environment.addTable(tableId)
        val replacement = commitRemoval()
        release.complete(Unit)
        holder.join()

        assertFalse(oldDelivery.await())
        assertTrue(transport.sent.isEmpty())
        assertTrue(sender.invalidateVenue(emptySet(), tableId, replacement.requestId))
        assertSentRemovalTo(recipient)
    }

    /** 角色外觀送出時記下收件連線，即使之後的視圖沒送成，桌子移除仍通知這條連線。 */
    @Test
    fun `a character snapshot alone records its recipient for the removal`() {
        runOnServerThread()
        val connection = join()
        val source = sender.captureSource(tableId) ?: error("table ticket missing")
        characters.authorized = true
        transport.failChannel = MahjongChannels.observerView.channelId

        assertFailsWith<IllegalStateException> {
            sender.send(connection, tableId, epoch = 3L, update = full(ObserverView(ObserverBase.Room(room()), automaticControl = null)), source = source)
        }
        val (characterRecipient, characterTableId) = characters.sent.single()
        assertSame(connection.player(), characterRecipient)
        assertEquals(tableId, characterTableId)

        transport.failChannel = null
        transport.sent.clear()
        val ticket = commitRemoval()
        assertTrue(runBlocking { sender.invalidateVenue(emptySet(), tableId, ticket.requestId) })
        assertSentRemovalTo(connection)
    }

    /** 角色資料與來源不一致時不送視圖。 */
    @Test
    fun `an unauthorized character snapshot withholds the view`() {
        runOnServerThread()
        val connection = join()
        val source = sender.captureSource(tableId) ?: error("table ticket missing")
        characters.authorized = false

        assertFalse(sender.send(connection, tableId, epoch = 3L, update = full(ObserverView(ObserverBase.Room(room()), automaticControl = null)), source = source))

        assertTrue(transport.sent.none { it.second == MahjongChannels.observerView.channelId })
    }

    @Test
    fun `an automatic control update alone carries no table content and keeps the characters`() {
        val connection = join()
        val snapshot = PlayerAutomaticControlSnapshot(
            gameId = tableId,
            matchId = Uuid.random(),
            ruleModuleId = "mahjongcraft:riichi",
            revision = 2L,
            supportedControlIds = setOf("mahjongcraft:auto_win"),
            enabledControlIds = emptySet(),
        )
        val view = ObserverView(ObserverBase.Vacant, automaticControl = snapshot)

        assertTrue(sender.send(connection, tableId, epoch = 3L, update = ObserverViewUpdate(view, includesBase = false, includesAutomaticControl = true), source = null))

        val payload = bundledNetworkJson().decodeFromString(ObserverViewPayloadDto.serializer(), transport.payloads.single())
        assertEquals(ObserverViewPayloadDto(tableId.toString(), 3L, base = null, automaticControl = ObserverAutomaticControlDto.Active(snapshot.toDto())), payload)
        assertEquals(emptyList(), characters.forgotten)
    }

    /** 倒數速率取送出當下的值：世界模擬時是刻速換算的速率，暫停時為 0，剩餘時間照送。 */
    @Test
    fun `a decision carries the countdown pace at sending`() {
        val connection = join()
        val remaining = DecisionTimeStatus(baseRemaining = 4.seconds, reserveRemaining = 20.seconds, isTimedOut = false)
        val paces = listOf(true, false, true).map { simulating ->
            simulates = simulating
            tickEvents.fire("tickStart", server)
            transport.payloads.clear()
            val source = sender.captureSource(tableId) ?: error("table ticket missing")
            assertTrue(sender.sendDecision(connection, tableId, epoch = 3L, decision = ObserverDecisionDelivery.Active(PlayerDecisionPhase.OWN_TURN, remaining, prompt = null), source = source))
            val payload = bundledNetworkJson().decodeFromString(ObserverDecisionPayloadDto.serializer(), transport.payloads.single())
            val status = (payload.decision as ObserverDecisionDto.Active).status
            assertEquals(4.seconds, status.baseRemaining)
            status.pace
        }

        assertEquals(listOf(0.5, 0.0, 0.5), paces)
    }

    @Test
    fun `a decision is sent with its source and its recipient receives the later removal`() {
        val connection = join()
        val source = sender.captureSource(tableId) ?: error("table ticket missing")
        val remaining = DecisionTimeStatus(baseRemaining = 4.seconds, reserveRemaining = 20.seconds, isTimedOut = false)

        assertTrue(sender.sendDecision(connection, tableId, epoch = 3L, decision = ObserverDecisionDelivery.Active(PlayerDecisionPhase.OWN_TURN, remaining, prompt = null), source = source))

        val payload = bundledNetworkJson().decodeFromString(ObserverDecisionPayloadDto.serializer(), transport.payloads.single())
        val expected = ObserverDecisionDto.Active(DecisionTimerStatusDto(PlayerDecisionPhaseDto.OWN_TURN, 4.seconds, 20.seconds, pace = 1.0, prompt = null))
        assertEquals(ObserverDecisionPayloadDto(tableId.toString(), 3L, expected), payload)
        val ticket = commitRemoval()
        assertTrue(runBlocking { sender.invalidateVenue(emptySet(), tableId, ticket.requestId) })
        assertEquals(
            expected = listOf(MahjongChannels.observerDecision.channelId, MahjongChannels.observerView.channelId).map { connection.player() to it },
            actual = transport.sent,
        )
    }

    @Test
    fun `a removal that fails before a recorded recipient reaches it on the retry`() {
        val recorded = join()
        val captured = join(Uuid.random())
        val source = sender.captureSource(tableId) ?: error("table ticket missing")
        assertTrue(sender.sendDecision(recorded, tableId, epoch = 3L, decision = ObserverDecisionDelivery.None, source = source))
        val ticket = commitRemoval()
        transport.sent.clear()
        transport.failNextTo = captured.player()

        assertFailsWith<IllegalStateException> { runBlocking { sender.invalidateVenue(setOf(captured), tableId, ticket.requestId) } }
        assertTrue(runBlocking { sender.invalidateVenue(setOf(captured), tableId, ticket.requestId) })

        // 測試用玩家的實體編號相同，以身分比較收件者。
        val removedTo = transport.sent.filter { it.second == MahjongChannels.observerView.channelId }.map { it.first }
        assertEquals(listOf(true, true), listOf(captured, recorded).map { connection -> removedTo.any { it === connection.player() } })
    }

    @Test
    fun `a decision for a replaced source or connection is not sent`() {
        val old = join()
        val stale = sender.captureSource(tableId) ?: error("table ticket missing")
        environment.removeTable(tableId)
        environment.addTable(tableId)
        val current = join()

        assertFalse(sender.sendDecision(current, tableId, epoch = 3L, decision = ObserverDecisionDelivery.None, source = stale))
        val fresh = sender.captureSource(tableId) ?: error("table ticket missing")
        assertFalse(sender.sendDecision(old, tableId, epoch = 3L, decision = ObserverDecisionDelivery.None, source = fresh))
        assertTrue(transport.sent.isEmpty())
    }

    /**
     * 開始清理目前的桌子、刪除位置並確定移除，與清理成功時的順序相同。
     *
     * @param ticket 要移除的來源。預設為目前的來源。
     * @return 已確定的移除。
     */
    private fun commitRemoval(ticket: TableStateTicket = delivery.capture(tableId) ?: error("table ticket missing")): TableStateTicket {
        assertTrue(delivery.beginRemoval(ticket))
        environment.removeTable(tableId)
        assertTrue(delivery.commitRemoval(ticket))
        return ticket
    }

    /** 測試桌的移除。 */
    private fun removed() = ObserverViewPayloadDto(tableId.toString(), epoch = null, base = ObserverBaseDto.Removed, automaticControl = null)

    /** 確認只送出一封移除，收件者是 [connection] 目前的玩家。測試用玩家彼此相等，以身分比較。 */
    private fun assertSentRemovalTo(connection: MinecraftObserverConnection) {
        assertSame(connection.player(), transport.sent.single().first)
        assertEquals(MahjongChannels.observerView.channelId, transport.sent.single().second)
        assertEquals(removed(), bundledNetworkJson().decodeFromString(ObserverViewPayloadDto.serializer(), transport.payloads.last()))
    }

    /** 讓目前的測試執行緒成為伺服器主執行緒；房間與對局內容只在主執行緒送出。 */
    private fun runOnServerThread() {
        WorldRuntimeTestSupport.put(server, MinecraftServer::class.java, "serverThread", Thread.currentThread())
    }

    /** 本人旁觀、只有一位 AI 的房間。房內沒有真人，送出時不需要解析玩家名稱。 */
    private fun room(): RoomSnapshot {
        val aiId = Uuid.random()
        return RoomSnapshot(
            id = tableId,
            hostId = aiId,
            gameConfig = GameConfig(RiichiRuleConfig()),
            playerIds = listOf(aiId),
            readyPlayerIds = listOf(aiId),
            aiPlayerIds = listOf(aiId),
            canStart = false,
            isHost = false,
            isInRoom = false,
        )
    }

    /** 送出全部元件的視圖。 */
    private fun full(view: ObserverView): ObserverViewUpdate = ObserverViewUpdate(view, includesBase = true, includesAutomaticControl = true)

    /** 讓玩家以新的連線加入，取代先前的連線。 */
    private fun join(id: Uuid = playerId): MinecraftObserverConnection {
        val player = WorldRuntimeTestSupport.player(id, server)
        val listener = WorldRuntimeTestSupport.connect(player, server)
        return MinecraftObserverConnection(listener, id).also(connections::connect)
    }

    /** 連線建立時的玩家。 */
    private fun MinecraftObserverConnection.player(): ServerPlayer = listener.player

    /** 記錄角色資料的送出與忘記。 */
    private class RecordingCharacterDelivery : AiCharacterSnapshotDelivery {
        /** 送出角色資料時回傳的結果。 */
        var authorized = true

        /** 送出角色資料的玩家與桌子。 */
        val sent = mutableListOf<Pair<ServerPlayer, Uuid>>()

        /** 忘記單桌角色資料的玩家與桌子。 */
        val forgotten = mutableListOf<Pair<ServerPlayer, Uuid>>()

        /** 忘記全部角色資料的玩家。 */
        val forgottenAll = mutableListOf<ServerPlayer>()

        override fun sendAuthorized(player: ServerPlayer, tableId: Uuid, source: Any): Boolean {
            if (authorized) sent += player to tableId
            return authorized
        }

        override fun forget(player: ServerPlayer, tableId: Uuid) {
            forgotten += player to tableId
        }

        override fun forgetAll(player: ServerPlayer) {
            forgottenAll += player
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

    /** 只記錄送給玩家的封包。 */
    private class RecordingTransport : PacketTransport {
        /** 依送出順序記錄的收件玩家與頻道。 */
        val sent = mutableListOf<Pair<ServerPlayer, ResourceLocation>>()

        /** 依送出順序記錄的封包內容。 */
        val payloads = mutableListOf<String>()

        /** 下一次送給這位玩家時丟出例外。 */
        var failNextTo: ServerPlayer? = null

        /** 送到這個頻道時丟出例外。 */
        var failChannel: ResourceLocation? = null

        override fun declareChannel(channelId: ResourceLocation, direction: ChannelDirection) = Unit

        override fun prepare(channelId: ResourceLocation, buf: FriendlyByteBuf): PreparedPacket = PreparedPacket(channelId, buf)

        override fun isAvailable(player: ServerPlayer, channelId: ResourceLocation): Boolean = true

        override fun dispatch(player: ServerPlayer, packet: PreparedPacket) = record(player, packet.channelId, packet.native as FriendlyByteBuf)

        /**
         * 依測試設定模擬送出失敗，並記下成功處理的收件玩家與頻道。
         *
         * @param player 收件玩家。
         * @param channelId 頻道識別碼。
         * @param buf 封包內容。
         */
        private fun record(player: ServerPlayer, channelId: ResourceLocation, buf: FriendlyByteBuf) {
            if (failNextTo === player) {
                failNextTo = null
                throw IllegalStateException("send")
            }
            check(channelId != failChannel) { "send" }
            sent += player to channelId
            payloads += buf.readUtf()
        }

        override fun registerServerReceiver(
            channelId: ResourceLocation,
            receiver: (MinecraftServer, ServerGamePacketListenerImpl, FriendlyByteBuf) -> Unit,
        ) = error("Not used in these tests")
    }
}
