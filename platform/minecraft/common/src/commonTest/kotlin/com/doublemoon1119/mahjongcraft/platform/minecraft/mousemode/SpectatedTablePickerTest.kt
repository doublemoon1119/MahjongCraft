package com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.uuid.Uuid

/** 驗證旁觀時選哪張牌桌與哪個方向。 */
class SpectatedTablePickerTest {
    /** 南邊較近的牌桌。 */
    private val near = table(id = 1L, x = 0.0, z = 4.0)

    /** 東邊較遠的牌桌。 */
    private val far = table(id = 2L, x = 8.0, z = 0.0)

    /** 準星對著的牌桌優先，即使另一張比較近。 */
    @Test
    fun `the table under the crosshair comes first`() {
        val viewer = viewer(directionX = 1.0, directionY = -0.05)

        assertEquals(far, SpectatedTablePicker.pick(viewer, visibleDistance = 20.0, tables = listOf(near, far)))
    }

    /** 沒有對著任何牌桌時選最近的。 */
    @Test
    fun `the nearest table is used otherwise`() {
        val viewer = viewer(directionX = -1.0, directionY = 0.0)

        assertEquals(near, SpectatedTablePicker.pick(viewer, visibleDistance = 20.0, tables = listOf(far, near)))
    }

    /** 對著的牌桌被方塊擋住時不算對著。 */
    @Test
    fun `a table behind a wall is not under the crosshair`() {
        val viewer = viewer(directionX = 1.0, directionY = -0.05)

        assertEquals(near, SpectatedTablePicker.pick(viewer, visibleDistance = 3.0, tables = listOf(near, far)))
    }

    /** 太遠的牌桌不能旁觀。 */
    @Test
    fun `tables out of range are ignored`() {
        val viewer = viewer(directionX = 1.0, directionY = 0.0)

        assertNull(SpectatedTablePicker.pick(viewer, visibleDistance = 100.0, tables = listOf(table(id = 3L, x = 30.0, z = 0.0))))
    }

    /** 從離玩家最近的一家的方向看。 */
    @Test
    fun `the view starts from the closest seat`() {
        // 玩家在桌子北邊，面向南方（0 度）的座位就在這一側。
        val yaws = listOf(180.0, 90.0, 0.0, -90.0)

        assertEquals(2, SpectatedTablePicker.nearestSeat(viewer(directionX = 0.0, directionY = 0.0), near, yaws))
    }

    /** 在桌面高度的牌桌。 */
    private fun table(id: Long, x: Double, z: Double) = SpectatedTablePicker.Table(tableId = Uuid.fromLongs(0L, id), centerX = x, tabletopY = 1.0, centerZ = z)

    /** 站在原點、眼睛比桌面高一點的玩家。 */
    private fun viewer(directionX: Double, directionY: Double) = SpectatedTablePicker.Viewer(
        x = 0.0,
        y = 1.6,
        z = 0.0,
        directionX = directionX,
        directionY = directionY,
        directionZ = 0.0,
    )
}
