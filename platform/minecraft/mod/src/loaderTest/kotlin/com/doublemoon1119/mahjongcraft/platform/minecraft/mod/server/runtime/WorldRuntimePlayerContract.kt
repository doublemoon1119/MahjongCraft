@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime

import com.doublemoon1119.mahjongcraft.flow.network.dto.rule.internal.NetworkJson
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.bootstrap.WorldRuntimeLifecycle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.C2SChannel
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.C2SRateLimits
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.MahjongChannels
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history.HistoryQueryAdmission
import io.netty.buffer.Unpooled
import kotlinx.serialization.builtins.serializer
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.server.dedicated.DedicatedServer
import net.minecraft.server.network.ServerGamePacketListenerImpl
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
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
     * 請求額度依連線計數：同一條連線用完額度後不再接受；同一位玩家重新登入的新連線有自己完整的額度。
     *
     * - 以快照補送頻道驗證，經過實際註冊的接收器送出封包，由排入伺服器的工作數判斷是否被接受。
     * - 頻道的名額計算在第一個請求之前換成停住的時鐘，名額不會在測試途中恢復；測試結束時換回原本的時鐘。
     * - 存檔只觸發到即將啟動，直接把准入推進到就緒，封包才會被收。
     */
    @Test
    fun `request quotas are counted per connection`() {
        val koin = startProduction()
        val loader = CapturingServerEvents()
        WorldRuntimeLifecycle(koin = koin, developmentTools = emptyList()).install(loader.events)
        val scheduled = ConcurrentLinkedQueue<Runnable>()
        val server = schedulingServer(scheduled)
        loader.fire("onServerAboutToStart", server)
        checkNotNull(koin.get<WorldRuntimeHolder>().findOwnedBy(server)).advanceAdmission(WorldAdmission.READY)
        val channel = MahjongChannels.requestSnapshot
        val limit = C2SRateLimits.snapshotRequest
        val receiver = transport.receiver(channel)
        val json = koin.get<NetworkJson>()
        val playerId = Uuid.random()
        val firstConnection = listener(player(playerId, server))

        /** @return 這條連線的下一個請求是否排入伺服器工作。 */
        fun accepted(connection: ServerGamePacketListenerImpl): Boolean {
            val before = scheduled.size
            receiver(server, connection, FriendlyByteBuf(Unpooled.buffer()).apply { writeUtf(json.encodeToString(Unit.serializer(), Unit)) })
            return scheduled.size > before
        }
        val channelLimiter = checkNotNull(C2SChannel::class.java.getDeclaredField("limiter").apply { isAccessible = true }.get(channel))
        withStoppedClock(channelLimiter, "nanoTime") {
            repeat(limit.burst) { assertTrue(accepted(firstConnection), "a request within the burst was dropped") }
            assertFalse(accepted(firstConnection), "a request over the burst was accepted")

            val secondConnection = listener(player(playerId, server))

            repeat(limit.burst) { assertTrue(accepted(secondConnection), "the new connection did not get its own quota") }
            assertFalse(accepted(firstConnection), "the old connection's quota was restored")
        }
    }

    /**
     * 經由開啟的存檔送出玩家離線事件後，牌譜查詢准入立刻接受這位玩家的新要求，其他玩家仍在忙碌中。
     *
     * - 兩位玩家各持有一個尚未釋放的工作權杖；全伺服器的工作上限留有空位，忙碌只來自各自的權杖。
     * - 拒絕回覆的節流也一起清除：離線前不再回覆，離線後立刻可以回覆。
     * - 工作權杖的判定不依賴經過的時間；拒絕回覆的節流有時間間隔，它的時鐘在第一次使用之前換成停住的時鐘，節流不會在測試途中到期。
     */
    @Test
    fun `a disconnect through the opened world clears only that player's history query admission`() {
        val koin = startProduction()
        val loader = CapturingServerEvents()
        WorldRuntimeLifecycle(koin = koin, developmentTools = emptyList()).install(loader.events)
        val server = allocate(DedicatedServer::class.java)
        playerTable(server)
        loader.fire("onServerAboutToStart", server)
        val runtime = assertNotNull(koin.get<WorldRuntimeHolder>().findOwnedBy(server)).also { it.advanceAdmission(WorldAdmission.READY) }
        val admission = runtime.services.historyQueries.admission
        val leaving = player(Uuid.random(), server)
        val staying = player(Uuid.random(), server)
        val players = listOf(leaving, staying).map { it.uuid.toKotlinUuid() }
        withStoppedClock(admission, "now") {
            players.forEach { id -> assertIs<HistoryQueryAdmission.Admission.Accepted>(admission.acquire(id)) }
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
        }
    }

    /** 正常離線（玩家表中就是離線的這條連線）清除這位玩家的牌譜查詢權杖、拒絕回覆節流與 AI 擺放名額，作為晚到離線的對照。 */
    @Test
    fun `a normal disconnect clears the player's request state`() {
        assertEquals(DisconnectObservation(historyAccepted = true, rejectionReplyAllowed = true, placementAccepted = true), observeDisconnect(late = false))
    }

    /** 同一位玩家的新連線已在玩家表中時，舊連線晚到的離線不清除新連線的牌譜查詢權杖、拒絕回覆節流與 AI 擺放名額。 */
    @Test
    fun `a late disconnect of an old connection keeps the new connection's request state`() {
        assertEquals(DisconnectObservation(historyAccepted = false, rejectionReplyAllowed = false, placementAccepted = false), observeDisconnect(late = true))
    }

    /**
     * 讓同一位玩家的兩條連線之一離線，觀察離線後這位玩家的請求狀態。
     *
     * - 離線前：牌譜查詢持有一個尚未釋放的工作權杖、拒絕回覆已被節流、AI 擺放名額已用完。
     * - AI 擺放名額換成時鐘停住的同一種名額計算，不會在測試途中恢復。
     * - 拒絕回覆的節流有時間間隔，它的時鐘在第一次使用之前換成停住的時鐘，節流不會在測試途中到期。
     *
     * @param late `true` 時玩家表中是新連線，離線的是舊連線；`false` 時玩家表中就是離線的連線。
     * @return 離線後的觀察結果。
     */
    private fun observeDisconnect(late: Boolean): DisconnectObservation {
        val koin = startProduction()
        val loader = CapturingServerEvents()
        WorldRuntimeLifecycle(koin = koin, developmentTools = emptyList()).install(loader.events)
        val server = allocate(DedicatedServer::class.java)
        val table = playerTable(server)
        loader.fire("onServerAboutToStart", server)
        val runtime = assertNotNull(koin.get<WorldRuntimeHolder>().findOwnedBy(server)).also { it.advanceAdmission(WorldAdmission.READY) }
        val admission = runtime.services.historyQueries.admission
        val placement = placementQuota(runtime)
        val playerId = Uuid.random()
        val leaving = player(playerId, server).also(::listener)
        val newer = player(playerId, server).also(::listener)
        table[leaving.uuid] = if (late) newer else leaving
        return withStoppedClock(admission, "now") {
            assertIs<HistoryQueryAdmission.Admission.Accepted>(admission.acquire(playerId))
            assertEquals(HistoryQueryAdmission.Admission.Busy, admission.acquire(playerId))
            assertTrue(admission.shouldSendRejection(playerId), "the first rejection reply was throttled")
            assertFalse(admission.shouldSendRejection(playerId), "a repeated rejection reply was not throttled")
            repeat(C2SRateLimits.seatPlacement.burst) { assertTrue(placement(playerId), "a placement within the burst was dropped") }
            assertFalse(placement(playerId), "a placement over the burst was accepted")

            loader.fire("onPlayerDisconnect", leaving)

            DisconnectObservation(
                historyAccepted = admission.acquire(playerId) is HistoryQueryAdmission.Admission.Accepted,
                rejectionReplyAllowed = admission.shouldSendRejection(playerId),
                placementAccepted = placement(playerId),
            )
        }
    }

    /**
     * 把 AI 擺放服務的名額計算換成時鐘停住的同一種計算，並回傳它的判斷。服務與名額計算都只在主模組內可見，以反射存取。
     *
     * @param runtime 執行環境。
     * @return 以玩家 UUID 嘗試使用一個名額，接受時為 `true`。
     */
    private fun placementQuota(runtime: WorldRuntime): (Uuid) -> Boolean {
        val service = WorldEntryServices::class.java.getDeclaredField("aiSeatPlacement").apply { isAccessible = true }.get(runtime.services)
        val original = service.javaClass.getDeclaredField("limiter").apply { isAccessible = true }.get(service)
        val stoppedClock: () -> Long = { 0L }
        val limiter = original.javaClass.getConstructor(C2SRateLimits.seatPlacement.javaClass, Function0::class.java).newInstance(C2SRateLimits.seatPlacement, stoppedClock)
        put(service, service.javaClass, "limiter", limiter)
        val tryAcquire = limiter.javaClass.getMethod("tryAcquire", Uuid::class.java)
        return { id -> tryAcquire.invoke(limiter, id).javaClass.simpleName == "Accepted" }
    }

    /**
     * 把 [target] 的時間來源欄位換成停住的時鐘再執行 [block]，結束時換回原本的時間來源。名額與節流只在時間前進時恢復或到期，
     * 換掉之後結果與測試執行多久無關。必須在 [target] 第一次讀取時間之前呼叫。
     *
     * @param T [block] 的結果型別。
     * @param target 持有時間來源的物件。
     * @param field 型別為 `() -> Long` 的時間來源欄位名稱。
     * @param block 在時鐘停住期間執行的內容。
     * @return [block] 的結果。
     */
    private fun <T> withStoppedClock(target: Any, field: String, block: () -> T): T {
        val original = checkNotNull(target.javaClass.getDeclaredField(field).apply { isAccessible = true }.get(target))
        val stoppedClock: () -> Long = { 0L }
        put(target, target.javaClass, field, stoppedClock)
        try {
            return block()
        } finally {
            put(target, target.javaClass, field, original)
        }
    }

    /**
     * 離線後這位玩家的請求狀態。
     *
     * @property historyAccepted 牌譜查詢立刻接受新的要求（權杖已清除）。
     * @property rejectionReplyAllowed 拒絕回覆可以再送（節流已清除）。
     * @property placementAccepted AI 擺放立刻接受（名額已清除）。
     */
    private data class DisconnectObservation(val historyAccepted: Boolean, val rejectionReplyAllowed: Boolean, val placementAccepted: Boolean)
}
