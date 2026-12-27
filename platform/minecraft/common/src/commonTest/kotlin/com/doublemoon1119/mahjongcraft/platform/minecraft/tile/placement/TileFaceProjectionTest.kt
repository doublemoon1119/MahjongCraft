package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.MahjongTileSize
import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.DiceAnimationVector
import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證手牌投影在桌面上的牌面。 */
class TileFaceProjectionTest {
    /** 標準大小的牌。 */
    private val size = MahjongTileSize.BASE

    /** 投影在牌背的那一側，剛好不碰到牌，不論牌朝向哪裡。 */
    @Test
    fun `the face lies next to the back of the tile`() {
        val distance = size.depth / 2 + size.padding + size.height / 2
        val expected = mapOf(0.0f to (0.0 to -distance), 90.0f to (distance to 0.0), 180.0f to (0.0 to distance), 270.0f to (-distance to 0.0))

        expected.forEach { (yaw, offset) ->
            val projection = tile(yaw = yaw).projectedFace(size, tableY = TABLE_Y)

            assertEquals(X + offset.first, projection.center.x, TOLERANCE, "yaw $yaw")
            assertEquals(TABLE_Y, projection.center.y, "yaw $yaw")
            assertEquals(Z + offset.second, projection.center.z, TOLERANCE, "yaw $yaw")
            assertEquals(yaw, projection.yawDegrees)
            assertEquals(1.0f, projection.opacity, "yaw $yaw")
        }
    }

    /** 剛摸到的牌落下時逐漸顯示，離桌面一個牌高以上時看不到。 */
    @Test
    fun `the face appears while the tile lands`() {
        assertEquals(0.0f, tile(height = size.height * 2).projectedFace(size, tableY = TABLE_Y).opacity)
        assertEquals(0.5f, tile(height = size.height / 2).projectedFace(size, tableY = TABLE_Y).opacity, OPACITY_TOLERANCE)
    }

    /** 牌往任何一邊放倒時逐漸消失。 */
    @Test
    fun `the face disappears while the tile is laid down`() {
        assertEquals(0.5f, tile(pose = 45.0f).projectedFace(size, tableY = TABLE_Y).opacity)
        assertEquals(0.0f, tile(pose = 90.0f).projectedFace(size, tableY = TABLE_Y).opacity)
        assertEquals(0.0f, tile(pose = -90.0f).projectedFace(size, tableY = TABLE_Y).opacity)
    }

    /**
     * 建立一張牌。
     *
     * @param yaw 朝向。
     * @param pose 翻轉角。
     * @param height 離桌面多高。
     * @return 顯示的位置與姿態。
     */
    private fun tile(yaw: Float = 0.0f, pose: Float = 0.0f, height: Double = 0.0): TileDisplayTransform = TileDisplayTransform(
        position = DiceAnimationVector(X, TABLE_Y + height, Z),
        yawDegrees = yaw,
        poseDegrees = pose,
    )

    private companion object {
        /** 牌的 X 座標。 */
        const val X = 3.0

        /** 桌面的高度。 */
        const val TABLE_Y = 65.0

        /** 牌的 Z 座標。 */
        const val Z = -2.0

        /** 位置允許的誤差。 */
        const val TOLERANCE = 1e-9

        /** 不透明度允許的誤差。 */
        const val OPACITY_TOLERANCE = 1e-4f
    }
}
