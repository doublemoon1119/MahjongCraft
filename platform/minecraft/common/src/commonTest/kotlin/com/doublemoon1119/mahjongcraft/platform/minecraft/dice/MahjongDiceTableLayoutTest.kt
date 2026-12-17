package com.doublemoon1119.mahjongcraft.platform.minecraft.dice

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableFacing
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableSide
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.uuid.Uuid
/** [MahjongDiceTableLayout] 的骰子數量、variant 輪替與雙重旋轉測試。 */
class MahjongDiceTableLayoutTest {
    /** 公開宣告支援的每個骰子數量都有擺放位置，位於固定桌面高度且互不重疊。 */
    @Test
    fun `layouts support two and three distinct dice on tabletop`() {
        assertEquals(setOf(2, 3), MahjongDiceTableLayout.supportedDiceCounts)
        MahjongDiceTableLayout.supportedDiceCounts.forEach { diceCount ->
            val placements = placements(diceCount = diceCount)

            assertEquals(diceCount, placements.size)
            assertEquals(List(diceCount) { 65.0 }, placements.map { it.finalPosition.y })
            assertEquals(diceCount, placements.map { it.finalPosition }.toSet().size)
            assertEquals(List(diceCount) { it * 2 }, placements.map { it.startDelayTicks })
        }
    }

    /** 不支援的骰子數量應在進入版本 adapter 前被拒絕。 */
    @Test
    fun `layout rejects unsupported dice counts`() {
        assertFailsWith<IllegalArgumentException> { placements(diceCount = 1) }
        assertFailsWith<IllegalArgumentException> { placements(diceCount = 4) }
    }

    /** 總時間應涵蓋最大 stagger、翻滾動畫與完整兩秒結果面板。 */
    @Test
    fun `total animation time includes shared result presentation`() {
        listOf(2, 3).forEach { diceCount ->
            assertEquals(
                expected = MahjongDiceTableLayout.maxStartDelayTicks(diceCount) +
                    DiceRollAnimationSpec.DEFAULT_DURATION_TICKS +
                    DiceRollAnimationSpec.EXTRA_VIEWING_TICKS,
                actual = MahjongDiceTableLayout.totalAnimationTicks(diceCount),
            )
        }
        assertEquals(40, DiceRollAnimationSpec.EXTRA_VIEWING_TICKS)
    }

    /** 同一桌的前四次投擲應使用四組不同 layout，第五次回到第一組。 */
    @Test
    fun `table uuid defines stable cyclic variant order`() {
        val firstCycle = (0L..3L).map { sequence -> placements(rollSequence = sequence).map { it.finalPosition } }
        val repeated = placements(rollSequence = 4).map { it.finalPosition }

        assertEquals(4, firstCycle.toSet().size)
        assertEquals(firstCycle.first(), repeated)
    }

    /** 不同 UUID 可以產生不同 variant 起點或輪替方向。 */
    @Test
    fun `different table ids can produce different variant orders`() {
        val firstOrder = (0L..3L).map { sequence ->
            placements(tableId = FIRST_TABLE_ID, rollSequence = sequence).first().finalPosition
        }
        val secondOrder = (0L..3L).map { sequence ->
            placements(tableId = SECOND_TABLE_ID, rollSequence = sequence).first().finalPosition
        }

        assertNotEquals(firstOrder, secondOrder)
    }

    /** 改變局部投入側時，動畫起點方向應繞桌面旋轉。 */
    @Test
    fun `throw side rotates trajectory around local table`() {
        val south = placements(throwSide = MahjongTableSide.SOUTH).first().startOffset
        val west = placements(throwSide = MahjongTableSide.WEST).first().startOffset

        assertEquals(-south.z, west.x, ABSOLUTE_TOLERANCE)
        assertEquals(south.x, west.z, ABSOLUTE_TOLERANCE)
    }

    /** 桌子朝東時，局部座標還應再旋轉至世界東向。 */
    @Test
    fun `table facing rotates local placement into world`() {
        val northFacing = placements(tableFacing = MahjongTableFacing.NORTH).first()
        val eastFacing = placements(tableFacing = MahjongTableFacing.EAST).first()
        val northOffsetX = northFacing.finalPosition.x - CONTROLLER_CENTER_X
        val northOffsetZ = northFacing.finalPosition.z - CONTROLLER_CENTER_Z

        assertEquals(-northOffsetZ, eastFacing.finalPosition.x - CONTROLLER_CENTER_X, ABSOLUTE_TOLERANCE)
        assertEquals(northOffsetX, eastFacing.finalPosition.z - CONTROLLER_CENTER_Z, ABSOLUTE_TOLERANCE)
    }

    /**
     * 建立固定 controller、UUID 與可覆寫輸入的測試 placements。
     *
     * @param tableId 桌子 UUID。
     * @param tableFacing 桌子的世界朝向。
     * @param throwSide 擲骰起始側。
     * @param rollSequence 擲骰序號。
     * @param diceCount 骰子數量。
     * @return 對應輸入的骰子桌面位置。
     */
    private fun placements(
        tableId: Uuid = FIRST_TABLE_ID,
        tableFacing: MahjongTableFacing = MahjongTableFacing.NORTH,
        throwSide: MahjongTableSide = MahjongTableSide.SOUTH,
        rollSequence: Long = 0,
        diceCount: Int = 2,
    ): List<MahjongDiceTablePlacement> = MahjongDiceTableLayout.placements(
        controllerX = 10,
        controllerY = 64,
        controllerZ = -4,
        tableId = tableId,
        tableFacing = tableFacing,
        throwSide = throwSide,
        rollSequence = rollSequence,
        diceCount = diceCount,
    )

    /** 固定 UUID、controller 中心與浮點容許誤差。 */
    private companion object {
        /** 第一個測試桌子的固定 UUID。 */
        val FIRST_TABLE_ID: Uuid = Uuid.parse("00000000-0000-0000-0000-000000000001")

        /** 第二個測試桌子的固定 UUID。 */
        val SECOND_TABLE_ID: Uuid = Uuid.parse("00000000-0000-0000-0000-000000000002")

        /** 測試 controller 的世界 X 中心座標。 */
        const val CONTROLLER_CENTER_X: Double = 10.5

        /** 測試 controller 的世界 Z 中心座標。 */
        const val CONTROLLER_CENTER_Z: Double = -3.5

        /** 浮點座標比較所容許的最大絕對誤差。 */
        const val ABSOLUTE_TOLERANCE: Double = 1e-9
    }
}
