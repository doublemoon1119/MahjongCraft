package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTilePose
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.TILE_BACK_PREVIEW_ASSET_KEY
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 驗證本局資訊列出的翻開的牌與牌背。 */
class MouseModeWallTest {
    /** 還沒翻開的牌以牌背補在後面，翻開的牌不會被省略。 */
    @Test
    fun `tiles still to be revealed are shown face down after the revealed ones`() {
        val back = TILE_BACK_PREVIEW_ASSET_KEY

        assertEquals(listOf(back, back, back), MouseModeWall.withFaceDown(emptyList(), maximum = 3))
        assertEquals(listOf("p5", "m1", back), MouseModeWall.withFaceDown(listOf("p5", "m1"), maximum = 3))
        assertEquals(listOf("p5", "m1"), MouseModeWall.withFaceDown(listOf("p5", "m1"), maximum = 2))
        assertEquals(listOf("p5"), MouseModeWall.withFaceDown(listOf("p5"), maximum = 0))
    }

    /** 規則提供的數字再大，牌背也只補到固定張數，翻開的牌一律保留。 */
    @Test
    fun `an oversized maximum does not fill the screen`() {
        val revealed = List(MouseModeWall.MAXIMUM_SLOTS + 1) { "m1" }

        assertEquals(MouseModeWall.MAXIMUM_SLOTS, MouseModeWall.withFaceDown(listOf("p5"), maximum = Int.MAX_VALUE).size)
        assertEquals(revealed, MouseModeWall.withFaceDown(revealed, maximum = Int.MAX_VALUE))
    }

    /** 翻面動畫播放中，桌上還看不到完整牌面，本局資訊維持牌背。翻完後落下時已經看得到。 */
    @Test
    fun `a tile keeps its back until it has turned over`() {
        val faceUp = MahjongTilePose.FACE_UP
        val faceDown = MahjongTilePose.FACE_DOWN

        assertFalse(MouseModeWall.showsFace(faceDown, animating = true, startPoseDegrees = faceDown.rotationDegrees), "lifting")
        assertFalse(MouseModeWall.showsFace(faceUp, animating = true, startPoseDegrees = faceDown.rotationDegrees), "turning over")
        assertTrue(MouseModeWall.showsFace(faceUp, animating = true, startPoseDegrees = faceUp.rotationDegrees), "dropping")
        assertTrue(MouseModeWall.showsFace(faceUp, animating = false, startPoseDegrees = faceDown.rotationDegrees), "at rest")
    }
}
