package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network

/**
 * 一個計數對象（例如一條連線或一位玩家）目前的要求名額，依 [C2SRateLimit.PerPlayer] 恢復。不自己同步，由持有者在鎖內呼叫。
 *
 * - 每經過一個恢復間隔恢復一個名額，不超過連續上限。
 * - 被丟棄的要求每個恢復間隔最多回報一次需要記錄。
 *
 * @property limit 頻率限制。
 * @param now 建立時的時間，單位為奈秒。
 */
internal class RequestQuota(private val limit: C2SRateLimit.PerPlayer, now: Long) {
    /** 目前可用的名額。 */
    private var tokens: Int = limit.burst

    /** 上次計算恢復名額的時間。 */
    private var refilledAt: Long = now

    /** 上次回報丟棄需要記錄的時間。尚未回報時為 null。 */
    private var dropReportedAt: Long? = null

    /** 恢復一個名額所需的奈秒數。 */
    private val refillNanos: Long = limit.refillInterval.inWholeNanoseconds.coerceAtLeast(1)

    /**
     * 嘗試使用一個名額。
     *
     * @param now 目前時間，單位為奈秒。
     * @return 接受或丟棄的結果。
     */
    fun tryAcquire(now: Long): RequestQuotaResult {
        val refilled = (now - refilledAt) / refillNanos
        if (refilled > 0) {
            tokens = (tokens + refilled).coerceAtMost(limit.burst.toLong()).toInt()
            refilledAt += refilled * refillNanos
        }
        if (tokens > 0) {
            tokens--
            return RequestQuotaResult.Accepted
        }
        val shouldLog = dropReportedAt?.let { now - it >= refillNanos } ?: true
        if (shouldLog) dropReportedAt = now
        return RequestQuotaResult.Dropped(shouldLog)
    }
}

/** 一次要求的處理結果。 */
internal sealed interface RequestQuotaResult {
    /** 要求被接受。 */
    data object Accepted : RequestQuotaResult

    /**
     * 要求超過頻率限制而被丟棄。
     *
     * @property shouldLog 這次丟棄是否需要記錄。同一個計數對象每個恢復間隔最多一次。
     */
    data class Dropped(val shouldLog: Boolean) : RequestQuotaResult
}
