package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.preview

/**
 * 建立或繪製失敗的預覽何時可以重試。記錄數量有上限，超過時先忘掉最早失敗的一筆。
 *
 * @param K 預覽的識別。
 * @property now 目前的 tick。
 */
internal class PreviewRetries<K : Any>(private val now: () -> Long) {
    /** 各預覽下次可以重試的 tick。 */
    private val retryAt = linkedMapOf<K, Long>()

    /**
     * 是否還在等待重試。
     *
     * @param key 預覽的識別。
     * @return 失敗後還沒到重試的時間時為 true。
     */
    fun isWaiting(key: K): Boolean = now() < retryAt.getOrElse(key) { return false }

    /**
     * 記下一次失敗，等 [RETRY_TICKS] 後才能重試。
     *
     * @param key 失敗的預覽。
     */
    fun postpone(key: K) {
        if (retryAt.size >= CAPACITY && key !in retryAt) retryAt.remove(retryAt.keys.first())
        retryAt[key] = now() + RETRY_TICKS
    }

    /**
     * 依建立結果更新記錄：建立成功時忘掉先前的失敗，否則延後重試。
     *
     * @param key 建立的預覽。
     * @param created 是否建立成功。
     */
    fun record(key: K, created: Boolean) {
        if (created) retryAt.remove(key) else postpone(key)
    }

    /** 忘掉全部失敗。 */
    fun clear() {
        retryAt.clear()
    }

    /** 重試的時間與記錄上限。 */
    companion object {
        /** 最多記住的失敗數量。 */
        const val CAPACITY: Int = 64

        /** 失敗後等待重試的 tick 數。 */
        const val RETRY_TICKS: Long = 40L
    }
}
