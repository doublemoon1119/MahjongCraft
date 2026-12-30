package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.statistics

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/** 驗證分享的期限跟著玩家計算，以及分享間隔。 */
class PlayerStatisticsSharesTest {
    private var now = Duration.ZERO
    private val shares = PlayerStatisticsShares { now }
    private val player = Uuid.random()

    /** 再分享一次會重新計算期限，間隔內不能分享。 */
    @Test
    fun `sharing again restarts the time`() {
        assertTrue(share())
        now += 5.seconds
        assertFalse(share())
        assertEquals(5.seconds, shares.cooldown(player, INTERVAL))
        now += 5.seconds
        assertTrue(share())
        assertEquals(DURATION, shares.remaining(player))

        now += DURATION
        assertNull(shares.remaining(player))
        assertNull(shares.remaining(Uuid.random()))
    }

    /** 停止分享後立即失效，間隔照常計算。 */
    @Test
    fun `stopping ends the share but keeps the interval`() {
        shares.stop(player)
        assertTrue(share())
        now += 1.seconds
        shares.stop(player)

        assertNull(shares.remaining(player))
        assertFalse(share())
        now += 9.seconds
        assertTrue(share())
    }

    /** @return 是否分享成功。 */
    private fun share() = shares.share(player, INTERVAL, DURATION)

    private companion object {
        /** 分享間隔。 */
        val INTERVAL = 10.seconds

        /** 分享的有效時間。 */
        val DURATION = 10.minutes
    }
}
