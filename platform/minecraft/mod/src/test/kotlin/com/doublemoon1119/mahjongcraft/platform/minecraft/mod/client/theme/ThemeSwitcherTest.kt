package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.theme

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 主題的切換，以及失敗時的還原。 */
class ThemeSwitcherTest {
    /** 測試用的資源包清單。 */
    private val packs = FakeResourcePackSelection(PREVIOUS)

    /** 測試對象。 */
    private val switcher = ThemeSwitcher(packs)

    /** 收到的結果。 */
    private val results = mutableListOf<ThemeSwitchResult>()

    init {
        packs.onCleared = switcher::savePrevious
    }

    /** 載入成功後才存檔並交出結果。 */
    @Test
    fun `a theme is saved after it has loaded`() {
        assertTrue(switch("wood"))
        switcher.tick()
        assertTrue(switcher.isSwitching)
        assertEquals(emptyList(), results)
        assertEquals(PREVIOUS, packs.saved)

        packs.finishReload()
        switcher.tick()
        assertEquals(listOf(ThemeSwitchResult.APPLIED), results)
        assertEquals(listOf("vanilla", "wood", "player"), packs.saved)
        assertEquals("wood", switcher.activeTheme()?.id)
        assertFalse(switcher.isSwitching)
    }

    /** 改回預設外觀時關閉主題。 */
    @Test
    fun `the default look turns the theme off`() {
        packs.ids = listOf("vanilla", "player", "wood")
        assertTrue(switch(null))
        packs.finishReload()
        switcher.tick()
        assertEquals(listOf(ThemeSwitchResult.APPLIED), results)
        assertEquals(PREVIOUS, packs.saved)
        assertNull(switcher.activeTheme())
    }

    /** 選擇已經生效的主題時不重新載入。 */
    @Test
    fun `choosing the active theme does not reload`() {
        packs.ids = listOf("vanilla", "wood", "player")
        assertTrue(switch("wood"))
        assertEquals(listOf(ThemeSwitchResult.APPLIED), results)
        assertEquals(emptyList(), packs.reloads)
    }

    /** 主題在選擇之後被刪除時，不改變任何設定。 */
    @Test
    fun `a missing theme changes nothing`() {
        packs.onRefresh = { packs.themeIds -= "wood" }
        assertTrue(switch("wood"))
        assertEquals(listOf(ThemeSwitchResult.UNAVAILABLE), results)
        assertEquals(emptyList(), packs.reloads)
        assertEquals(PREVIOUS, packs.ids)
    }

    /** 載入失敗時立即存回原本的清單，等遊戲自行重新載入完才還原。 */
    @Test
    fun `a failed theme restores the previous packs`() {
        switch("wood")
        packs.failReload()
        assertEquals(PREVIOUS, packs.saved)
        switcher.tick()
        assertEquals(1, packs.reloads.size)

        packs.finishRecovery()
        switcher.tick()
        assertEquals(listOf(listOf("vanilla", "wood", "player"), PREVIOUS), packs.reloads)
        assertEquals(PREVIOUS, packs.saved)
        assertEquals(emptyList(), results)

        packs.finishReload()
        switcher.tick()
        assertEquals(listOf(ThemeSwitchResult.RESTORED), results)
        assertEquals(PREVIOUS, packs.ids)
    }

    /** 還原也失敗時停手，保留遊戲處理後的狀態。 */
    @Test
    fun `a failed restore is not tried again`() {
        switch("wood")
        repeat(2) {
            packs.failReload()
            packs.finishRecovery()
            switcher.tick()
        }
        repeat(3) { switcher.tick() }
        assertEquals(listOf(ThemeSwitchResult.RESTORE_FAILED), results)
        assertEquals(2, packs.reloads.size)
        assertEquals(listOf("vanilla"), packs.saved)
        assertFalse(switcher.isSwitching)
    }

    /** 不是更換主題造成的載入失敗，不改變遊戲的處理。 */
    @Test
    fun `a failure without a switch is left to the game`() {
        packs.failReload()
        assertEquals(listOf("vanilla"), packs.saved)
    }

    /** 載入成功但主題已經不在清單中時，還原切換前的清單。 */
    @Test
    fun `a theme that disappears while loading is restored`() {
        switch("wood")
        packs.ids = PREVIOUS
        packs.finishReload()
        switcher.tick()
        assertEquals(listOf(listOf("vanilla", "wood", "player"), PREVIOUS), packs.reloads)
        packs.finishReload()
        switcher.tick()
        assertEquals(listOf(ThemeSwitchResult.RESTORED), results)
    }

    /** 切換期間或遊戲正在載入資源時，不接受另一次更換。 */
    @Test
    fun `a switch is refused while resources are loading`() {
        packs.isReloading = true
        assertFalse(switch("wood"))
        packs.isReloading = false
        assertTrue(switch("wood"))
        assertFalse(switch("bamboo"))
        assertEquals(1, packs.reloads.size)
        assertEquals(emptyList(), results)
    }

    /**
     * 更換主題並收集結果。
     *
     * @param theme 要啟用的主題。
     * @return 是否接受。
     */
    private fun switch(theme: String?): Boolean = switcher.switchTo(theme, results::add)

    private companion object {
        /** 切換前選取的資源包。 */
        val PREVIOUS = listOf("vanilla", "player")
    }
}
