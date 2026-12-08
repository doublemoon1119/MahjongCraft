@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.network

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.flow.common.error.internal.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.model.MatchResult
import com.doublemoon1119.mahjongcraft.flow.common.game.model.MatchResultPlayer
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoundResult
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoundResultKind
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ScoreRankingPlayer
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ScoreRankingPresentation
import com.doublemoon1119.mahjongcraft.flow.common.observer.model.ObserverResultSendOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ChannelDirection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ModPackets
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.PacketTransport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.PreparedPacket
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.MahjongChannels
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.ResultMatchKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.ServerHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.MinecraftObserverConnection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.ObserverConnectionRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeTestSupport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.FakeTableStateDeliveryEnvironment
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.TableStateDelivery
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.TableStateTicket
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.bundledNetworkJson
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import net.minecraft.server.network.ServerGamePacketListenerImpl
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證結果送出端先建立所有封包再依序送出，並依建立、前段、正文、頻道與預算的情況回報正確的結果與封包數。 */
class ObserverResultPacketSenderTest {
    /** 依腳本失敗的收送方式。 */
    private val transport = ScriptedTransport()

    /** 伺服器。 */
    private val server = WorldRuntimeTestSupport.server()

    /** 桌子位置與工作階段。 */
    private val environment = FakeTableStateDeliveryEnvironment()

    /** 玩家目前的連線。 */
    private val connections = ObserverConnectionRegistry()

    /** 桌子來源的有效性。 */
    private val delivery = TableStateDelivery(ImmediateDispatchers, environment, connections)

    /** 各場的名稱描述。 */
    private val names = ResultNameDescriptors { null }

    /** 受測的送出端。 */
    private val sender = ObserverResultPacketSender(
        serverHolder = ServerHolder().apply { set(server) },
        tableStateDelivery = delivery,
        names = names,
        json = bundledNetworkJson(),
        failurePolicy = ExtensionFailurePolicy.Default,
    )

    /** 測試桌，也是場地。 */
    private val tableId = Uuid.random()

    /** 場次。 */
    private val matchId = Uuid.random()

    /** 玩家。 */
    private val playerId = Uuid.random()

    /** 每個測試使用新的收送方式。 */
    @BeforeTest
    fun installTransport() {
        ModPackets.install(transport)
    }

    @Test
    fun `a failed prepare after an earlier one succeeded sends nothing and the retry sends each packet once`() {
        val (connection, ticket) = setUp()
        transport.failPrepareAt = 1

        assertEquals(ObserverResultSendOutcome.Deferred(packets = 0), sendRound(connection, ticket))
        assertEquals(listOf(identityChannel), transport.prepared)
        assertTrue(transport.dispatched.isEmpty())

        assertEquals(ObserverResultSendOutcome.Sent(packets = 2), sendRound(connection, ticket))
        assertEquals(listOf(identityChannel, roundChannel), transport.dispatched)
    }

    @Test
    fun `a failure while building the packets sends nothing and is retried`() {
        val (connection, ticket) = setUp()
        transport.failAvailability = true

        assertEquals(ObserverResultSendOutcome.Deferred(packets = 0), sendRound(connection, ticket))
        assertTrue(transport.dispatched.isEmpty())
        assertEquals(ObserverResultSendOutcome.Sent(packets = 2), sendRound(connection, ticket))
    }

    @Test
    fun `a failed names packet is counted, holds the body and is sent again on retry`() {
        val (connection, ticket) = setUp()
        names.pin(tableId, match, ResultNameDescriptors.withoutCharacters(emptyList()))
        transport.failDispatch += namesChannel

        assertEquals(ObserverResultSendOutcome.Deferred(packets = 1), sendFinal(connection, ticket))
        assertEquals(ObserverResultSendOutcome.Sent(packets = 2), sendFinal(connection, ticket))
        assertEquals(listOf(namesChannel, namesChannel, matchChannel), transport.dispatched)
        assertEquals(1, transport.chatMessages)
    }

    @Test
    fun `a failed round identity holds the body`() {
        val (connection, ticket) = setUp()
        transport.failDispatch += identityChannel

        assertEquals(ObserverResultSendOutcome.Deferred(packets = 1), sendRound(connection, ticket))
        assertEquals(listOf(identityChannel), transport.dispatched)
        assertEquals(0, transport.chatMessages)
    }

    @Test
    fun `a body that fails after the native send is reported sent and its names are not sent again`() {
        val (connection, ticket) = setUp()
        names.pin(tableId, match, ResultNameDescriptors.withoutCharacters(emptyList()))
        transport.failDispatch += roundChannel

        assertEquals(ObserverResultSendOutcome.Sent(packets = 3), sendRound(connection, ticket))
        assertEquals(ObserverResultSendOutcome.Sent(packets = 1), sendFinal(connection, ticket))
        assertEquals(listOf(namesChannel, identityChannel, roundChannel, matchChannel), transport.dispatched)
    }

    @Test
    fun `an unavailable channel sends nothing of the result`() {
        val (connection, ticket) = setUp()
        transport.unavailable += identityChannel

        assertEquals(ObserverResultSendOutcome.Sent(packets = 0), sendRound(connection, ticket))
        assertTrue(transport.prepared.isEmpty())
        assertTrue(transport.dispatched.isEmpty())
    }

    @Test
    fun `a result short of packets sends nothing`() {
        val (connection, ticket) = setUp()
        names.pin(tableId, match, ResultNameDescriptors.withoutCharacters(emptyList()))

        assertEquals(ObserverResultSendOutcome.BudgetShort, sendRound(connection, ticket, packetBudget = 2))
        assertTrue(transport.dispatched.isEmpty())
        assertEquals(ObserverResultSendOutcome.Sent(packets = 3), sendRound(connection, ticket, packetBudget = 3))
    }

    @Test
    fun `a source being removed defers and a replaced source skips`() {
        val (connection, ticket) = setUp()
        assertTrue(delivery.beginRemoval(ticket))

        assertEquals(ObserverResultSendOutcome.Deferred(packets = 0), sendRound(connection, ticket))
        environment.removeTable(tableId)
        environment.addTable(tableId)
        assertEquals(ObserverResultSendOutcome.Skipped, sendRound(connection, ticket))
        assertTrue(transport.dispatched.isEmpty())
    }

    @Test
    fun `a failure that cannot be isolated propagates`() {
        val (connection, ticket) = setUp()
        transport.fatalPrepare = true

        assertFailsWith<AssertionError> { sendRound(connection, ticket) }
    }

    /** 結果所屬的場次身分。 */
    private val match = ResultMatchKey(LOAD_GENERATION, matchId)

    /** 名稱描述頻道。 */
    private val namesChannel get() = MahjongChannels.resultNames.channelId

    /** 局結算身分頻道。 */
    private val identityChannel get() = MahjongChannels.roundResultIdentity.channelId

    /** 局結算正文頻道。 */
    private val roundChannel get() = MahjongChannels.roundResult.channelId

    /** 終局結果頻道。 */
    private val matchChannel get() = MahjongChannels.matchResult.channelId

    /** 建立測試桌與玩家目前的連線。 */
    private fun setUp(): Pair<MinecraftObserverConnection, TableStateTicket> {
        val entry = environment.addTable(tableId)
        val player = WorldRuntimeTestSupport.player(playerId, server)
        val connection = MinecraftObserverConnection(WorldRuntimeTestSupport.connect(player, server), playerId).also(connections::connect)
        return connection to checkNotNull(delivery.ticketFor(entry))
    }

    /** 送出一筆局結算。 */
    private fun sendRound(connection: MinecraftObserverConnection, ticket: TableStateTicket, packetBudget: Int = BUDGET): ObserverResultSendOutcome = sender.sendRoundResult(
        connection = connection,
        venueId = tableId,
        loadGeneration = LOAD_GENERATION,
        matchId = matchId,
        sequence = 0,
        result = RoundResult(
            ruleModuleId = "test:rule",
            outcomeId = "test:outcome",
            kind = RoundResultKind.WIN,
            roundContinues = false,
            ranking = ScoreRankingPresentation(
                players = listOf(
                    ScoreRankingPlayer(
                        playerId = playerId,
                        seatIndex = 0,
                        isAi = false,
                        previousScore = 0,
                        currentScore = 0,
                        previousRank = 1,
                        currentRank = 1,
                    ),
                ),
            ),
        ),
        source = ticket,
        packetBudget = packetBudget,
    )

    /** 送出這一場的終局結果。 */
    private fun sendFinal(connection: MinecraftObserverConnection, ticket: TableStateTicket): ObserverResultSendOutcome = sender.sendMatchResult(
        connection = connection,
        venueId = tableId,
        loadGeneration = LOAD_GENERATION,
        result = MatchResult(matchId = matchId, players = listOf(MatchResultPlayer(playerId = playerId, isAi = false, finalScore = 0, rank = 1))),
        source = ticket,
        packetBudget = BUDGET,
    )

    /** 依腳本建立失敗、送出失敗或頻道不可用的收送方式。 */
    private class ScriptedTransport : PacketTransport {
        /** 依序建立的頻道。 */
        val prepared = mutableListOf<ResourceLocation>()

        /** 依序呼叫原生送出的頻道，包括丟錯的。 */
        val dispatched = mutableListOf<ResourceLocation>()

        /** 客戶端會顯示成聊天訊息的正文數。 */
        var chatMessages = 0

        /** 從這次測試開始算第幾次建立丟錯，只丟一次。 */
        var failPrepareAt: Int? = null

        /** 從這次測試開始算的建立次數。 */
        private var prepareCount = 0

        /** 下一次判斷頻道時丟錯，模擬建立封包之前的步驟失敗。 */
        var failAvailability = false

        /** 下一次建立丟出不能隔離的錯誤。 */
        var fatalPrepare = false

        /** 下一次送出時在原生送出之後丟錯的頻道，各一次。 */
        val failDispatch = mutableSetOf<ResourceLocation>()

        /** 對方不能收的頻道。 */
        val unavailable = mutableSetOf<ResourceLocation>()

        override fun declareChannel(channelId: ResourceLocation, direction: ChannelDirection) = Unit

        override fun prepare(channelId: ResourceLocation, buf: FriendlyByteBuf): PreparedPacket {
            if (fatalPrepare) throw AssertionError("fatal prepare")
            if (prepareCount++ == failPrepareAt) {
                failPrepareAt = null
                error("prepare")
            }
            prepared += channelId
            return PreparedPacket(channelId, buf)
        }

        override fun dispatch(player: ServerPlayer, packet: PreparedPacket) {
            dispatched += packet.channelId
            if (packet.channelId == MahjongChannels.roundResult.channelId || packet.channelId == MahjongChannels.matchResult.channelId) chatMessages++
            check(!failDispatch.remove(packet.channelId)) { "dispatch" }
        }

        override fun isAvailable(player: ServerPlayer, channelId: ResourceLocation): Boolean {
            if (failAvailability) {
                failAvailability = false
                error("availability")
            }
            return channelId !in unavailable
        }

        override fun registerServerReceiver(channelId: ResourceLocation, receiver: (MinecraftServer, ServerGamePacketListenerImpl, FriendlyByteBuf) -> Unit) = Unit
    }

    /** 在呼叫端直接執行的排程器。 */
    private object ImmediateDispatchers : CoroutineDispatchers {
        override val default: CoroutineDispatcher = Dispatchers.Unconfined
        override val io: CoroutineDispatcher = Dispatchers.Unconfined
        override val main: CoroutineDispatcher = Dispatchers.Unconfined
        override val aiDecision: CoroutineDispatcher = Dispatchers.Unconfined
        override val aiDecisionParallelism: Int = 1
    }

    /** 測試常數。 */
    private companion object {
        /** 結果所屬的載入代數。 */
        const val LOAD_GENERATION = 1L

        /** 足夠送出任何一筆結果的封包數。 */
        const val BUDGET = 64
    }
}
