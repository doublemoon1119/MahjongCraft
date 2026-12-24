package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.theme

import com.doublemoon1119.mahjongcraft.platform.minecraft.theme.SelectedPack
import com.doublemoon1119.mahjongcraft.platform.minecraft.theme.ThemeCategory
import net.minecraft.network.chat.Component
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 主題的切換，以及失敗時的還原。 */
class ThemeSwitcherTest {
    /** 測試用的資源包清單。 */
    private val packs = FakePacks()

    /** 測試對象。 */
    private val switcher = ThemeSwitcher(packs)

    /** 收到的結果。 */
    private val results = mutableListOf<ThemeSwitchResult>()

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
        assertEquals("wood", switcher.activeTheme(ThemeCategory.INTERFACE)?.id)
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
        assertNull(switcher.activeTheme(ThemeCategory.INTERFACE))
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

    /** 載入失敗時，等遊戲自行重新載入完才還原，而且立即存回原本的清單。 */
    @Test
    fun `a failed theme restores the previous packs`() {
        switch("wood")
        packs.failReload()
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
    private fun switch(theme: String?): Boolean = switcher.switchTo(ThemeCategory.INTERFACE, theme, results::add)

    /** 由測試決定每次載入成敗的資源包清單，失敗時的行為與遊戲相同。 */
    private class FakePacks : ResourcePackSelection {
        /** 目前選取的資源包。 */
        var ids: List<String> = PREVIOUS

        /** 最後一次存檔的資源包。 */
        var saved: List<String> = PREVIOUS

        /** 可以使用的主題。 */
        val themeIds = mutableListOf("wood", "bamboo")

        /** 每次重新載入選取的資源包。 */
        val reloads = mutableListOf<List<String>>()

        /** 重新尋找資源包時執行。 */
        var onRefresh: () -> Unit = {}

        /** 最後一次重新載入是否成功。 */
        private var finished = false

        override var isReloading: Boolean = false

        override fun selected(): List<SelectedPack> = ids.map { SelectedPack(it, isPlayerChoice = it != "vanilla") }

        override fun themes(): List<ThemePack> = themeIds.map { ThemePack(it, Component.literal(it), ThemeCategory.INTERFACE) }

        override fun refresh() = onRefresh()

        override fun reload(ids: List<String>): ResourceReload {
            this.ids = ids
            reloads += ids
            finished = false
            isReloading = true
            return ResourceReload { finished }
        }

        override fun save() {
            saved = ids
        }

        /** 重新載入成功。 */
        fun finishReload() {
            finished = true
            isReloading = false
        }

        /** 重新載入失敗，遊戲關閉玩家的資源包、存檔並再載入一次。 */
        fun failReload() {
            ids = listOf("vanilla")
            saved = ids
        }

        /** 遊戲自行重新載入完成。 */
        fun finishRecovery() {
            isReloading = false
        }
    }

    private companion object {
        /** 切換前選取的資源包。 */
        val PREVIOUS = listOf("vanilla", "player")
    }
}
