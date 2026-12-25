package com.doublemoon1119.mahjongcraft.platform.minecraft.theme

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** 主題在資源包清單中的位置。 */
class ThemePackOrderTest {
    /** 沒有選取玩家的資源包時，主題放在模組資源上面。 */
    @Test
    fun `a new theme goes above the mod resources`() {
        assertEquals(listOf("vanilla", "mods", "wood"), replace("wood", required("vanilla"), required("mods")))
    }

    /** 新啟用的主題在玩家選取的資源包下面。 */
    @Test
    fun `a new theme goes below every pack chosen by the player`() {
        assertEquals(
            expected = listOf("vanilla", "mods", "wood", "player-1", "player-2"),
            actual = replace("wood", required("vanilla"), required("mods"), chosen("player-1"), chosen("player-2")),
        )
    }

    /** 玩家的資源包上面還有伺服器要求的資源包時，兩者的順序都不變。 */
    @Test
    fun `a pack required by the server stays on top`() {
        assertEquals(
            expected = listOf("vanilla", "wood", "player", "server"),
            actual = replace("wood", required("vanilla"), chosen("player"), required("server")),
        )
    }

    /** 更換主題時沿用原本的位置，玩家放在最上面的主題換掉之後仍在最上面。 */
    @Test
    fun `a replacement keeps the position of the old theme`() {
        assertEquals(listOf("vanilla", "player", "bamboo"), replace("bamboo", required("vanilla"), chosen("player"), chosen("wood")))
        assertEquals(listOf("vanilla", "bamboo", "player"), replace("bamboo", required("vanilla"), chosen("wood"), chosen("player")))
    }

    /** 同時開著多個主題時，沿用最上面那個的位置，其餘關閉。 */
    @Test
    fun `other themes of the category are turned off`() {
        val selected = arrayOf(required("vanilla"), chosen("wood"), chosen("player-1"), chosen("bamboo"), chosen("player-2"))
        assertEquals(listOf("vanilla", "player-1", "wood", "player-2"), replace("wood", *selected))
        assertEquals(listOf("vanilla", "player-1", "player-2"), replace(null, *selected))
    }

    /** 換成已經啟用的主題時清單不變。 */
    @Test
    fun `choosing the active theme changes nothing`() {
        assertEquals(listOf("vanilla", "player", "wood"), replace("wood", required("vanilla"), chosen("player"), chosen("wood")))
    }

    /** 生效的主題是最上面的一個。 */
    @Test
    fun `the topmost theme is the active one`() {
        assertEquals("bamboo", ThemePackOrder.active(listOf("vanilla", "wood", "player", "bamboo"), THEMES))
        assertNull(ThemePackOrder.active(listOf("vanilla", "player"), THEMES))
    }

    /**
     * 換成另一個主題。
     *
     * @param theme 要啟用的主題。
     * @param selected 目前選取的資源包，由下到上。
     * @return 新的清單。
     */
    private fun replace(theme: String?, vararg selected: SelectedPack): List<String> = ThemePackOrder.replace(selected.toList(), THEMES, theme)

    /**
     * 不由玩家決定的資源包。
     *
     * @param id 識別碼。
     * @return 資源包。
     */
    private fun required(id: String): SelectedPack = SelectedPack(id, isPlayerChoice = false)

    /**
     * 玩家選取的資源包。
     *
     * @param id 識別碼。
     * @return 資源包。
     */
    private fun chosen(id: String): SelectedPack = SelectedPack(id, isPlayerChoice = true)

    private companion object {
        /** 同一類的全部主題。 */
        val THEMES = setOf("wood", "bamboo")
    }
}
