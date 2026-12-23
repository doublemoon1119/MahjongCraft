package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.replay

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 驗證回放音效的預設值、開關與恢復預設值。 */
class HistoryReplaySoundSettingsTest {
    /** 預設只關閉宣告語音。 */
    @Test
    fun `only calls are off by default`() {
        val sounds = HistoryReplaySoundSettings()

        assertTrue(sounds.isDefault)
        assertEquals(listOf(HistoryReplaySoundCategory.CALLS), HistoryReplaySoundCategory.entries.filterNot(sounds::isOn))
    }

    /** 每種聲音各自開關，改回預設值不算改過，恢復預設值時全部還原。 */
    @Test
    fun `categories switch on their own and reset together`() {
        val sounds = HistoryReplaySoundSettings()
        sounds.set(HistoryReplaySoundCategory.CALLS, on = true)
        sounds.set(HistoryReplaySoundCategory.TILES, on = false)

        assertTrue(sounds.isOn(HistoryReplaySoundCategory.CALLS))
        assertFalse(sounds.isOn(HistoryReplaySoundCategory.TILES))
        assertTrue(sounds.isOn(HistoryReplaySoundCategory.REVEALS))
        sounds.set(HistoryReplaySoundCategory.TILES, on = true)
        assertFalse(sounds.isDefault)
        sounds.reset()

        assertTrue(sounds.isDefault)
        assertFalse(sounds.isOn(HistoryReplaySoundCategory.CALLS))
    }
}
