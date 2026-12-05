package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import kotlinx.coroutines.withContext
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import net.minecraft.server.network.ServerGamePacketListenerImpl
import java.util.UUID
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 一個請求的回覆對象：送出請求的存檔、玩家與收件的連線。只用來送出這個請求的結果，不用於已提交狀態的通知。
 *
 * - 實際送出時在伺服器主執行緒重驗：存檔仍就緒且仍是發布中的那一個、玩家目前的連線仍是同一條而且仍接受訊息。
 * - 同一條連線上重生時照送，送給重生後的玩家物件；重新登入、離線、存檔停止或換代時不送。
 * - 處理途中每次 suspend 或 I/O 之後都要在送出前再透過它取得玩家，不保留之前取得的玩家物件。
 *
 * @property gate 送出請求的存檔的回覆閘門。
 * @property server 收到請求的伺服器。
 * @property listener 收件的連線處理器。
 */
@MahjongCraftInternalApi
class PlayerReplyTarget internal constructor(
    private val gate: WorldReplyGate,
    private val server: MinecraftServer,
    private val listener: ServerGamePacketListenerImpl,
) {
    /** 建立時記下的玩家 UUID。 */
    private val javaPlayerId: UUID = listener.player.uuid

    /** 送出請求的玩家。 */
    val playerId: Uuid = javaPlayerId.toKotlinUuid()

    /**
     * 取得仍可收到這個請求結果的玩家。必須在伺服器主執行緒呼叫。
     *
     * @return 重驗都通過時回傳玩家表中目前的玩家；否則為 null。
     */
    fun currentPlayer(): ServerPlayer? {
        if (!gate.isOpen()) return null
        return WorldPacketRoutes.currentPlayerOf(server, listener, javaPlayerId)
    }

    /**
     * 重驗通過時把結果送給目前的玩家。必須在伺服器主執行緒呼叫。
     *
     * @param send 以目前的玩家送出結果。
     * @return 有送出時為 `true`。
     */
    inline fun sendIfCurrent(send: (ServerPlayer) -> Unit): Boolean {
        val player = currentPlayer() ?: return false
        send(player)
        return true
    }

    /**
     * 從任何執行緒呼叫：切到伺服器主執行緒重驗，通過時把結果送給目前的玩家。
     *
     * @param send 以目前的玩家送出結果。
     * @return 有送出時為 `true`。
     */
    suspend fun send(send: (ServerPlayer) -> Unit): Boolean = withContext(gate.mainDispatcher) { sendIfCurrent(send) }

    /**
     * 判斷請求是否來自指定的連線。
     *
     * @param connection 要比對的原生連線處理器。
     * @return 是同一個連線處理器時為 `true`。
     */
    internal fun isFrom(connection: ServerGamePacketListenerImpl): Boolean = listener === connection

    /** 是否已經在主執行緒開始過 [sendOnce]。只在伺服器主執行緒讀寫。 */
    private var onceAttempted = false

    /**
     * 從任何執行緒呼叫：切到伺服器主執行緒，這個回覆對象還沒開始過 [sendOnce] 時重驗並送出。
     *
     * - 在主執行緒、即將重驗之前才記下已開始；切到主執行緒之前被取消時不算開始過，之後可再呼叫。
     * - 已開始過（包括重驗沒通過、送出途中拋錯）時不再送。
     *
     * @param send 以目前的玩家送出結果。
     * @return 這次有送出時為 `true`。
     */
    suspend fun sendOnce(send: (ServerPlayer) -> Unit): Boolean = withContext(gate.mainDispatcher) {
        if (onceAttempted) return@withContext false
        onceAttempted = true
        sendIfCurrent(send)
    }
}
