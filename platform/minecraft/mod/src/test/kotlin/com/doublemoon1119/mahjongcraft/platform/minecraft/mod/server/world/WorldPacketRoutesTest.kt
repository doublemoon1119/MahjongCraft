package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.world

import com.doublemoon1119.mahjongcraft.flow.server.game.preference.HandSortPreferenceUpdateMode
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.NetworkJson
import com.doublemoon1119.mahjongcraft.format.protocol.message.AutomaticControlResyncRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.AutomaticControlUpdateRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryArchiveStatusRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryListRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryPageDirectionDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryQueryFiltersDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryQueryScopeDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryRoundEventsRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryRoundPositionDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryRoundStateRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryRuleSettingsRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistorySortDirectionDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistorySortFieldDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistorySummaryRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.PlayerStatisticsRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.RoomActionDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsConditionsDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsHumanFilterDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsPlayersRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsSharingActionDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsSharingRequestDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.ServerConfigRequest
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.ManagedTileClickDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.PlayerDecisionSelectionDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.PlayerDecisionSelectionKindDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ChannelDirection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ModPackets
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.PacketTransport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.PreparedPacket
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.C2SChannel
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.C2SRateLimit
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.ConnectionRequestRateLimiter
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.MahjongChannels
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntime
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeTestSupport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.entry.WorldAdmission
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.get
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.invitation.RoomInvitationRequestDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.SettlementPageConfirmationDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.statistics.StatisticsBadgePinsRequest
import com.doublemoon1119.mahjongcraft.rules.testing.bundledNetworkJson
import io.netty.buffer.Unpooled
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.serializer
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import net.minecraft.server.network.ServerGamePacketListenerImpl
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/** 驗證每個客戶端→伺服器頻道只註冊一次，收件與主執行緒處理前各查一次所屬存檔與收件連線，並送到該頻道自己的處理。 */
class WorldPacketRoutesTest {
    /** 記錄向載入器註冊的接收器。 */
    private val transport = RecordingPacketTransport()

    /** 每個測試使用新的記錄用收送方式。 */
    @BeforeTest
    fun installTransport() {
        ModPackets.install(transport)
    }

    /** 路由涵蓋 [MahjongChannels] 宣告的全部客戶端→伺服器頻道，不多不少。 */
    @Test
    fun `routes cover every server-bound channel`() {
        val declared = MahjongChannels::class.java.declaredFields
            .filter { C2SChannel::class.java.isAssignableFrom(it.type) }
            .map { field -> field.apply { isAccessible = true }.get(MahjongChannels) as C2SChannel<*> }
            .map { it.channelId }
            .toSet()

        assertEquals(declared, WorldPacketRoutes.serverChannels.map { it.channelId }.toSet())
        assertEquals(WorldPacketRoutes.serverChannels.size, declared.size)
    }

    /** 安裝路由時每個頻道只向載入器註冊一次。 */
    @Test
    fun `each channel registers exactly one receiver`() {
        WorldPacketRoutes.install(bundledNetworkJson(), WorldRuntimeHolder())

        assertEquals(WorldPacketRoutes.serverChannels.map { it.channelId }, transport.receivers.map { it.first })
    }

    /**
     * 經由實際註冊的接收器：收件時與主執行緒處理前各查一次所屬存檔。
     *
     * - 收件、確實排入工作之後存檔換代（A 撤除、B 發布）時，工作被丟棄，A 與 B 這個頻道的處理都沒有被呼叫。
     * - 存檔仍開啟時，封包只送到 A 這個頻道的處理，同型別的另一個頻道不會收到。
     */
    @Test
    fun `delivery drops packets when the world changes after receipt`() {
        val holder = WorldRuntimeHolder()
        WorldPacketRoutes.install(bundledNetworkJson(), holder)
        val scheduled = ConcurrentLinkedQueue<Runnable>()
        val server = WorldRuntimeTestSupport.schedulingServer(scheduled)
        val connection = newListener(server)
        val first = WorldRuntimeTestSupport.runtime(server)
        val second = WorldRuntimeTestSupport.runtime(server)
        val received = mutableListOf<String>()
        first.packets.on(MahjongChannels.setAutoSortHand) { _, _, enabled -> received += "first set $enabled" }
        first.packets.on(MahjongChannels.restoreAutoSortHand) { _, _, enabled -> received += "first restore $enabled" }
        second.packets.on(MahjongChannels.setAutoSortHand) { _, _, enabled -> received += "second set $enabled" }
        val receiver = receiver(MahjongChannels.setAutoSortHand)

        holder.publish(first)
        receiver(server, connection, payload("true"))
        assertEquals(1, scheduled.size)
        holder.clear(first)
        holder.publish(second)
        scheduled.drain()
        assertTrue(received.isEmpty())

        holder.clear(second)
        holder.publish(first)
        receiver(server, connection, payload("false"))
        assertTrue(received.isEmpty())
        scheduled.drain()

        assertEquals(listOf("first set false"), received)
    }

    /** 經由實際註冊的接收器，每個頻道的有效封包都排到伺服器執行，且只送到該頻道自己的處理，解碼後的內容不變。 */
    @Test
    fun `every registered receiver delivers a valid packet to its own handler`() {
        val json = bundledNetworkJson()
        val holder = WorldRuntimeHolder()
        WorldPacketRoutes.install(json, holder)
        val scheduled = ConcurrentLinkedQueue<Runnable>()
        val server = WorldRuntimeTestSupport.schedulingServer(scheduled)
        val runtime = WorldRuntimeTestSupport.runtime(server)
        val received = mutableListOf<Pair<C2SChannel<*>, Any?>>()
        samples.forEach { it.record(runtime.packets, received) }
        holder.publish(runtime)

        assertEquals(WorldPacketRoutes.serverChannels.toSet(), samples.map { it.channel }.toSet())
        samples.forEach { sample ->
            receiver(sample.channel)(server, newListener(server), sample.payload(json))
            assertTrue(received.isEmpty(), "${sample.channel.channelId} ran before scheduling")
            assertEquals(1, scheduled.size, "${sample.channel.channelId} was not scheduled")
            scheduled.drain()
            assertEquals(listOf<Pair<C2SChannel<*>, Any?>>(sample.channel to sample.value), received)
            received.clear()
        }
    }

    /** 每個頻道收到只有左大括號的無效 JSON 時，都不排入伺服器工作。 */
    @Test
    fun `malformed packets are never scheduled`() {
        val holder = WorldRuntimeHolder()
        WorldPacketRoutes.install(bundledNetworkJson(), holder)
        val scheduled = ConcurrentLinkedQueue<Runnable>()
        val server = WorldRuntimeTestSupport.schedulingServer(scheduled)
        holder.publish(WorldRuntimeTestSupport.runtime(server))

        WorldPacketRoutes.serverChannels.forEach { channel ->
            receiver(channel)(server, newListener(server), payload("{"))
        }

        assertTrue(scheduled.isEmpty())
    }

    /**
     * 同一條連線用完頻道的名額之後，有效封包也不再排入伺服器工作。
     *
     * - 牌譜查詢頻道由接收端自行准入，不在這裡限制；其他頻道都有每條連線的名額（限制的型別名稱沿用 PerPlayer）。
     * - 以停住的時鐘取代頻道的名額計算，名額不會在測試途中恢復。
     */
    @Test
    fun `packets over the rate limit are never scheduled`() {
        val json = bundledNetworkJson()
        val historyChannels = setOf(
            MahjongChannels.historyListRequest,
            MahjongChannels.historySummaryRequest,
            MahjongChannels.historyRuleSettingsRequest,
            MahjongChannels.historyArchiveStatusRequest,
            MahjongChannels.historyRoundEventsRequest,
            MahjongChannels.historyRoundStateRequest,
            MahjongChannels.playerStatisticsRequest,
            MahjongChannels.statisticsSharingRequest,
            MahjongChannels.statisticsBadgePinsRequest,
            MahjongChannels.statisticsPlayersRequest,
        )
        val holder = WorldRuntimeHolder()
        WorldPacketRoutes.install(json, holder)
        val scheduled = ConcurrentLinkedQueue<Runnable>()
        val server = WorldRuntimeTestSupport.schedulingServer(scheduled)
        holder.publish(WorldRuntimeTestSupport.runtime(server))

        assertEquals(WorldPacketRoutes.serverChannels.toSet() - historyChannels, samples.filter { limiter(it.channel) != null }.map { it.channel }.toSet())
        samples.filter { it.channel !in historyChannels }.forEach { sample ->
            val original = checkNotNull(limiter(sample.channel))
            val limit = limitOf(original)
            setLimiter(sample.channel, ConnectionRequestRateLimiter(limit = limit, nanoTime = { 0L }))
            try {
                val connection = newListener(server)
                repeat(limit.burst + 1) { receiver(sample.channel)(server, connection, sample.payload(json)) }

                assertEquals(limit.burst, scheduled.size, "${sample.channel.channelId} scheduled requests over its limit")
                scheduled.clear()
            } finally {
                setLimiter(sample.channel, original)
            }
        }
    }

    /**
     * 取得頻道實際向載入器註冊的接收器。
     *
     * @param channel 頻道。
     * @return 接收器。
     */
    private fun receiver(channel: C2SChannel<*>): (MinecraftServer, ServerGamePacketListenerImpl, FriendlyByteBuf) -> Unit = transport.receivers.single { it.first == channel.channelId }.second

    /**
     * 讀取頻道的名額計算。
     *
     * @param channel 頻道。
     * @return 名額計算；由接收端自行准入時為 null。
     */
    private fun limiter(channel: C2SChannel<*>): ConnectionRequestRateLimiter? = limiterField.get(channel) as? ConnectionRequestRateLimiter

    /**
     * 替換頻道的名額計算。
     *
     * @param channel 頻道。
     * @param limiter 新的名額計算。
     */
    private fun setLimiter(channel: C2SChannel<*>, limiter: ConnectionRequestRateLimiter) {
        limiterField.set(channel, limiter)
    }

    /** 頻道保存名額計算的欄位。 */
    private val limiterField = C2SChannel::class.java.getDeclaredField("limiter").apply { isAccessible = true }

    /** 每個伺服器頻道各一筆有效的線路資料。頻道在測試安裝收送方式之後才建立，所以第一次使用時才建立。 */
    private val samples: List<Sample<*>> by lazy {
        listOf(
            Sample(
                channel = MahjongChannels.roomAction,
                serializer = RoomActionDto.serializer(),
                value = RoomActionDto.AddAi(venueId = Uuid.random().toString(), strategyKey = "example:ai"),
            ),
            Sample(
                channel = MahjongChannels.roomInvitationRequest,
                serializer = RoomInvitationRequestDto.serializer(),
                value = RoomInvitationRequestDto(tableId = Uuid.random().toString(), invitedPlayerId = Uuid.random().toString()),
            ),
            Sample(channel = MahjongChannels.acceptRoomInvitations, serializer = Boolean.serializer(), value = false),
            Sample(
                channel = MahjongChannels.decisionSelection,
                serializer = PlayerDecisionSelectionDto.serializer(),
                value = PlayerDecisionSelectionDto(
                    gameId = Uuid.random().toString(),
                    decisionKey = "decision",
                    kind = PlayerDecisionSelectionKindDto.ACTION,
                    token = "action",
                    tileIds = listOf("tile-1"),
                    submissionId = "submission",
                    panelMatchId = null,
                ),
            ),
            Sample(
                channel = MahjongChannels.managedTileClick,
                serializer = ManagedTileClickDto.serializer(),
                value = ManagedTileClickDto(
                    entityId = Uuid.random().toString(),
                    tableId = Uuid.random().toString(),
                    matchId = Uuid.random().toString(),
                    tileId = Uuid.random().toString(),
                    decisionKey = "decision",
                ),
            ),
            Sample(
                channel = MahjongChannels.settlementPageConfirmation,
                serializer = SettlementPageConfirmationDto.serializer(),
                value = SettlementPageConfirmationDto(panelId = Uuid.random().toString(), page = 1),
            ),
            Sample(channel = MahjongChannels.requestSnapshot, serializer = Unit.serializer(), value = Unit),
            Sample(channel = MahjongChannels.restoreAutoSortHand, serializer = Boolean.serializer(), value = true),
            Sample(channel = MahjongChannels.setAutoSortHand, serializer = Boolean.serializer(), value = false),
            Sample(
                channel = MahjongChannels.automaticControlUpdate,
                serializer = AutomaticControlUpdateRequestDto.serializer(),
                value = AutomaticControlUpdateRequestDto(
                    requestId = "request",
                    gameId = Uuid.random().toString(),
                    matchId = Uuid.random().toString(),
                    expectedRevision = 3L,
                    enabledControlIds = setOf("example:auto"),
                ),
            ),
            Sample(
                channel = MahjongChannels.requestAutomaticControlSnapshot,
                serializer = AutomaticControlResyncRequestDto.serializer(),
                value = AutomaticControlResyncRequestDto(requestId = "request", gameId = Uuid.random().toString(), matchId = Uuid.random().toString()),
            ),
            Sample(
                channel = MahjongChannels.historyListRequest,
                serializer = HistoryListRequestDto.serializer(),
                value = HistoryListRequestDto(
                    requestId = "list",
                    scope = HistoryQueryScopeDto.OWN,
                    sortField = HistorySortFieldDto.ENDED_AT,
                    sortDirection = HistorySortDirectionDto.DESC,
                    filters = HistoryQueryFiltersDto.NONE,
                    pageSize = 20,
                    cursor = null,
                    direction = HistoryPageDirectionDto.AFTER,
                ),
            ),
            Sample(
                channel = MahjongChannels.historySummaryRequest,
                serializer = HistorySummaryRequestDto.serializer(),
                value = HistorySummaryRequestDto(requestId = "summary", matchId = Uuid.random().toString(), scope = HistoryQueryScopeDto.OWN),
            ),
            Sample(
                channel = MahjongChannels.historyRuleSettingsRequest,
                serializer = HistoryRuleSettingsRequestDto.serializer(),
                value = HistoryRuleSettingsRequestDto(requestId = "rules", matchId = Uuid.random().toString(), scope = HistoryQueryScopeDto.OWN),
            ),
            Sample(
                channel = MahjongChannels.historyArchiveStatusRequest,
                serializer = HistoryArchiveStatusRequestDto.serializer(),
                value = HistoryArchiveStatusRequestDto(requestId = "archive", matchId = Uuid.random().toString()),
            ),
            Sample(
                channel = MahjongChannels.playerStatisticsRequest,
                serializer = PlayerStatisticsRequestDto.serializer(),
                value = PlayerStatisticsRequestDto(requestId = "statistics", playerId = null, conditions = STATISTICS_CONDITIONS),
            ),
            Sample(
                channel = MahjongChannels.statisticsSharingRequest,
                serializer = StatisticsSharingRequestDto.serializer(),
                value = StatisticsSharingRequestDto(requestId = "sharing", action = StatisticsSharingActionDto.MAKE_PUBLIC, conditions = STATISTICS_CONDITIONS),
            ),
            Sample(
                channel = MahjongChannels.statisticsBadgePinsRequest,
                serializer = StatisticsBadgePinsRequest.serializer(),
                value = StatisticsBadgePinsRequest(requestId = "pins", pinnedIds = listOf("mahjongcraft:riichi/yakuman")),
            ),
            Sample(
                channel = MahjongChannels.statisticsPlayersRequest,
                serializer = StatisticsPlayersRequestDto.serializer(),
                value = StatisticsPlayersRequestDto(requestId = "players", nameQuery = "Steve"),
            ),
            Sample(
                channel = MahjongChannels.serverConfigRequest,
                serializer = ServerConfigRequest.serializer(),
                value = ServerConfigRequest(
                    requestId = "config",
                    baseline = mapOf("history.enabled" to "on"),
                    changes = mapOf("history.enabled" to "off"),
                    confirmed = true,
                ),
            ),
            Sample(
                channel = MahjongChannels.historyRoundEventsRequest,
                serializer = HistoryRoundEventsRequestDto.serializer(),
                value = HistoryRoundEventsRequestDto(
                    requestId = "events",
                    matchId = Uuid.random().toString(),
                    scope = HistoryQueryScopeDto.OWN,
                    roundNumber = 1,
                    startTransactionIndex = 0,
                    limit = 20,
                ),
            ),
            Sample(
                channel = MahjongChannels.historyRoundStateRequest,
                serializer = HistoryRoundStateRequestDto.serializer(),
                value = HistoryRoundStateRequestDto(
                    requestId = "state",
                    matchId = Uuid.random().toString(),
                    scope = HistoryQueryScopeDto.OWN,
                    roundNumber = 1,
                    position = HistoryRoundPositionDto.Initial,
                    count = 1,
                ),
            ),
        )
    }

    /**
     * 一個頻道的一筆有效線路資料。
     *
     * @param T 頻道的線路 DTO 型別。
     * @property channel 頻道。
     * @property serializer 線路資料的序列化契約。
     * @property value 線路資料。
     */
    private class Sample<T>(val channel: C2SChannel<T>, val serializer: KSerializer<T>, val value: T) {
        /**
         * 以客戶端送出的格式編碼。
         *
         * @param json 線路序列化設定。
         * @return 封包內容。
         */
        fun payload(json: NetworkJson): FriendlyByteBuf = FriendlyByteBuf(Unpooled.buffer()).apply { writeUtf(json.encodeToString(serializer, value)) }

        /**
         * 讓頻道的處理記錄收到的資料。
         *
         * @param packets 存檔的封包處理。
         * @param received 收到的頻道與資料。
         */
        fun record(packets: WorldPacketHandlers, received: MutableList<Pair<C2SChannel<*>, Any?>>) {
            packets.on(channel) { _, _, value -> received += channel to value }
        }
    }

    /**
     * 執行並清空排入的工作。
     *
     * @receiver 伺服器的工作佇列。
     */
    private fun ConcurrentLinkedQueue<Runnable>.drain() {
        while (true) (poll() ?: return).run()
    }

    /**
     * 建立一個與客戶端送出格式相同的封包內容。
     *
     * @param json 線路資料的 JSON 字串。
     * @return 封包內容。
     */
    private fun payload(json: String): FriendlyByteBuf = FriendlyByteBuf(Unpooled.buffer()).apply { writeUtf(json) }

    /**
     * 存檔還沒就緒或已開始停止時，封包在收件時就丟棄：不排入伺服器工作，也不消耗名額。
     *
     * 以停住時鐘的名額確認：還沒就緒時送出超過名額的封包，就緒後同一條連線仍有完整的名額。
     */
    @Test
    fun `packets for a world that is not ready are dropped on receipt`() {
        val holder = WorldRuntimeHolder()
        WorldPacketRoutes.install(bundledNetworkJson(), holder)
        val scheduled = ConcurrentLinkedQueue<Runnable>()
        val server = WorldRuntimeTestSupport.schedulingServer(scheduled)
        val runtime = WorldRuntimeTestSupport.runtime(server, admission = WorldAdmission.EARLY)
        holder.publish(runtime)
        val channel = MahjongChannels.setAutoSortHand
        val original = checkNotNull(limiter(channel))
        val limit = limitOf(original)
        setLimiter(channel, ConnectionRequestRateLimiter(limit = limit, nanoTime = { 0L }))
        try {
            val connection = newListener(server)
            repeat(limit.burst + 1) { receiver(channel)(server, connection, payload("true")) }
            assertTrue(scheduled.isEmpty())

            runtime.advanceAdmission(WorldAdmission.READY)
            repeat(limit.burst) { receiver(channel)(server, connection, payload("true")) }
            assertEquals(limit.burst, scheduled.size, "packets before the world was ready used up the quota")
            scheduled.clear()

            runtime.advanceAdmission(WorldAdmission.STOPPING)
            receiver(channel)(server, newListener(server), payload("true"))
            assertTrue(scheduled.isEmpty())
        } finally {
            setLimiter(channel, original)
        }
    }

    /**
     * 主執行緒處理前以伺服器真的玩家表重驗收件的連線；每一步先確認工作已排入，再改變狀態。
     *
     * - 同一條連線上重生（玩家物件換了、連線處理器不變）時照常處理，處理收到的是重生後的玩家物件。
     * - 收件之後同一個 UUID 從新的連線重新登入時丟棄；之後新連線的封包照常處理。
     * - 收件之後連線關閉、但玩家表還沒移除這位玩家時丟棄。
     * - 收件之後存檔開始停止時丟棄；同一條連線在停止前先確認可以送達。
     */
    @Test
    fun `delivery rechecks the receiving connection against the player list`() {
        val holder = WorldRuntimeHolder()
        WorldPacketRoutes.install(bundledNetworkJson(), holder)
        val scheduled = ConcurrentLinkedQueue<Runnable>()
        val server = WorldRuntimeTestSupport.schedulingServer(scheduled)
        val runtime = WorldRuntimeTestSupport.runtime(server)
        val handledBy = mutableListOf<ServerPlayer>()
        runtime.packets.on(MahjongChannels.setAutoSortHand) { _, player, _ -> handledBy += player }
        holder.publish(runtime)
        val receiver = receiver(MahjongChannels.setAutoSortHand)
        val original = WorldRuntimeTestSupport.player(Uuid.random(), server)
        val connection = WorldRuntimeTestSupport.connect(original, server)

        receiver(server, connection, payload("true"))
        assertEquals(1, scheduled.size)
        val respawned = WorldRuntimeTestSupport.respawn(connection, server)
        scheduled.drain()
        assertSame(respawned, handledBy.single())
        handledBy.clear()

        receiver(server, connection, payload("true"))
        assertEquals(1, scheduled.size)
        val relogged = WorldRuntimeTestSupport.connect(WorldRuntimeTestSupport.player(original.uuid.toKotlinUuid(), server), server)
        scheduled.drain()
        assertTrue(handledBy.isEmpty(), "a packet from the replaced connection was handled")
        receiver(server, relogged, payload("true"))
        scheduled.drain()
        assertSame(relogged.player, handledBy.single())
        handledBy.clear()

        receiver(server, relogged, payload("true"))
        assertEquals(1, scheduled.size)
        WorldRuntimeTestSupport.disconnect(relogged)
        scheduled.drain()
        assertTrue(handledBy.isEmpty(), "a packet from a closed connection was handled")

        val live = newListener(server)
        receiver(server, live, payload("true"))
        scheduled.drain()
        assertSame(live.player, handledBy.single(), "the live connection was not delivered while ready")
        handledBy.clear()
        receiver(server, live, payload("true"))
        assertEquals(1, scheduled.size)
        runtime.advanceAdmission(WorldAdmission.STOPPING)
        scheduled.drain()
        assertTrue(handledBy.isEmpty(), "a packet was handled after stopping started")
    }

    /** 對應表把還原頻道對到 RESTORE、設定頻道對到 USER_CHANGE；實際處理是否使用這張表不在這裡驗證。 */
    @Test
    fun `hand sort channels keep their own update modes`() {
        assertEquals(HandSortPreferenceUpdateMode.RESTORE, WorldPacketRoutes.handSortModes.getValue(MahjongChannels.restoreAutoSortHand))
        assertEquals(HandSortPreferenceUpdateMode.USER_CHANGE, WorldPacketRoutes.handSortModes.getValue(MahjongChannels.setAutoSortHand))
    }

    /**
     * 直接呼叫路由時，每個頻道的封包只送到該頻道登記的處理。連線是玩家表中目前、開著的連線，所以只有執行環境的身分影響結果：
     * 沒有發布執行環境時回傳 false，不呼叫任何處理。
     */
    @Test
    fun `packets reach only the handler of their own channel`() {
        val holder = WorldRuntimeHolder()
        val runtime = WorldRuntimeTestSupport.runtime()
        val connection = newListener(runtime.server)
        val received = mutableListOf<C2SChannel<*>>()
        WorldPacketRoutes.serverChannels.forEach { channel -> recordAll(runtime.packets, channel, received) }

        WorldPacketRoutes.serverChannels.forEach { channel ->
            assertFalse(deliverUnchecked(holder, runtime, channel, connection))
        }
        assertTrue(received.isEmpty())

        holder.publish(runtime)
        WorldPacketRoutes.serverChannels.forEach { channel ->
            assertTrue(deliverUnchecked(holder, runtime, channel, connection))
        }
        assertEquals(WorldPacketRoutes.serverChannels, received)
    }

    /**
     * 讓一個頻道的處理只記錄自己被呼叫。
     *
     * @param T 頻道的線路 DTO 型別。
     * @param packets 存檔的封包處理。
     * @param channel 頻道。
     * @param received 被呼叫的頻道。
     */
    private fun <T> recordAll(packets: WorldPacketHandlers, channel: C2SChannel<T>, received: MutableList<C2SChannel<*>>) {
        packets.on(channel) { _, _, _ -> received += channel }
    }

    /**
     * 以不檢查內容的線路資料送出一個封包。處理只記錄頻道，不讀取資料。
     *
     * @param T 頻道的線路 DTO 型別。
     * @param holder 保存目前執行環境的 [WorldRuntimeHolder]。
     * @param runtime 收件時的執行環境。
     * @param channel 頻道。
     * @param listener 收件的連線處理器。
     * @return 有存檔處理並已呼叫時為 `true`。
     */
    private fun <T> deliverUnchecked(holder: WorldRuntimeHolder, runtime: WorldRuntime, channel: C2SChannel<T>, listener: ServerGamePacketListenerImpl): Boolean {
        @Suppress("UNCHECKED_CAST") // 記錄用的處理不讀取線路資料。
        return WorldPacketRoutes.deliver(holder, runtime, channel, runtime.server, listener, listener.player.uuid, null as T)
    }

    /**
     * 讓一位新玩家以開著的連線加入 [server]。
     *
     * @param server 伺服器。
     * @return 這位玩家的連線處理器。
     */
    private fun newListener(server: MinecraftServer): ServerGamePacketListenerImpl = WorldRuntimeTestSupport.connect(WorldRuntimeTestSupport.player(Uuid.random(), server), server)

    /**
     * 讀取名額計算的頻率限制。
     *
     * @param limiter 名額計算。
     * @return 頻率限制。
     */
    private fun limitOf(limiter: ConnectionRequestRateLimiter): C2SRateLimit.PerPlayer = ConnectionRequestRateLimiter::class.java.getDeclaredField("limit").apply { isAccessible = true }.get(limiter) as C2SRateLimit.PerPlayer

    /** 只記錄向載入器註冊的接收器。 */
    private class RecordingPacketTransport : PacketTransport {
        /** 依註冊順序記錄的頻道與接收器。 */
        val receivers = mutableListOf<Pair<ResourceLocation, (MinecraftServer, ServerGamePacketListenerImpl, FriendlyByteBuf) -> Unit>>()

        override fun declareChannel(channelId: ResourceLocation, direction: ChannelDirection) = Unit

        override fun prepare(channelId: ResourceLocation, buf: FriendlyByteBuf): PreparedPacket = PreparedPacket(channelId, buf)

        override fun isAvailable(player: ServerPlayer, channelId: ResourceLocation): Boolean = true

        override fun dispatch(player: ServerPlayer, packet: PreparedPacket) = record(player, packet.channelId, packet.native as FriendlyByteBuf)

        /**
         * 這個測試替身不支援送出伺服器封包，呼叫時立即丟錯。
         *
         * @param player 收件玩家。
         * @param channelId 頻道識別碼。
         * @param buf 封包內容。
         */
        private fun record(player: ServerPlayer, channelId: ResourceLocation, buf: FriendlyByteBuf): Nothing = error("Not used in these tests")

        override fun registerServerReceiver(channelId: ResourceLocation, receiver: (MinecraftServer, ServerGamePacketListenerImpl, FriendlyByteBuf) -> Unit) {
            receivers += channelId to receiver
        }
    }

    private companion object {
        /** 對局數據查詢的條件。 */
        val STATISTICS_CONDITIONS = StatisticsConditionsDto(ruleModuleId = null, humans = StatisticsHumanFilterDto.ALL, recentMatchLimit = null)
    }
}
