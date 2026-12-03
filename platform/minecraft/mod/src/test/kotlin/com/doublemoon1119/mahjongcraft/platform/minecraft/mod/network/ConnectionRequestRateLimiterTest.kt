package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.milliseconds

/** 驗證每條連線的要求頻率限制：連續上限、隨時間恢復、丟棄紀錄節流與新連線的名額。 */
class ConnectionRequestRateLimiterTest {
    /** 測試用的時間，單位為奈秒。 */
    private var now = 0L

    private val limiter = ConnectionRequestRateLimiter(
        limit = C2SRateLimit.PerPlayer(burst = 2, refillInterval = 100.milliseconds),
        nanoTime = { now },
    )

    /** 一條連線。 */
    private val player = Any()

    /** 另一條連線。 */
    private val otherPlayer = Any()

    /** 超過連續上限的要求被丟棄。其他連線的名額不受影響。 */
    @Test
    fun `requests beyond the burst are dropped per connection`() {
        assertEquals(RequestQuotaResult.Accepted, limiter.tryAcquire(player))
        assertEquals(RequestQuotaResult.Accepted, limiter.tryAcquire(player))
        assertEquals(RequestQuotaResult.Dropped(shouldLog = true), limiter.tryAcquire(player))
        assertEquals(RequestQuotaResult.Accepted, limiter.tryAcquire(otherPlayer))
    }

    /** 每經過一個恢復間隔恢復一個名額，且不超過連續上限。 */
    @Test
    fun `quota recovers over time up to the burst`() {
        repeat(2) { limiter.tryAcquire(player) }

        now += 100.milliseconds.inWholeNanoseconds
        assertEquals(RequestQuotaResult.Accepted, limiter.tryAcquire(player))
        assertEquals(RequestQuotaResult.Dropped(shouldLog = true), limiter.tryAcquire(player))

        now += 1_000.milliseconds.inWholeNanoseconds
        repeat(2) { assertEquals(RequestQuotaResult.Accepted, limiter.tryAcquire(player)) }
        assertEquals(RequestQuotaResult.Dropped(shouldLog = true), limiter.tryAcquire(player))
    }

    /** 持續被丟棄的要求每個恢復間隔最多回報一次需要記錄。 */
    @Test
    fun `dropped requests are reported at most once per refill interval`() {
        repeat(2) { limiter.tryAcquire(player) }

        assertEquals(RequestQuotaResult.Dropped(shouldLog = true), limiter.tryAcquire(player))
        assertEquals(RequestQuotaResult.Dropped(shouldLog = false), limiter.tryAcquire(player))
        now += 50.milliseconds.inWholeNanoseconds
        assertEquals(RequestQuotaResult.Dropped(shouldLog = false), limiter.tryAcquire(player))
        now += 99.milliseconds.inWholeNanoseconds
        assertEquals(RequestQuotaResult.Accepted, limiter.tryAcquire(player))
        assertEquals(RequestQuotaResult.Dropped(shouldLog = true), limiter.tryAcquire(player))
    }

    /** 新的連線（例如重新登入）有自己完整的名額；同一個連線物件沿用原本的名額。 */
    @Test
    fun `a new connection gets the full burst while the same connection keeps its count`() {
        repeat(2) { limiter.tryAcquire(player) }

        assertEquals(RequestQuotaResult.Dropped(shouldLog = true), limiter.tryAcquire(player))
        val reconnected = Any()
        repeat(2) { assertEquals(RequestQuotaResult.Accepted, limiter.tryAcquire(reconnected)) }
    }

    /** 以物件身分計數：兩個彼此相等（`equals` 與雜湊都相同）但不是同一個物件的連線各有自己的名額。 */
    @Test
    fun `connections that are equal but distinct get separate quotas`() {
        val first = AlwaysEqual()
        val second = AlwaysEqual()
        repeat(2) { limiter.tryAcquire(first) }

        assertEquals(RequestQuotaResult.Dropped(shouldLog = true), limiter.tryAcquire(first))
        repeat(2) { assertEquals(RequestQuotaResult.Accepted, limiter.tryAcquire(second)) }
        assertEquals(2, limiter.trackedCount())
    }

    /** 與任何同型物件都相等、雜湊固定的物件。 */
    private class AlwaysEqual {
        override fun equals(other: Any?): Boolean = other is AlwaysEqual

        override fun hashCode(): Int = 1
    }

    /** 識別字串不可空白且有長度上限。 */
    @Test
    fun `client request ids must be non blank and bounded`() {
        assertEquals(true, ClientRequestIds.isValid("x".repeat(ClientRequestIds.MAX_LENGTH)))
        assertEquals(false, ClientRequestIds.isValid("x".repeat(ClientRequestIds.MAX_LENGTH + 1)))
        assertEquals(false, ClientRequestIds.isValid(" "))
    }
}
