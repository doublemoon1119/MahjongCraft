package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.hud.MouseModeHudElement
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.hud.MouseModeHudLayoutConfig
import net.minecraft.client.gui.navigation.ScreenRectangle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** [MouseModePanelScale] 的大小與座標換算。 */
class MouseModePanelScaleTest {
    /** 場景夠大時維持原本的大小。 */
    @Test
    fun `a large scene keeps the full size`() {
        assertEquals(1f, MouseModePanelScale.of(width = 604, height = 429, guiScale = 2).factor)
    }

    /** 場景太小時縮小，一個單位仍佔整數個像素。 */
    @Test
    fun `a small scene shrinks to whole pixels`() {
        assertEquals(0.5f, MouseModePanelScale.of(width = 265, height = 127, guiScale = 2).factor)
        assertEquals(0.5f, MouseModePanelScale.of(width = 298, height = 155, guiScale = 4).factor)
    }

    /** 怎麼縮都放不下時使用最小的倍率，不會更小。 */
    @Test
    fun `the smallest scale is one pixel per unit`() {
        assertEquals(1f, MouseModePanelScale.of(width = 100, height = 60, guiScale = 1).factor)
        assertEquals(1f / 3, MouseModePanelScale.of(width = 100, height = 60, guiScale = 3).factor)
    }

    /** 場景的範圍往內取，要讓開的東西與畫出來的範圍往外取，不會超出場景或少讓。 */
    @Test
    fun `areas round towards the safe side`() {
        val scale = MouseModePanelScale(pixels = 2, guiScale = 3)

        assertEquals(ScreenRectangle(2, 2, 13, 13), scale.inside(ScreenRectangle(1, 1, 9, 9)))
        assertEquals(ScreenRectangle(1, 1, 14, 14), scale.around(ScreenRectangle(1, 1, 9, 9)))
        assertEquals(ScreenRectangle(0, 0, 4, 4), scale.toScreen(ScreenRectangle(1, 1, 4, 4)))
    }

    /** 點擊以實際畫出的邊緣為準，不包含換算時往外取的部分。 */
    @Test
    fun `clicks follow the drawn edges`() {
        val scale = MouseModePanelScale(pixels = 1, guiScale = 2)
        val area = ScreenRectangle(0, 0, 5, 5)

        assertTrue(scale.covers(area, 2.0, 2.0))
        assertFalse(scale.covers(area, 2.75, 2.0))
    }

    /** 最小的場景放得下本局資訊與都列出立直和聽的牌的四家，不論從哪一家看都不重疊，也不擋住全螢幕按鈕與手牌。 */
    @Test
    fun `everything fits in the smallest scene without overlapping`() {
        val width = MouseModePanelScale.MINIMUM_WIDTH
        val height = MouseModePanelScale.MINIMUM_HEIGHT

        checkSeparate(width = width, height = height, playerWidth = 100, playerHeight = 72, hand = ScreenRectangle(width / 5, height * 3 / 4, width * 3 / 5, height / 5), coversHand = false)
    }

    /** 預設視窗中縮到最小的場景，名字很長而且都列出聽的牌時，寧可擋住手牌的一角，各個資訊也不重疊。 */
    @Test
    fun `wide panels in the default window cover the hand rather than each other`() {
        checkSeparate(width = 530, height = 254, playerWidth = 150, playerHeight = 72, hand = ScreenRectangle(117, 190, 296, 38), coversHand = true)
    }

    /** 旁觀時四家都列出兩列聽的牌，在常見的畫面大小中都不重疊。 */
    @Test
    fun `tall panels stay apart on common screens`() {
        listOf(MouseModePanelScale.MINIMUM_WIDTH to MouseModePanelScale.MINIMUM_HEIGHT, 569 to 320, 640 to 360, 854 to 480, 960 to 540).forEach { (width, height) ->
            checkSeparate(
                width = width,
                height = height,
                playerWidth = 150,
                playerHeight = 90,
                hand = ScreenRectangle(width / 5, height * 3 / 4, width * 3 / 5, height / 8),
                coversHand = true,
            )
        }
    }

    /** 右邊與對面的兩家在窄的畫面上相碰時，對面的往旁邊讓開，不移到牌桌中央。 */
    @Test
    fun `the player across moves aside for the player on the right`() {
        val layout = MouseModeHudLayout(screenWidth = 569, screenHeight = 320, config = MouseModeHudLayoutConfig())
        val (right, across) = layout.placePlayers(
            elements = listOf(MouseModeHudElement.PLAYER_RIGHT to 34, MouseModeHudElement.PLAYER_ACROSS to 34),
            width = 150,
            occupied = emptyList(),
            movesUp = true,
        )

        assertEquals(right.left() - MouseModeHudLayout.GAP, across.right())
        assertTrue(across.top() < right.top())
    }

    /**
     * 檢查從每一家看時，本局資訊、四家的資訊與全螢幕按鈕都在場景內而且彼此不重疊。
     *
     * @param width 縮放前的場景寬度。
     * @param height 縮放前的場景高度。
     * @param playerWidth 每一家的資訊的寬度。
     * @param playerHeight 每一家的資訊的高度。
     * @param hand 手牌的範圍。
     * @param coversHand 是否允許擋住手牌。
     */
    private fun checkSeparate(width: Int, height: Int, playerWidth: Int, playerHeight: Int, hand: ScreenRectangle, coversHand: Boolean) {
        val sides = listOf(MouseModeHudElement.PLAYER_SELF, MouseModeHudElement.PLAYER_RIGHT, MouseModeHudElement.PLAYER_ACROSS, MouseModeHudElement.PLAYER_LEFT)
        val layout = MouseModeHudLayout(screenWidth = width, screenHeight = height, config = MouseModeHudLayoutConfig())
        val toggle = ScreenRectangle(width - 24, 4, 20, 20)

        repeat(sides.size) { first ->
            val round = layout.place(element = MouseModeHudElement.ROUND_INFO, width = 137, height = 62, occupied = listOf(toggle, hand), movesUp = true)
            val players = layout.placePlayers(
                elements = sides.indices.map { sides[(first + it) % sides.size] to playerHeight },
                width = playerWidth,
                occupied = listOf(toggle, round),
                movesUp = true,
                avoided = listOf(hand),
            )
            val placed = listOf(toggle, round) + players + listOfNotNull(hand.takeUnless { coversHand })
            placed.forEachIndexed { index, area ->
                assertTrue(area.left() >= 0 && area.top() >= 0 && area.right() <= width && area.bottom() <= height, "$area leaves the scene")
                placed.drop(index + 1).forEach { assertNull(area.intersection(it), "$area covers $it when starting from ${sides[first]}") }
            }
        }
    }
}
