package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.theme

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.resourceId
import net.minecraft.network.chat.Component
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 主題畫面中尚未套用的主題選擇。 */
class ThemeDraftTest {
    /** 測試用的資源包清單，木紋主題已經啟用。 */
    private val packs = FakeResourcePackSelection(listOf("vanilla", "wood", "player"))

    /** 完成更換用的切換流程。 */
    private val switcher = ThemeSwitcher(packs)

    /** 測試對象。 */
    private val draft = ThemeDraft(switcher)

    /** 一開始選擇目前的主題，而且不列出全部資源包。 */
    @Test
    fun `reading starts from the active theme without listing every pack`() {
        draft.read()
        assertEquals("wood", draft.chosen?.id)
        assertFalse(draft.isChanged)
        assertEquals(0, packs.listed)

        draft.load()
        val listed = packs.listed
        draft.load()
        assertEquals(listOf(null, "wood", "bamboo"), draft.choices.map { it?.id })
        assertEquals(listed, packs.listed)
    }

    /** 選擇主題不改變資源包，改回原本的主題就沒有變更。 */
    @Test
    fun `choosing a theme changes nothing until it is applied`() {
        open()
        choose("bamboo")
        assertTrue(draft.isChanged)
        assertEquals(emptyList(), packs.reloads)
        choose("wood")
        assertFalse(draft.isChanged)
        draft.choose(null)
        assertTrue(draft.isChanged)
        draft.undo()
        assertEquals("wood", draft.chosen?.id)
    }

    /** 往前或往後換主題時繞過頭尾，預設外觀是第一項。 */
    @Test
    fun `stepping goes around the whole list`() {
        open()
        assertEquals(1, draft.chosenIndex)
        draft.step(1)
        assertEquals("bamboo", draft.chosen?.id)
        draft.step(1)
        assertNull(draft.chosen)
        assertEquals(0, draft.chosenIndex)
        draft.step(-1)
        assertEquals("bamboo", draft.chosen?.id)
    }

    /** 選擇主題時讀出它提供的檔案，選擇預設外觀時沒有檔案可比較。 */
    @Test
    fun `the files follow the chosen theme`() {
        packs.files["bamboo"] = setOf("textures/button.png")
        open()
        assertEquals(emptySet(), draft.changedFiles)
        choose("bamboo")
        assertEquals(setOf(resourceId("mahjongcraft", "textures/button.png")), draft.changedFiles)
        draft.choose(null)
        assertNull(draft.changedFiles)
    }

    /** 玩家在資源包頁面更改後，沒有變更的選擇跟著更新，有變更的選擇保留。 */
    @Test
    fun `a pending choice survives reading again`() {
        open()
        packs.ids = listOf("vanilla", "bamboo", "player")
        draft.read()
        assertEquals("bamboo", draft.chosen?.id)

        draft.choose(null)
        packs.ids = listOf("vanilla", "wood", "player")
        draft.read()
        assertNull(draft.chosen)
        assertEquals("wood", draft.active?.id)
    }

    /** 選擇的主題被刪除時改回目前的主題。 */
    @Test
    fun `a removed choice falls back to the active theme`() {
        open()
        choose("bamboo")
        packs.themeIds -= "bamboo"
        draft.read()
        draft.load()
        assertEquals("wood", draft.chosen?.id)
        assertFalse(draft.isChanged)
    }

    /** 只列出排在主題上面，而且有相同檔案的資源包。最優先的在前面。 */
    @Test
    fun `only packs above the theme with the same files cover it`() {
        packs.ids = listOf("vanilla", "below", "wood", "other", "player", "top")
        packs.files["wood"] = setOf("textures/button.png", "textures/card.png")
        packs.files["below"] = setOf("textures/button.png")
        packs.files["other"] = setOf("textures/screen.png")
        packs.files["player"] = setOf("textures/card.png")
        packs.files["top"] = setOf("textures/button.png")
        open()
        assertEquals(listOf("top", "player"), draft.coveredBy.map(Component::getString))
        choose("bamboo")
        assertEquals(emptyList(), draft.coveredBy)
        draft.choose(null)
        assertEquals(emptyList(), draft.coveredBy)
    }

    /** 套用成功後，選擇的主題成為目前的主題。 */
    @Test
    fun `an applied choice becomes the active theme`() {
        val results = mutableListOf<ThemeSwitchResult>()
        open()
        choose("bamboo")
        assertTrue(draft.apply(results::add))
        packs.finishReload()
        switcher.tick()
        assertEquals(listOf(ThemeSwitchResult.APPLIED), results)
        assertEquals("bamboo", draft.active?.id)
        assertFalse(draft.isChanged)
    }

    /** 套用失敗並還原後，選擇改回原本的主題。 */
    @Test
    fun `a failed choice returns to the active theme`() {
        val results = mutableListOf<ThemeSwitchResult>()
        open()
        choose("bamboo")
        draft.apply(results::add)
        packs.failReload()
        packs.finishRecovery()
        switcher.tick()
        packs.finishReload()
        switcher.tick()
        assertEquals(listOf(ThemeSwitchResult.RESTORED), results)
        assertEquals("wood", draft.chosen?.id)
        assertFalse(draft.isChanged)
    }

    /** 讀取目前的主題與可以選擇的主題，與打開主題畫面相同。 */
    private fun open() {
        draft.read()
        draft.load()
    }

    /**
     * 選擇主題。
     *
     * @param id 主題的識別碼。
     */
    private fun choose(id: String) = draft.choose(draft.choices.single { it?.id == id })
}
