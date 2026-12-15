package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation

import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.ReturnToRoomHold
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.ServerHolder
import kotlinx.coroutines.CompletableDeferred
import java.util.concurrent.ConcurrentHashMap
import kotlin.uuid.Uuid

/**
 * 讓自動測試在對局自然結束、場地轉回房間之前停下，記下場地還是那一場時的狀態。
 *
 * - 準備好的場地下一次回房時停住，直到 [release]；沒有準備的場地照常回房。
 * - 每次準備只停一次：放行（包括還沒停住就放行）之後取消準備。
 * - 停住時記下主世界的遊戲時間，讓測試比對回房嘗試的時機，不受輪詢延遲影響。
 *
 * @property serverHolder 取得停住當下的遊戲時間。
 */
internal class DebugReturnToRoomGate(private val serverHolder: ServerHolder) : ReturnToRoomHold {
    /**
     * 一次準備好的等待。
     *
     * @property released 放行時完成。
     */
    private class Hold(val released: CompletableDeferred<Unit> = CompletableDeferred()) {
        /** 停住的那一場；還沒停住時為 null。 */
        @Volatile var matchId: Uuid? = null

        /** 停住時主世界的遊戲時間；還沒停住或沒有伺服器時為 null。 */
        @Volatile var gameTime: Long? = null
    }

    /** 各場地準備好的等待。 */
    private val holds = ConcurrentHashMap<Uuid, Hold>()

    /**
     * 準備在場地下一次回房之前停住。
     *
     * @param venueId 場地。
     */
    fun arm(venueId: Uuid) {
        holds.put(venueId, Hold())?.released?.complete(Unit)
    }

    /**
     * 場地停住的那一場。
     *
     * @param venueId 場地。
     * @return 停住的場次；沒有停住時為 null。
     */
    fun heldMatch(venueId: Uuid): Uuid? = holds[venueId]?.matchId

    /**
     * 場地停住時主世界的遊戲時間。
     *
     * @param venueId 場地。
     * @return 停住時的遊戲時間；沒有停住或停住時沒有伺服器時為 null。
     */
    fun heldAtGameTime(venueId: Uuid): Long? = holds[venueId]?.gameTime

    /**
     * 放行場地並取消準備。沒有準備時什麼都不做。
     *
     * @param venueId 場地。
     */
    fun release(venueId: Uuid) {
        holds.remove(venueId)?.released?.complete(Unit)
    }

    override suspend fun beforeReturn(venueId: Uuid, matchId: Uuid) {
        val hold = holds[venueId] ?: return
        hold.gameTime = serverHolder.current()?.overworld()?.gameTime
        hold.matchId = matchId
        hold.released.await()
    }
}
