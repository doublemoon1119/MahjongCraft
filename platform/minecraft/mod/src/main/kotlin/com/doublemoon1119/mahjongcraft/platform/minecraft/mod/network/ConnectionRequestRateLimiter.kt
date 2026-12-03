package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network

import java.lang.ref.ReferenceQueue
import java.lang.ref.WeakReference

/**
 * 依 [C2SRateLimit.PerPlayer] 決定每條連線的要求是否接受。可由網路執行緒同時呼叫。
 *
 * - 以收件的連線物件計數，以物件身分比對（不看 `equals`）；重新登入是新的連線，有一份新的名額，同一條連線上重生沿用原本的名額。
 * - 只以弱參照持有連線物件，值只存名額、不反向持有連線；連線不再使用後，它的名額在之後的呼叫中移除，不需要離線清除。
 *
 * @property limit 頻率限制。
 * @property nanoTime 單調遞增的時間來源，單位為奈秒。
 */
internal class ConnectionRequestRateLimiter(
    private val limit: C2SRateLimit.PerPlayer,
    private val nanoTime: () -> Long = System::nanoTime,
) {
    /** 每條連線的名額。查找、更新、移除已回收的連線與取時間都在這個表的鎖內。 */
    private val quotas = HashMap<ConnectionKey, RequestQuota>()

    /** 連線物件被回收後，它的鍵會排進這裡。 */
    private val collected = ReferenceQueue<Any>()

    /**
     * 嘗試接受 [connection] 的一個要求。
     *
     * @param connection 收件的連線物件。
     * @return 接受或丟棄的結果。
     */
    fun tryAcquire(connection: Any): RequestQuotaResult = synchronized(quotas) {
        expungeCollected()
        val now = nanoTime()
        quotas.getOrPut(ConnectionKey(connection, collected)) { RequestQuota(limit, now) }.tryAcquire(now)
    }

    /** @return 目前保存名額的連線數（包含已回收、尚未移除的）。只給測試確認不會持有連線。 */
    internal fun trackedCount(): Int = synchronized(quotas) {
        expungeCollected()
        quotas.size
    }

    /** 移除連線物件已被回收的名額。必須在鎖內呼叫。 */
    private fun expungeCollected() {
        while (true) {
            val key = collected.poll() ?: return
            quotas.remove(key)
        }
    }

    /**
     * 以物件身分比對連線的弱參照鍵。連線被回收後只與自己相等。
     *
     * @param connection 連線物件。
     * @param queue 回收後排入的佇列。
     */
    private class ConnectionKey(connection: Any, queue: ReferenceQueue<Any>) : WeakReference<Any>(connection, queue) {
        /** 建立時的身分雜湊，回收後仍不變。 */
        private val hash: Int = System.identityHashCode(connection)

        override fun hashCode(): Int = hash

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is ConnectionKey) return false
            val referent = get() ?: return false
            return referent === other.get()
        }
    }
}
