package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.preview

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 驗證預覽失敗後的等待與記錄上限。 */
class PreviewRetriesTest {
    private var now = 100L
    private val retries = PreviewRetries<Int> { now }

    @Test
    fun `a failed preview waits until the retry time`() {
        assertFalse(retries.isWaiting(1))

        retries.record(1, created = false)
        assertTrue(retries.isWaiting(1))
        assertFalse(retries.isWaiting(2))

        now += PreviewRetries.RETRY_TICKS - 1
        assertTrue(retries.isWaiting(1))
        now++
        assertFalse(retries.isWaiting(1))
    }

    @Test
    fun `a created preview or a cleared record no longer waits`() {
        retries.postpone(1)
        retries.postpone(2)

        retries.record(1, created = true)
        assertFalse(retries.isWaiting(1))
        assertTrue(retries.isWaiting(2))

        retries.clear()
        assertFalse(retries.isWaiting(2))
    }

    @Test
    fun `the earliest failure is forgotten beyond the capacity`() {
        repeat(PreviewRetries.CAPACITY) { retries.postpone(it) }
        retries.postpone(1)
        assertTrue(retries.isWaiting(0))

        retries.postpone(PreviewRetries.CAPACITY)
        assertFalse(retries.isWaiting(0))
        assertTrue((1..PreviewRetries.CAPACITY).all(retries::isWaiting))
    }
}
