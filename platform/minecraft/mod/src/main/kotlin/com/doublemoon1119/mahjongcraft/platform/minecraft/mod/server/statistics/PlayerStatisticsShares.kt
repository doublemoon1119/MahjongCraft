package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.statistics

import kotlin.time.Duration
import kotlin.uuid.Uuid

/**
 * 玩家目前的對局數據分享。期限跟著玩家計算，不分訊息：再分享一次會讓先前的訊息一起延長。
 *
 * 只保存在記憶體，關閉存檔後全部失效。可從任何執行緒使用。
 *
 * @property now 計算期限的單調時間來源。
 */
internal class PlayerStatisticsShares(private val now: () -> Duration) {
    /** 以玩家 UUID 索引的最近一次分享。只在持有這個物件的鎖時讀寫。 */
    private val shares = mutableMapOf<Uuid, Share>()

    /**
     * 分享並重新計算期限。
     *
     * @param playerId 分享的玩家。
     * @param interval 兩次分享之間的最短間隔。
     * @param duration 分享的有效時間。
     * @return 間隔還沒過而沒有分享時為 false。
     */
    @Synchronized
    fun share(playerId: Uuid, interval: Duration, duration: Duration): Boolean {
        if (cooldown(playerId, interval) > Duration.ZERO) return false
        val time = now()
        shares[playerId] = Share(sharedAt = time, expiresAt = time + duration)
        return true
    }

    /**
     * 停止分享。分享間隔照常計算。
     *
     * @param playerId 玩家。
     */
    @Synchronized
    fun stop(playerId: Uuid) {
        shares.computeIfPresent(playerId) { _, share -> share.copy(expiresAt = share.sharedAt) }
    }

    /**
     * 分享還有多久失效。
     *
     * @param playerId 玩家。
     * @return 剩餘時間。沒有正在分享時為 null。
     */
    @Synchronized
    fun remaining(playerId: Uuid): Duration? = shares[playerId]?.let { it.expiresAt - now() }?.takeIf { it > Duration.ZERO }

    /**
     * 還要多久才能再分享。
     *
     * @param playerId 玩家。
     * @param interval 兩次分享之間的最短間隔。
     * @return 剩餘時間。可以分享時為 0。
     */
    @Synchronized
    fun cooldown(playerId: Uuid, interval: Duration): Duration = shares[playerId]?.let { (it.sharedAt + interval - now()).coerceAtLeast(Duration.ZERO) } ?: Duration.ZERO

    /**
     * 一位玩家最近一次的分享。
     *
     * @property sharedAt 分享的時間。
     * @property expiresAt 失效的時間。
     */
    private data class Share(val sharedAt: Duration, val expiresAt: Duration)
}
