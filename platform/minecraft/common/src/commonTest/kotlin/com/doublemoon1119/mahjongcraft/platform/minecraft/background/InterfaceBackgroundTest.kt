package com.doublemoon1119.mahjongcraft.platform.minecraft.background

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** 驗證介面背景的檔名與選圖。 */
class InterfaceBackgroundTest {
    /** 檔名是資源包作者使用的名稱，不能隨意改動。 */
    @Test
    fun `keeps the file names resource packs use`() {
        assertEquals(
            expected = listOf(
                "screen", "button", "button_hover", "button_disabled", "selector", "selector_hover", "selector_disabled",
                "card", "card_hover", "dropdown", "tab", "tab_hover", "tab_selected", "replay_panel", "replay_scene",
                "hud_decision", "hud_analysis", "hud_automatic", "world_player_info", "world_round_info", "world_table_status", "world_room_info",
                "world_dice", "world_tile_popup", "world_confirm", "settlement",
            ),
            actual = InterfaceBackground.entries.map { it.fileName },
        )
        assertEquals("textures/gui/background/card.png", InterfaceBackground.CARD.texturePath)
    }

    /** 有自己的底圖時使用自己的，沒有時以一般狀態的底圖代替。 */
    @Test
    fun `falls back to the normal state`() {
        val both = mapOf(InterfaceBackground.CARD to "normal", InterfaceBackground.CARD_HOVER to "hover")

        assertEquals(SelectedBackground("hover", substituted = false), InterfaceBackground.CARD_HOVER.select(both))
        assertEquals(SelectedBackground("normal", substituted = true), InterfaceBackground.CARD_HOVER.select(both - InterfaceBackground.CARD_HOVER))
    }

    /** 停留與停用的按鈕沒有自己的底圖時，以一般按鈕的底圖代替。 */
    @Test
    fun `falls back to the normal button`() {
        val provided = mapOf(InterfaceBackground.BUTTON to "button")

        assertEquals(SelectedBackground("button", substituted = true), InterfaceBackground.BUTTON_HOVER.select(provided))
        assertEquals(SelectedBackground("button", substituted = true), InterfaceBackground.BUTTON_DISABLED.select(provided))
    }

    /** 下拉選單沒有自己的底圖時，使用按鈕在相同狀態的底圖。 */
    @Test
    fun `uses the button images for a selector without its own`() {
        val button = mapOf(InterfaceBackground.BUTTON to "button")
        val states = button + mapOf(InterfaceBackground.BUTTON_HOVER to "hover", InterfaceBackground.BUTTON_DISABLED to "disabled")

        assertEquals(SelectedBackground("button", substituted = false), InterfaceBackground.SELECTOR.select(states))
        assertEquals(SelectedBackground("hover", substituted = false), InterfaceBackground.SELECTOR_HOVER.select(states))
        assertEquals(SelectedBackground("disabled", substituted = false), InterfaceBackground.SELECTOR_DISABLED.select(states))
        assertEquals(SelectedBackground("button", substituted = true), InterfaceBackground.SELECTOR_HOVER.select(button))
    }

    /** 下拉選單有一般狀態的底圖時，其他狀態優先以它代替，不改用按鈕的底圖。 */
    @Test
    fun `prefers the normal selector over the button images`() {
        val provided = mapOf(InterfaceBackground.SELECTOR to "selector", InterfaceBackground.BUTTON_HOVER to "hover")

        assertEquals(SelectedBackground("selector", substituted = true), InterfaceBackground.SELECTOR_HOVER.select(provided))
        assertEquals(SelectedBackground("selector", substituted = true), InterfaceBackground.SELECTOR_DISABLED.select(provided))
        assertNull(InterfaceBackground.BUTTON.select(provided))
    }

    /** 一般狀態不會改用其他狀態的底圖，沒有提供時維持原本的顏色。 */
    @Test
    fun `uses no image when the normal state has none`() {
        assertNull(InterfaceBackground.CARD.select(mapOf(InterfaceBackground.CARD_HOVER to "hover")))
        assertNull(InterfaceBackground.SETTLEMENT.select(mapOf(InterfaceBackground.CARD to "normal")))
    }
}
