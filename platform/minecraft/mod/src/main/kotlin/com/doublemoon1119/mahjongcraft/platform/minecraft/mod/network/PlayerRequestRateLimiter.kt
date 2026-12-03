package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network

import java.util.concurrent.ConcurrentHashMap
import kotlin.uuid.Uuid

/**
 * 依 [C2SRateLimit.PerPlayer] 決定每位玩家的要求是否接受，以玩家 UUID 計數。可由多個執行緒同時呼叫。
 *
 * 用於存檔內的伺服器端互動（例如 AI 擺放），名額由擁有它的服務在玩家離線時以 [forget] 清除；封包頻道依連線計數，
 * 見 [ConnectionRequestRateLimiter]。
 *
 * @property limit 頻率限制。
 * @property nanoTime 單調遞增的時間來源，單位為奈秒。
 */
internal class PlayerRequestRateLimiter(
    private val limit: C2SRateLimit.PerPlayer,
    private val nanoTime: () -> Long = System::nanoTime,
) {
    /** 每位玩家的名額。 */
    private val quotas = ConcurrentHashMap<Uuid, RequestQuota>()

    /**
     * 嘗試接受 [playerId] 的一個要求。
     *
     * @param playerId 送出要求的玩家。
     * @return 接受或丟棄的結果。
     */
    fun tryAcquire(playerId: Uuid): RequestQuotaResult {
        val quota = quotas.computeIfAbsent(playerId) { RequestQuota(limit, nanoTime()) }
        // 在名額的鎖內取時間，先取時間後搶到鎖的呼叫不會用比較舊的時間。
        return synchronized(quota) { quota.tryAcquire(nanoTime()) }
    }

    /**
     * 移除玩家的名額紀錄，例如玩家離線時。
     *
     * @param playerId 要移除的玩家。
     */
    fun forget(playerId: Uuid) {
        quotas.remove(playerId)
    }
}
