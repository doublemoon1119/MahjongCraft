package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** 等待的刻數上限要伺服器與用戶端都跑滿才算超過，而且不漏掉已經成立的條件。 */
class AutotestTickLimitTest {
    /** 伺服器目前的刻數。開始時不是 0，確認只計算開始等待之後的刻數。 */
    private var serverTicks = 1_000L

    /** 用戶端目前的刻數。 */
    private var clientTicks = 500L

    /** 上限為 100 刻的等待。 */
    private val limit = AutotestTickLimit(maxTicks = 100, serverTicks = { serverTicks }, clientTicks = { clientTicks })

    /** 伺服器跑得比用戶端快很多時繼續等，用戶端跟上後等到。 */
    @Test
    fun `a slow client keeps the wait open until it catches up`() = runBlocking {
        serverTicks += 10_000
        clientTicks += 20
        assertIs<AutotestWaitOutcome.Pending>(limit.poll { false })
        clientTicks += 1
        assertEquals(AutotestWaitOutcome.Ready(Unit), limit.poll { true })
    }

    /** 用戶端跑得比伺服器快很多時繼續等。 */
    @Test
    fun `a slow server keeps the wait open`() = runBlocking<Unit> {
        serverTicks += 100
        clientTicks += 10_000
        assertIs<AutotestWaitOutcome.Pending>(limit.poll { false })
    }

    /** 兩端都超過上限而條件仍不成立時失敗，原因寫出兩端的刻數。 */
    @Test
    fun `the wait fails once both sides pass the limit`() = runBlocking {
        serverTicks += 340
        clientTicks += 101
        assertEquals(AutotestWaitOutcome.Failed("No result after 340 server ticks and 101 client ticks (limit 100)"), limit.poll { false })
    }

    /** 兩次檢查之間停頓到兩端都超過上限時，已經成立的條件仍算等到。 */
    @Test
    fun `a condition that holds after a long stall still counts`() = runBlocking {
        serverTicks += 5_000
        clientTicks += 5_000
        assertEquals(AutotestWaitOutcome.Ready(Unit), limit.poll { true })
    }

    /** 檢查條件期間才超過上限時，還要再檢查一次才失敗。 */
    @Test
    fun `ticks that pass during a check do not end the wait`() = runBlocking<Unit> {
        val outcome = limit.poll {
            serverTicks += 200
            clientTicks += 200
            false
        }
        assertIs<AutotestWaitOutcome.Pending>(outcome)
        assertIs<AutotestWaitOutcome.Failed>(limit.poll { false })
    }
}
