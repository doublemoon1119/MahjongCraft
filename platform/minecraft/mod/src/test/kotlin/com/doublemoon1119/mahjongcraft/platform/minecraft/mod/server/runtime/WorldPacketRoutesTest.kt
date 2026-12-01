@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime

import com.doublemoon1119.mahjongcraft.flow.network.dto.message.AutomaticControlUpdateRequestDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.HistoryArchiveStatusRequestDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.HistoryListRequestDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.HistoryPageDirectionDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.HistoryQueryFiltersDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.HistoryQueryScopeDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.HistoryRoundEventsRequestDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.HistoryRoundPositionDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.HistoryRoundStateRequestDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.HistoryRuleSettingsRequestDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.HistorySortDirectionDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.HistorySortFieldDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.HistorySummaryRequestDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.RoomActionDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.rule.internal.NetworkJson
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.HandSortPreferenceUpdateMode
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.PlayerDecisionSelectionDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.PlayerDecisionSelectionKindDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ChannelDirection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ModPackets
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.PacketTransport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.C2SChannel
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.C2SRateLimit
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.MahjongChannels
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.PlayerRequestRateLimiter
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.bundledNetworkJson
import io.netty.buffer.Unpooled
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.serializer
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證每個客戶端→伺服器頻道只註冊一次，排程之後才以伺服器找出所屬存檔，並送到該頻道自己的處理。 */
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
     * 經由實際註冊的接收器送出封包：排程到伺服器之後才查找所屬存檔。
     *
     * - 排程執行前撤除存檔時，封包被丟棄，不呼叫任何處理。
     * - 存檔仍開啟時，封包只送到該頻道的處理，同型別的另一個頻道不會收到。
     */
    @Test
    fun `registered receivers look up the world only after scheduling`() {
        val holder = WorldRuntimeHolder()
        WorldPacketRoutes.install(bundledNetworkJson(), holder)
        val scheduled = ConcurrentLinkedQueue<Runnable>()
        val server = WorldRuntimeTestSupport.schedulingServer(scheduled)
        val player = WorldRuntimeTestSupport.player(Uuid.random())
        val runtime = WorldRuntimeTestSupport.runtime(server)
        val received = mutableListOf<Pair<C2SChannel<Boolean>, Boolean>>()
        runtime.packets.on(MahjongChannels.setAutoSortHand) { _, _, enabled -> received += MahjongChannels.setAutoSortHand to enabled }
        runtime.packets.on(MahjongChannels.restoreAutoSortHand) { _, _, enabled -> received += MahjongChannels.restoreAutoSortHand to enabled }
        val receiver = transport.receivers.single { it.first == MahjongChannels.setAutoSortHand.channelId }.second

        holder.publish(runtime)
        receiver(server, player, payload("true"))
        holder.clear(runtime)
        scheduled.drain()
        assertTrue(received.isEmpty())

        holder.publish(runtime)
        receiver(server, player, payload("false"))
        assertTrue(received.isEmpty())
        scheduled.drain()

        assertEquals(listOf(MahjongChannels.setAutoSortHand to false), received)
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
            receiver(sample.channel)(server, WorldRuntimeTestSupport.player(Uuid.random()), sample.payload(json))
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
        WorldPacketRoutes.install(bundledNetworkJson(), WorldRuntimeHolder())
        val scheduled = ConcurrentLinkedQueue<Runnable>()
        val server = WorldRuntimeTestSupport.schedulingServer(scheduled)

        WorldPacketRoutes.serverChannels.forEach { channel ->
            receiver(channel)(server, WorldRuntimeTestSupport.player(Uuid.random()), payload("{"))
        }

        assertTrue(scheduled.isEmpty())
    }

    /**
     * 同一位玩家用完頻道的名額之後，有效封包也不再排入伺服器工作。
     *
     * - 牌譜查詢頻道由接收端自行准入，不在這裡限制；其他頻道都有每位玩家的名額。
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
        )
        WorldPacketRoutes.install(json, WorldRuntimeHolder())
        val scheduled = ConcurrentLinkedQueue<Runnable>()
        val server = WorldRuntimeTestSupport.schedulingServer(scheduled)

        assertEquals(WorldPacketRoutes.serverChannels.toSet() - historyChannels, samples.filter { limiter(it.channel) != null }.map { it.channel }.toSet())
        samples.filter { it.channel !in historyChannels }.forEach { sample ->
            val original = checkNotNull(limiter(sample.channel))
            val limit = PlayerRequestRateLimiter::class.java.getDeclaredField("limit").apply { isAccessible = true }.get(original) as C2SRateLimit.PerPlayer
            setLimiter(sample.channel, PlayerRequestRateLimiter(limit = limit, nanoTime = { 0L }))
            try {
                val player = WorldRuntimeTestSupport.player(Uuid.random())
                repeat(limit.burst + 1) { receiver(sample.channel)(server, player, sample.payload(json)) }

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
    private fun receiver(channel: C2SChannel<*>): (MinecraftServer, ServerPlayer, FriendlyByteBuf) -> Unit = transport.receivers.single { it.first == channel.channelId }.second

    /**
     * 讀取頻道的名額計算。
     *
     * @param channel 頻道。
     * @return 名額計算；由接收端自行准入時為 null。
     */
    private fun limiter(channel: C2SChannel<*>): PlayerRequestRateLimiter? = limiterField.get(channel) as? PlayerRequestRateLimiter

    /**
     * 替換頻道的名額計算。
     *
     * @param channel 頻道。
     * @param limiter 新的名額計算。
     */
    private fun setLimiter(channel: C2SChannel<*>, limiter: PlayerRequestRateLimiter) {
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
                channel = MahjongChannels.decisionSelection,
                serializer = PlayerDecisionSelectionDto.serializer(),
                value = PlayerDecisionSelectionDto(
                    gameId = Uuid.random().toString(),
                    decisionKey = "decision",
                    kind = PlayerDecisionSelectionKindDto.ACTION,
                    token = "action",
                    tileIds = listOf("tile-1"),
                    submissionId = "submission",
                ),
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
                    expectedRevision = 3L,
                    enabledControlIds = setOf("example:auto"),
                ),
            ),
            Sample(channel = MahjongChannels.requestAutomaticControlSnapshot, serializer = Unit.serializer(), value = Unit),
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

    /** 對應表把還原頻道對到 RESTORE、設定頻道對到 USER_CHANGE；實際處理是否使用這張表不在這裡驗證。 */
    @Test
    fun `hand sort channels keep their own update modes`() {
        assertEquals(HandSortPreferenceUpdateMode.RESTORE, WorldPacketRoutes.handSortModes.getValue(MahjongChannels.restoreAutoSortHand))
        assertEquals(HandSortPreferenceUpdateMode.USER_CHANGE, WorldPacketRoutes.handSortModes.getValue(MahjongChannels.setAutoSortHand))
    }

    /** 直接呼叫路由時，每個頻道的封包只送到該頻道登記的處理；沒有發布執行環境時回傳 false，不呼叫任何處理。 */
    @Test
    fun `packets reach only the handler of their own channel`() {
        val holder = WorldRuntimeHolder()
        val runtime = WorldRuntimeTestSupport.runtime()
        val player = WorldRuntimeTestSupport.allocate(ServerPlayer::class.java)
        val received = mutableListOf<C2SChannel<*>>()
        WorldPacketRoutes.serverChannels.forEach { channel -> recordAll(runtime.packets, channel, received) }

        WorldPacketRoutes.serverChannels.forEach { channel ->
            assertFalse(deliverUnchecked(holder, channel, runtime.server, player))
        }
        assertTrue(received.isEmpty())

        holder.publish(runtime)
        WorldPacketRoutes.serverChannels.forEach { channel ->
            assertTrue(deliverUnchecked(holder, channel, runtime.server, player))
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
     * @param channel 頻道。
     * @param server 收到封包的伺服器。
     * @param player 送出封包的玩家。
     * @return 有存檔處理並已呼叫時為 `true`。
     */
    private fun <T> deliverUnchecked(holder: WorldRuntimeHolder, channel: C2SChannel<T>, server: MinecraftServer, player: ServerPlayer): Boolean {
        @Suppress("UNCHECKED_CAST") // 記錄用的處理不讀取線路資料。
        return WorldPacketRoutes.deliver(holder, channel, server, player, null as T)
    }

    /** 只記錄向載入器註冊的接收器。 */
    private class RecordingPacketTransport : PacketTransport {
        /** 依註冊順序記錄的頻道與接收器。 */
        val receivers = mutableListOf<Pair<ResourceLocation, (MinecraftServer, ServerPlayer, FriendlyByteBuf) -> Unit>>()

        override fun declareChannel(channelId: ResourceLocation, direction: ChannelDirection) = Unit

        override fun sendToPlayer(player: ServerPlayer, channelId: ResourceLocation, buf: FriendlyByteBuf) = error("Not used in these tests")

        override fun registerServerReceiver(channelId: ResourceLocation, receiver: (MinecraftServer, ServerPlayer, FriendlyByteBuf) -> Unit) {
            receivers += channelId to receiver
        }
    }
}
