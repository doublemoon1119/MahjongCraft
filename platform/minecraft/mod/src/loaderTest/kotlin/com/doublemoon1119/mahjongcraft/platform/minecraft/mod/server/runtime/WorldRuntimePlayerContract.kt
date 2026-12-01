@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime

import com.doublemoon1119.mahjongcraft.flow.network.dto.rule.internal.NetworkJson
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftHistoryConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.bootstrap.WorldRuntimeLifecycle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.C2SChannel
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.C2SRateLimits
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.MahjongChannels
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history.HistoryQueryAdmission
import io.netty.buffer.Unpooled
import kotlinx.serialization.builtins.serializer
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.server.dedicated.DedicatedServer
import net.minecraft.server.level.ServerPlayer
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.TimeSource
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 在 [WorldRuntimeAssemblyContract] 之外，驗證經由開啟的存檔送出的玩家事件。測試環境需要能配置玩家物件。
 *
 * Forge 的玩家類別初始化需要原版的註冊表，而原版初始化需要載入器的事件系統，測試中無法執行，所以 Forge 只繼承
 * [WorldRuntimeAssemblyContract]；同一套開存檔與事件路由由其他載入器的這份測試覆蓋。
 */
abstract class WorldRuntimePlayerContract : WorldRuntimeAssemblyContract() {
    /**
     * 經由開啟的存檔送出玩家離線事件後，這位玩家的請求額度立刻恢復，其他玩家的額度不變。
     *
     * - 以恢復間隔最長的快照補送頻道驗證，經過實際註冊的接收器送出封包，由排入伺服器的工作數判斷是否被接受。
     * - 名額從第一個請求開始恢復，所以從第一個請求前到確認恢復所經過的時間必須短於恢復一個名額的間隔，否則無法排除名額自然恢復，
     *   測試判定無效。
     * - 頻道的額度紀錄由整個程序共用，測試前後都清除這兩位玩家的紀錄。
     */
    @Test
    fun `a disconnect through the opened world restores only that player's request quota`() {
        val koin = startProduction()
        val loader = CapturingServerEvents()
        WorldRuntimeLifecycle(koin = koin, developmentTools = emptyList()).install(loader.events)
        val scheduled = ConcurrentLinkedQueue<Runnable>()
        val server = schedulingServer(scheduled)
        loader.fire("onServerAboutToStart", server)
        val channel = MahjongChannels.requestSnapshot
        val limit = C2SRateLimits.snapshotRequest
        val leaving = player(Uuid.random(), server)
        val staying = player(Uuid.random(), server)
        val players = listOf(leaving, staying)
        val receiver = transport.receiver(channel)
        val json = koin.get<NetworkJson>()

        /** @return 這位玩家的下一個請求是否排入伺服器工作。 */
        fun accepted(player: ServerPlayer): Boolean {
            val before = scheduled.size
            receiver(server, player, FriendlyByteBuf(Unpooled.buffer()).apply { writeUtf(json.encodeToString(Unit.serializer(), Unit)) })
            return scheduled.size > before
        }
        players.forEach { C2SChannel.forgetPlayer(it.uuid.toKotlinUuid()) }
        try {
            val firstRequestAt = TimeSource.Monotonic.markNow()
            players.forEach { player -> repeat(limit.burst) { assertTrue(accepted(player), "a request within the burst was dropped") } }
            players.forEach { player -> assertFalse(accepted(player), "a request over the burst was accepted") }

            loader.fire("onPlayerDisconnect", leaving)

            assertTrue(accepted(leaving), "the disconnected player's quota was not restored")
            assertFalse(accepted(staying), "another player's quota was restored")
            val elapsed = firstRequestAt.elapsedNow()
            assertTrue(elapsed < limit.refillInterval, "the check took $elapsed, so a natural refill cannot be ruled out")
        } finally {
            players.forEach { C2SChannel.forgetPlayer(it.uuid.toKotlinUuid()) }
        }
    }

    /**
     * 經由開啟的存檔送出玩家離線事件後，牌譜查詢准入立刻接受這位玩家的新要求，其他玩家仍在忙碌中。
     *
     * - 兩位玩家各持有一個尚未釋放的工作權杖；全伺服器的工作上限留有空位，忙碌只來自各自的權杖。
     * - 拒絕回覆的節流也一起清除：離線前不再回覆，離線後立刻可以回覆。
     * - 工作權杖的判定不依賴經過的時間；拒絕回覆的節流有時間間隔，從第一次回覆到最後一次確認所經過的時間必須短於預設間隔，否則測試判定無效。
     */
    @Test
    fun `a disconnect through the opened world clears only that player's history query admission`() {
        val koin = startProduction()
        val loader = CapturingServerEvents()
        WorldRuntimeLifecycle(koin = koin, developmentTools = emptyList()).install(loader.events)
        val server = allocate(DedicatedServer::class.java)
        loader.fire("onServerAboutToStart", server)
        val admission = assertNotNull(koin.get<WorldRuntimeHolder>().find(server)).services.historyQueries.admission
        val leaving = player(Uuid.random(), server)
        val staying = player(Uuid.random(), server)
        val players = listOf(leaving, staying).map { it.uuid.toKotlinUuid() }
        players.forEach { id -> assertIs<HistoryQueryAdmission.Admission.Accepted>(admission.acquire(id)) }
        val firstRejectionAt = TimeSource.Monotonic.markNow()
        players.forEach { id ->
            assertEquals(HistoryQueryAdmission.Admission.Busy, admission.acquire(id))
            assertTrue(admission.shouldSendRejection(id), "the first rejection reply was throttled")
            assertFalse(admission.shouldSendRejection(id), "a repeated rejection reply was not throttled")
        }

        loader.fire("onPlayerDisconnect", leaving)

        val (leavingId, stayingId) = players
        assertIs<HistoryQueryAdmission.Admission.Accepted>(admission.acquire(leavingId))
        assertTrue(admission.shouldSendRejection(leavingId), "the disconnected player's rejection throttle was kept")
        assertEquals(HistoryQueryAdmission.Admission.Busy, admission.acquire(stayingId))
        assertFalse(admission.shouldSendRejection(stayingId), "another player's rejection throttle was cleared")
        val elapsed = firstRejectionAt.elapsedNow()
        val interval = MinecraftHistoryConfig.DEFAULT_QUERY_REJECTION_REPLY_INTERVAL
        assertTrue(elapsed < interval, "the check took $elapsed, so an expired throttle cannot be ruled out")
    }
}
