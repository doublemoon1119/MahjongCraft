package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout

import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallPlacement
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallPlacementOffset
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallPlacementOrientation
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallPosition
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallSideArrangement
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallSideReference
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableFacing
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableSeatLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableSide
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TableLayoutConstants
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TableSeatAnchor
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TableSeatOffset
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.MahjongTileSize
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableDiscardArea
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableTileLayoutProfile
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableWallStagger
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.motion.MahjongTileMotionTimings
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.motion.TileMotionAnimationSpec
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.MahjongTileWallPlacement
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.wall.fullWallClearance
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.RiichiRuleModule
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.threeplayer.ThreePlayerRiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.threeplayer.ThreePlayerRiichiRuleModule
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.TaiwanRuleModule
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleModuleIds
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid
/** [MahjongTileTableLayout] 的墩位間距、四面旋轉、角落不重疊與輸入驗證測試。 */
class MahjongTileTableLayoutTest {
    /** 牌牆大小直接向規則查詢，不需要開局時排出的牌牆結構。台麻依是否使用花牌決定。 */
    @Test
    fun `wall size comes from the rule without an opening record`() {
        assertEquals(TileWallSideStacks.uniform(4, 17), MahjongTileTableLayout.wallSideStacks(RiichiRuleModule(RiichiRuleModuleIds.RIICHI, RiichiRuleConfig()), 4))
        assertEquals(
            expected = TileWallSideStacks.uniform(3, 18),
            actual = MahjongTileTableLayout.wallSideStacks(
                module = ThreePlayerRiichiRuleModule(RiichiRuleModuleIds.THREE_PLAYER, ThreePlayerRiichiRuleConfig()),
                playerCount = 3,
            ),
        )
        assertEquals(
            expected = TileWallSideStacks.uniform(4, 18),
            actual = MahjongTileTableLayout.wallSideStacks(TaiwanRuleModule(TaiwanRuleModuleIds.TAIWAN, TaiwanRuleConfig(useFlowerTiles = true)), 4),
        )
        assertEquals(
            expected = TileWallSideStacks.uniform(4, 17),
            actual = MahjongTileTableLayout.wallSideStacks(TaiwanRuleModule(TaiwanRuleModuleIds.TAIWAN, TaiwanRuleConfig(useFlowerTiles = false)), 4),
        )
    }

    /**
     * 同一面內不同墩應等距排列，`stack` 0 在最大 X（該面玩家自己右手邊）、遞增時往負向移動。整條線
     *  額外偏移半個牌高（見 [MahjongTileTableLayout] 角落互相接角的說明），不是置中於側面正中央。 */
    @Test
    fun `stacks are evenly spaced and shifted for corner interlock`() {
        val first = wallPlacement(position = TileWallPosition(side = 0, stack = 0, layer = 0))
        val last = wallPlacement(position = TileWallPosition(side = 0, stack = STACKS_PER_SIDE - 1, layer = 0))
        val middle = wallPlacement(position = TileWallPosition(side = 0, stack = (STACKS_PER_SIDE - 1) / 2, layer = 0))
        val stackStep = MahjongTileSize.BASE.width + MahjongTileSize.BASE.padding
        val cornerInterlockShift = MahjongTileSize.BASE.height / 2.0 +
            MahjongTileSize.BASE.width * MahjongTileTableLayout.CORNER_GAP_RATIO

        assertEquals((STACKS_PER_SIDE - 1) * stackStep, first.x - last.x, ABSOLUTE_TOLERANCE)
        assertEquals(cornerInterlockShift, middle.x - CONTROLLER_CENTER_X, ABSOLUTE_TOLERANCE)
        assertEquals(first.z, last.z, ABSOLUTE_TOLERANCE)
    }

    /** 桌面牌位配置讓整面牌牆往桌心移動，並往 `stack = 0` 那一端錯開。同面內的間距不變。 */
    @Test
    fun `table tile layout moves the wall toward the centre and along its row`() {
        val tileLayout = TableTileLayoutProfile(wallInset = 0.07, wallCornerOverhang = 0.18)
        val position = TileWallPosition(side = 0, stack = 3, layer = 1)
        val standard = wallPlacement(position = position)
        val moved = wallPlacement(position = position, tileLayout = tileLayout)

        assertEquals(0.07, abs(standard.z - CONTROLLER_CENTER_Z) - abs(moved.z - CONTROLLER_CENTER_Z), ABSOLUTE_TOLERANCE)
        assertEquals(0.18, moved.x - standard.x, ABSOLUTE_TOLERANCE)
        assertEquals(standard.y, moved.y, ABSOLUTE_TOLERANCE)
        assertEquals(standard.yaw, moved.yaw)
    }

    /**
     * 往左錯開時整面牌牆是往右錯開的鏡像：同一面牌牆中第幾墩的位置左右對調，轉角伸出的那一端換到另一邊。
     * 手牌那一列避開牌牆後的可用範圍也左右對調。
     */
    @Test
    fun `left stagger mirrors the right stagger`() {
        val right = TableTileLayoutProfile(wallInset = 0.105, wallStagger = TableWallStagger.RIGHT, wallCornerOverhang = 0.18)
        val left = right.copy(wallStagger = TableWallStagger.LEFT)
        (0 until STACKS_PER_SIDE).forEach { stack ->
            val rightPlacement = wallPlacement(position = TileWallPosition(side = 0, stack = STACKS_PER_SIDE - 1 - stack, layer = 0), tileLayout = right)
            val leftPlacement = wallPlacement(position = TileWallPosition(side = 0, stack = stack, layer = 0), tileLayout = left)

            assertEquals(CONTROLLER_CENTER_X - rightPlacement.x, leftPlacement.x - CONTROLLER_CENTER_X, ABSOLUTE_TOLERANCE)
            assertEquals(rightPlacement.z, leftPlacement.z, ABSOLUTE_TOLERANCE)
        }
        val band = MahjongTileTableLayout.handRowBand(MahjongTileSize.BASE)
        val rightSpan = MahjongTileTableLayout.rowSpan(fullWallClearance(right, STACKS_PER_SIDE), band.left, band.right, size = MahjongTileSize.BASE)
        val leftSpan = MahjongTileTableLayout.rowSpan(fullWallClearance(left, STACKS_PER_SIDE), band.left, band.right, size = MahjongTileSize.BASE)

        assertEquals(-rightSpan.right, leftSpan.left, ABSOLUTE_TOLERANCE)
        assertEquals(-rightSpan.left, leftSpan.right, ABSOLUTE_TOLERANCE)
    }

    /**
     * 斜擺的牌牆繞自己的中心轉：往左錯開時左手邊那一端轉向玩家，中間那一墩不動，同一面牆的牌朝向相同、排成一直線，
     * 兩端與玩家距離的差等於牌牆長度乘上斜擺角度的正弦。
     */
    @Test
    fun `tilted wall turns about its centre toward the player on the stagger side`() {
        val straight = TableTileLayoutProfile(wallInset = 0.105, wallStagger = TableWallStagger.LEFT)
        val tilted = straight.copy(wallYaw = TILT_DEGREES)
        val stacks = STACKS_PER_SIDE
        val radians = TILT_DEGREES * PI / 180.0

        // 自己這面牌牆在南側、牌寬沿 X 軸；左右兩面牌牆的牌寬沿 Z 軸。
        fun ownWall(profile: TableTileLayoutProfile) = fullWallClearance(profile, stacks).footprints.filter { it.z > 0.0 && abs(it.cos) > ALONG_X }.sortedBy { it.x }

        val straightWall = ownWall(straight)
        val tiltedWall = ownWall(tilted)
        val stackStep = MahjongTileSize.BASE.width + MahjongTileSize.BASE.padding
        // 每一墩上下兩層各一張。
        val (leftEnd, rightEnd) = tiltedWall.first() to tiltedWall.last()

        assertEquals((stacks - 1) * stackStep * sin(radians), leftEnd.z - rightEnd.z, ABSOLUTE_TOLERANCE)
        assertEquals(straightWall[stacks - 1].z, tiltedWall[stacks - 1].z, ABSOLUTE_TOLERANCE)
        assertEquals(straightWall[stacks - 1].x, tiltedWall[stacks - 1].x, ABSOLUTE_TOLERANCE)
        tiltedWall.forEach { tile ->
            assertEquals(cos(radians), tile.cos, ABSOLUTE_TOLERANCE)
            assertEquals(-sin(radians), tile.sin, ABSOLUTE_TOLERANCE)
        }
    }

    /** 牌牆斜擺角度必須落在實體朝向同步的刻度上，錯誤訊息列出最近的兩個有效角度。 */
    @Test
    fun `wall yaw must sit on the network yaw grid`() {
        TableTileLayoutProfile(wallYaw = TILT_DEGREES)
        val error = assertFailsWith<IllegalArgumentException> { TableTileLayoutProfile(wallYaw = 8.0) }

        assertTrue(error.message.orEmpty().contains("7.03125") && error.message.orEmpty().contains("8.4375"), error.message)
        assertFailsWith<IllegalArgumentException> { TableTileLayoutProfile(wallYaw = -TableTileLayoutProfile.WALL_YAW_STEP) }
        assertFailsWith<IllegalArgumentException> { TableTileLayoutProfile(wallYaw = Double.NaN) }
    }

    /** 牌牆配置的距離不能是負數或非有限值。 */
    @Test
    fun `table tile layout rejects invalid distances`() {
        assertFailsWith<IllegalArgumentException> { TableTileLayoutProfile(wallInset = -0.01) }
        assertFailsWith<IllegalArgumentException> { TableTileLayoutProfile(wallCornerOverhang = Double.NaN) }
    }

    /** 手牌那一列的中央錨點與單張手牌的位置一致。 */
    @Test
    fun `hand row centre anchor matches a single hand tile`() {
        val seatLayout = MahjongTableSeatLayout.forPlayerCount(4)
        (0 until 4).forEach { seat ->
            val anchor = MahjongTileTableLayout.seatAnchorPlacement(
                controllerX = 10,
                controllerY = 64,
                controllerZ = -4,
                tableFacing = MahjongTableFacing.EAST,
                seatLayout = seatLayout,
                tileLayout = TableTileLayoutProfile.STANDARD,
                seatIndex = seat,
                anchor = TableSeatAnchor.HAND_ROW_CENTER,
                offset = TableSeatOffset(),
            )
            val hand = MahjongTileTableLayout.handPlacement(
                controllerX = 10,
                controllerY = 64,
                controllerZ = -4,
                tableFacing = MahjongTableFacing.EAST,
                seatLayout = seatLayout,
                tileLayout = TableTileLayoutProfile.STANDARD,
                seatIndex = seat,
                handSize = 1,
                tileIndex = 0,
            )
            assertEquals(hand.x, anchor.x, ABSOLUTE_TOLERANCE)
            assertEquals(hand.z, anchor.z, ABSOLUTE_TOLERANCE)
            assertEquals(hand.yaw, anchor.yaw)
        }
    }

    /**
     * 四面牌牆的所有墩（含四個角落）躺平後的世界 footprint 彼此都不該重疊——角落偏移量必須
     * 考慮牌本身的寬度，不能只讓端點座標重合。footprint 沿墩排列方向的
     * 半寬是 [MahjongTileSize.BASE.width]／2，垂直於側面方向的半寬是
     * [MahjongTileSize.BASE.height]／2（牌立起時的高度，躺平後變成水平方向的寬度），依 yaw
     * 判斷這張牌的兩個方向何者對應世界 X／Z。允許邊界剛好貼齊（觸碰但不重疊），只有兩個 footprint
     * 各自的 X 範圍與 Z 範圍都有正的重疊時才視為真正碰撞。
     */
    @Test
    fun `wall corners interlock without overlapping across sides`() {
        val footprints = (0 until SIDE_COUNT).flatMap { side ->
            (0 until STACKS_PER_SIDE).map { stack ->
                wallPlacement(position = TileWallPosition(side = side, stack = stack, layer = 0)).toFootprint()
            }
        }

        for (i in footprints.indices) {
            for (j in i + 1 until footprints.size) {
                assertFalse(footprints[i].overlaps(footprints[j]), "Tile footprints $i and $j overlap: ${footprints[i]} vs ${footprints[j]}")
            }
        }
    }

    /**
     * 三面牌牆（三人對局）的第 `side` 面擺在座位 `莊家 - side` 面前，跟四面牌牆中同一個座位面前的那一面位置相同。
     * 空座位那一側沒有牌牆。
     */
    @Test
    fun `three sided wall sits in front of the three seated players`() {
        (0 until THREE_PLAYER_SIDE_COUNT).forEach { dealer ->
            (0 until THREE_PLAYER_SIDE_COUNT).forEach { side ->
                val seat = (dealer - side).mod(THREE_PLAYER_SIDE_COUNT)
                val fourSidedSide = (dealer - seat).mod(SIDE_COUNT)
                val position = TileWallPosition(side = side, stack = 3, layer = 0)
                val threeSided = wallPlacement(
                    dealerSeatIndex = dealer,
                    position = position,
                    stacksPerSide = THREE_PLAYER_STACKS_PER_SIDE,
                    sideCount = THREE_PLAYER_SIDE_COUNT,
                )
                val fourSided = wallPlacement(
                    dealerSeatIndex = dealer,
                    position = position.copy(side = fourSidedSide),
                    stacksPerSide = THREE_PLAYER_STACKS_PER_SIDE,
                )
                assertEquals(fourSided, threeSided, "dealer=$dealer side=$side")
            }
        }
    }

    /** 三面牌牆每面 18 墩時，任兩張牌的 footprint 都不重疊。 */
    @Test
    fun `three sided wall tiles do not overlap`() {
        val footprints = (0 until THREE_PLAYER_SIDE_COUNT).flatMap { side ->
            (0 until THREE_PLAYER_STACKS_PER_SIDE).map { stack ->
                wallPlacement(
                    position = TileWallPosition(side = side, stack = stack, layer = 0),
                    stacksPerSide = THREE_PLAYER_STACKS_PER_SIDE,
                    sideCount = THREE_PLAYER_SIDE_COUNT,
                ).toFootprint()
            }
        }

        for (i in footprints.indices) {
            for (j in i + 1 until footprints.size) {
                assertFalse(footprints[i].overlaps(footprints[j]), "Tile footprints $i and $j overlap")
            }
        }
    }

    /** 兩面短牌牆不論相鄰或相對、桌子朝向與牌張層數，都要避開中央擲骰區。 */
    @Test
    fun `short two-sided walls keep the dice area clear`() {
        val centerX = CONTROLLER_CENTER_X
        val centerZ = CONTROLLER_CENTER_Z
        val minimumClearDistance = 0.3 + MahjongTileSize.BASE.height / 2.0
        val arrangements = listOf(listOf(0, 1), listOf(0, 2))

        MahjongTableFacing.entries.forEach { facing ->
            arrangements.forEach { quarterTurns ->
                (0..1).forEach { layer ->
                    (0 until 2).forEach { side ->
                        (0 until 4).forEach { stack ->
                            val placement = wallPlacement(
                                tableFacing = facing,
                                position = TileWallPosition(side = side, stack = stack, layer = layer),
                                stacksPerSide = 4,
                                sideCount = 2,
                                quarterTurns = quarterTurns,
                            )
                            val distance = hypot(placement.x - centerX, placement.z - centerZ)
                            assertEquals(
                                expected = true,
                                actual = distance > minimumClearDistance,
                                message = "Short wall placement $placement must clear the central dice area",
                            )
                        }
                    }
                }
            }
        }
    }

    /** 標準 17 墩與 18 墩牌牆仍使用各自原本的外側距離。 */
    @Test
    fun `standard wall spans remain unchanged`() {
        val stackStep = MahjongTileSize.BASE.width + MahjongTileSize.BASE.padding
        val seventeen = wallPlacement(
            position = TileWallPosition(side = 0, stack = 8, layer = 0),
            stacksPerSide = 17,
        )
        val eighteen = wallPlacement(
            position = TileWallPosition(side = 0, stack = 9, layer = 0),
            stacksPerSide = 18,
        )

        assertEquals(17 / 2.0 * stackStep, seventeen.z - CONTROLLER_CENTER_Z, ABSOLUTE_TOLERANCE)
        assertEquals(18 / 2.0 * stackStep, eighteen.z - CONTROLLER_CENTER_Z, ABSOLUTE_TOLERANCE)
    }

    /** 各面墩數不同時，每面牌牆依自己的墩數置中，四面離桌心一樣遠；碰不到桌角的短牆不錯開，中點落在桌邊正中。 */
    @Test
    fun `walls with sides of different lengths centre each side`() {
        val sideStacks = TileWallSideStacks(listOf(14, 13, 14, 13))
        val sideLayout = MahjongTileWallSideLayout.resolve(
            arrangement = TileWallSideArrangement(reference = TileWallSideReference.TABLE, quarterTurns = listOf(0, 3, 2, 1)),
            dealerSide = MahjongTableSide.SOUTH,
        )
        fun place(side: Int, stack: Int) = MahjongTileTableLayout.wallPlacement(
            controllerX = 10,
            controllerY = 64,
            controllerZ = -4,
            tableFacing = MahjongTableFacing.NORTH,
            sideLayout = sideLayout,
            tileLayout = TableTileLayoutProfile.STANDARD,
            sideStacks = sideStacks,
            position = TileWallPosition(side = side, stack = stack, layer = 0),
        )
        fun middleOf(side: Int): Pair<Double, Double> {
            val first = place(side = side, stack = 0)
            val last = place(side = side, stack = sideStacks.counts[side] - 1)
            return (first.x + last.x) / 2.0 - CONTROLLER_CENTER_X to (first.z + last.z) / 2.0 - CONTROLLER_CENTER_Z
        }
        val long = middleOf(side = 0)
        val short = middleOf(side = 1)

        // 相鄰兩面差四分之一圈：短的一面置中時，兩面中點的沿牆與離桌心分量互換。
        assertEquals(abs(long.first), abs(short.second), ABSOLUTE_TOLERANCE)
        assertEquals(abs(long.second), abs(short.first), ABSOLUTE_TOLERANCE)
        assertEquals(0.0, minOf(abs(long.first), abs(long.second)), ABSOLUTE_TOLERANCE)
        assertEquals(0.0, minOf(abs(short.first), abs(short.second)), ABSOLUTE_TOLERANCE)
    }

    /** 排到桌角的牌牆照樣往錯開的那一端移動，四面在桌角相接。 */
    @Test
    fun `walls that reach the corners keep the corner interlock shift`() {
        val first = wallPlacement(position = TileWallPosition(side = 0, stack = 0, layer = 0), stacksPerSide = 17)
        val last = wallPlacement(position = TileWallPosition(side = 0, stack = 16, layer = 0), stacksPerSide = 17)
        val middle = (first.x + last.x) / 2.0 - CONTROLLER_CENTER_X to (first.z + last.z) / 2.0 - CONTROLLER_CENTER_Z

        assertTrue(minOf(abs(middle.first), abs(middle.second)) > ABSOLUTE_TOLERANCE)
    }

    /** 縮小的牌：牌與牌的間距、牌牆層高跟著縮小，手牌離桌緣的留白不變。 */
    @Test
    fun `scaled tiles shrink their spacing but keep the margin to the table edge`() {
        val scaled = TableTileLayoutProfile(tileScale = SCALE)
        val size = MahjongTileSize.BASE.scaled(SCALE)
        val first = handPlacement(MahjongTableSeatLayout.FOUR_PLAYER, tileLayout = scaled, tileIndex = 0)
        val last = handPlacement(MahjongTableSeatLayout.FOUR_PLAYER, tileLayout = scaled, tileIndex = HAND_SIZE - 1)
        val lower = wallPlacement(position = TileWallPosition(side = 0, stack = 0, layer = 0), tileLayout = scaled)
        val upper = wallPlacement(position = TileWallPosition(side = 0, stack = 0, layer = 1), tileLayout = scaled)

        assertEquals((HAND_SIZE - 1) * (size.width + size.padding), first.x - last.x, ABSOLUTE_TOLERANCE)
        assertEquals(
            expected = MahjongTileTableLayout.TABLE_HALF_EXTENT - size.depth / 2.0 - MahjongTileTableLayout.HAND_EDGE_MARGIN,
            actual = first.z - CONTROLLER_CENTER_Z,
            absoluteTolerance = ABSOLUTE_TOLERANCE,
        )
        assertEquals(size.depth + size.padding, upper.y - lower.y, ABSOLUTE_TOLERANCE)
    }

    /** 縮小的牌排成標準 17 墩時，牌牆與桌心的距離跟著牌等比例縮小，四角仍然相接；墩數更多時依自身長度往外移。 */
    @Test
    fun `scaled walls move inward with the tiles until they grow longer`() {
        val scaled = TableTileLayoutProfile(tileScale = SCALE)
        val size = MahjongTileSize.BASE.scaled(SCALE)
        val standardSpan = STACKS_PER_SIDE / 2.0 * (size.width + size.padding)
        val seventeen = wallPlacement(position = TileWallPosition(side = 0, stack = 8, layer = 0), tileLayout = scaled)
        val longWall = wallPlacement(
            position = TileWallPosition(side = 0, stack = 0, layer = 0),
            stacksPerSide = LONG_WALL_STACKS,
            tileLayout = scaled,
        )

        assertEquals(standardSpan, seventeen.z - CONTROLLER_CENTER_Z, ABSOLUTE_TOLERANCE)
        assertEquals(LONG_WALL_STACKS / 2.0 * (size.width + size.padding), longWall.z - CONTROLLER_CENTER_Z, ABSOLUTE_TOLERANCE)
    }

    /** 縮小的牌河三排都不碰到牌牆，第三排與牌牆之間的留白也跟著縮小。 */
    @Test
    fun `scaled discard rows stay clear of the wall`() {
        val scaled = TableTileLayoutProfile(tileScale = SCALE)
        val size = MahjongTileSize.BASE.scaled(SCALE)
        val lastSafeRow = discardPlacement(
            seatLayout = MahjongTableSeatLayout.FOUR_PLAYER,
            tileLayout = scaled,
            discardIndex = (MahjongTileTableLayout.DISCARD_SAFE_ROWS - 1) * MahjongTileTableLayout.DISCARD_TILES_PER_ROW,
        )
        val wall = wallPlacement(position = TileWallPosition(side = 0, stack = 8, layer = 0), tileLayout = scaled)
        val rowOuterEdge = lastSafeRow.z - CONTROLLER_CENTER_Z + size.height / 2.0
        val wallInnerFace = wall.z - CONTROLLER_CENTER_Z - size.height / 2.0

        assertEquals(MahjongTileTableLayout.discardWallClearanceMargin(size) + size.padding, wallInnerFace - rowOuterEdge, ABSOLUTE_TOLERANCE)
    }

    /** 牌牆內縮時，整齊排列的牌河往桌心收，第三排與牌牆之間仍保留原本的留白。 */
    @Test
    fun `discard rows move inward with an inset wall`() {
        val inset = TableTileLayoutProfile(wallInset = RIVER_INSET)
        val size = MahjongTileSize.BASE
        val lastSafeRow = discardPlacement(
            seatLayout = MahjongTableSeatLayout.FOUR_PLAYER,
            tileLayout = inset,
            discardIndex = (MahjongTileTableLayout.DISCARD_SAFE_ROWS - 1) * MahjongTileTableLayout.DISCARD_TILES_PER_ROW,
        )
        val wall = wallPlacement(position = TileWallPosition(side = 0, stack = 8, layer = 0), tileLayout = inset)
        val rowOuterEdge = lastSafeRow.z - CONTROLLER_CENTER_Z + size.height / 2.0
        val wallInnerFace = wall.z - CONTROLLER_CENTER_Z - size.height / 2.0

        assertEquals(MahjongTileTableLayout.discardWallClearanceMargin(size), wallInnerFace - rowOuterEdge, ABSOLUTE_TOLERANCE)
    }

    /** 斜擺的牌牆一端靠近牌河時，整齊排列的牌河往桌心收，三排牌（含一張側身標記牌）都不碰到那面牌牆。 */
    @Test
    fun `discard rows clear a tilted wall`() {
        TableWallStagger.entries.forEach { stagger ->
            val tilted = TableTileLayoutProfile(wallStagger = stagger, wallYaw = RIVER_TILT_DEGREES)
            val size = MahjongTileSize.BASE
            val walls = (0 until STACKS_PER_SIDE).map { stack ->
                val tile = wallPlacement(position = TileWallPosition(side = 0, stack = stack, layer = 0), tileLayout = tilted)
                seatFootprintOf(x = tile.x, z = tile.z, relativeYawRadians = tile.yaw * PI / 180.0, width = size.width, depth = size.height)
            }
            val rowCount = MahjongTileTableLayout.DISCARD_SAFE_ROWS * MahjongTileTableLayout.DISCARD_TILES_PER_ROW
            val sidewaysIndex = MahjongTileTableLayout.DISCARD_TILES_PER_ROW - 1
            (0 until rowCount).forEach { index ->
                val tile = discardPlacement(
                    seatLayout = MahjongTableSeatLayout.FOUR_PLAYER,
                    tileLayout = tilted,
                    discardIndex = index,
                    isSidewaysMarked = index == sidewaysIndex,
                    sidewaysMarkedDiscardIndex = sidewaysIndex,
                )
                val (halfX, halfZ) = if (index == sidewaysIndex) size.height / 2.0 to size.width / 2.0 else size.width / 2.0 to size.height / 2.0
                walls.forEach { wall -> assertTrue(!wall.overlapsAxisAligned(tile.x, tile.z, halfX, halfZ), "$stagger discard $index overlaps the tilted wall") }
            }
        }
    }

    /** 內縮、轉角超出與斜擺的牌牆縮小時，整面牌牆以桌心為中心等比例縮小，形狀不變。 */
    @Test
    fun `scaled walls keep the shape of their inset and overhang`() {
        val standard = TableTileLayoutProfile(wallInset = 0.105, wallStagger = TableWallStagger.LEFT, wallCornerOverhang = 0.18, wallYaw = 8.4375)
        val scaled = standard.copy(tileScale = SCALE)
        listOf(0, 8, STACKS_PER_SIDE - 1).forEach { stack ->
            val position = TileWallPosition(side = 0, stack = stack, layer = 0)
            val full = wallPlacement(position = position, tileLayout = standard)
            val small = wallPlacement(position = position, tileLayout = scaled)

            assertEquals((full.x - CONTROLLER_CENTER_X) * SCALE, small.x - CONTROLLER_CENTER_X, ABSOLUTE_TOLERANCE)
            assertEquals((full.z - CONTROLLER_CENTER_Z) * SCALE, small.z - CONTROLLER_CENTER_Z, ABSOLUTE_TOLERANCE)
        }
    }

    /** 縮小的牌河與牌牆一起以桌心為中心等比例縮小。 */
    @Test
    fun `scaled discard rows move inward in proportion to the tiles`() {
        val index = MahjongTileTableLayout.DISCARD_TILES_PER_ROW + 2
        val standard = discardPlacement(seatLayout = MahjongTableSeatLayout.FOUR_PLAYER, tileLayout = TableTileLayoutProfile.STANDARD, discardIndex = index)
        val scaled = discardPlacement(seatLayout = MahjongTableSeatLayout.FOUR_PLAYER, tileLayout = TableTileLayoutProfile(tileScale = SCALE), discardIndex = index)

        assertEquals((standard.x - CONTROLLER_CENTER_X) * SCALE, scaled.x - CONTROLLER_CENTER_X, ABSOLUTE_TOLERANCE)
        assertEquals((standard.z - CONTROLLER_CENTER_Z) * SCALE, scaled.z - CONTROLLER_CENTER_Z, ABSOLUTE_TOLERANCE)
    }

    /** 沒有實體牌牆時，散放的牌河在桌心留出中央那排公開牌不論朝向哪一家都放得下的圓；有實體牌牆時只留擲骰區。 */
    @Test
    fun `scatter area leaves the centre row free on a table without a wall`() {
        val scattered = TableTileLayoutProfile(discardArea = TableDiscardArea.SCATTERED)
        val size = MahjongTileSize.BASE
        val withWall = MahjongTileTableLayout.scatterBounds(scattered, STACKS_PER_SIDE, CENTER_ROW_TILES)
        val wallless = MahjongTileTableLayout.scatterBounds(scattered, null, CENTER_ROW_TILES)

        assertEquals(MahjongTileTableLayout.scatterDiceClearance(size), withWall.centerClearance, ABSOLUTE_TOLERANCE)
        assertTrue(wallless.centerClearance >= hypot(CENTER_ROW_TILES * (size.width + size.padding) / 2.0, size.height / 2.0))
        ScatteredDiscardLayout.pattern(ScatteredDiscardLayout.roundPatternSeed(Uuid.NIL, 0), wallless).forEach { slot ->
            assertTrue(ScatteredDiscardLayout.distanceFromCentre(slot, size) >= wallless.centerClearance, "$slot reaches the centre row")
        }
    }

    /** 縮小的牌：散放牌河的範圍與桌心留給擲骰的半徑都跟著牌等比例縮小。 */
    @Test
    fun `scaled scatter area and dice clearance shrink in proportion to the tiles`() {
        val standard = TableTileLayoutProfile(discardArea = TableDiscardArea.SCATTERED)
        val scaled = standard.copy(tileScale = SCALE)

        assertEquals(
            expected = MahjongTileTableLayout.scatterBounds(standard, STACKS_PER_SIDE).reach * SCALE,
            actual = MahjongTileTableLayout.scatterBounds(scaled, STACKS_PER_SIDE).reach,
            absoluteTolerance = ABSOLUTE_TOLERANCE,
        )
        assertEquals(
            expected = MahjongTileTableLayout.scatterDiceClearance(MahjongTileSize.BASE) * SCALE,
            actual = MahjongTileTableLayout.scatterDiceClearance(scaled.tileSize),
            absoluteTolerance = ABSOLUTE_TOLERANCE,
        )
    }

    /** 牌的縮放倍率超出範圍時拒絕。 */
    @Test
    fun `tile scale must stay within its range`() {
        assertFailsWith<IllegalArgumentException> { TableTileLayoutProfile(tileScale = TableTileLayoutProfile.MIN_TILE_SCALE - 0.01) }
        assertFailsWith<IllegalArgumentException> { TableTileLayoutProfile(tileScale = 1.01) }
        assertFailsWith<IllegalArgumentException> { TableTileLayoutProfile(tileScale = Double.NaN) }
        assertEquals(MahjongTileSize.BASE.scaled(SCALE), TableTileLayoutProfile(tileScale = SCALE).tileSize)
    }

    /** 上層應比下層高出一個牌深，水平位置不變。 */
    @Test
    fun `upper layer sits one tile depth above lower layer`() {
        val lower = wallPlacement(position = TileWallPosition(side = 0, stack = 0, layer = 0))
        val upper = wallPlacement(position = TileWallPosition(side = 0, stack = 0, layer = 1))

        assertEquals(lower.x, upper.x, ABSOLUTE_TOLERANCE)
        assertEquals(lower.z, upper.z, ABSOLUTE_TOLERANCE)
        val expectedLayerHeight = MahjongTileSize.BASE.depth + MahjongTileSize.BASE.padding
        assertEquals(expectedLayerHeight, upper.y - lower.y, ABSOLUTE_TOLERANCE)
    }

    /** 改變 [TileWallPosition.side] 應繞莊家局部南側旋轉 90 度一步。 */
    @Test
    fun `side rotates around dealer local south`() {
        val south = wallPlacement(position = TileWallPosition(side = 0, stack = 0, layer = 0))
        val west = wallPlacement(position = TileWallPosition(side = 1, stack = 0, layer = 0))

        assertEquals(-(south.z - CONTROLLER_CENTER_Z), west.x - CONTROLLER_CENTER_X, ABSOLUTE_TOLERANCE)
        assertEquals(south.x - CONTROLLER_CENTER_X, west.z - CONTROLLER_CENTER_Z, ABSOLUTE_TOLERANCE)
    }

    /** 桌子朝東時，局部座標還應再旋轉至世界東向。 */
    @Test
    fun `table facing rotates local placement into world`() {
        val northFacing = wallPlacement(tableFacing = MahjongTableFacing.NORTH)
        val eastFacing = wallPlacement(tableFacing = MahjongTableFacing.EAST)
        val northOffsetX = northFacing.x - CONTROLLER_CENTER_X
        val northOffsetZ = northFacing.z - CONTROLLER_CENTER_Z

        assertEquals(-northOffsetZ, eastFacing.x - CONTROLLER_CENTER_X, ABSOLUTE_TOLERANCE)
        assertEquals(northOffsetX, eastFacing.z - CONTROLLER_CENTER_Z, ABSOLUTE_TOLERANCE)
        assertNotEquals(northFacing.yaw, eastFacing.yaw)
    }

    /** 莊家不同座位時，同一個 [TileWallPosition] 應落在不同的世界局部側面。 */
    @Test
    fun `dealer seat index rotates wall side`() {
        val dealerZero = wallPlacement(dealerSeatIndex = 0)
        val dealerOne = wallPlacement(dealerSeatIndex = 1)

        assertNotEquals(dealerZero.x to dealerZero.z, dealerOne.x to dealerOne.z)
    }

    /** 沿牌牆的小數位移應在同一面相鄰墩位之間線性內插。 */
    @Test
    fun `along wall offset interpolates between adjacent stacks`() {
        val position = TileWallPosition(side = 0, stack = 0, layer = 0)
        val start = wallPlacement(position = position)
        val end = wallPlacement(position = position.copy(stack = 1))
        val shifted = wallPlacement(
            placement = TileWallPlacement(position, TileWallPlacementOffset(alongWallStacks = 0.25)),
        )

        assertEquals(start.x + (end.x - start.x) * 0.25, shifted.x, ABSOLUTE_TOLERANCE)
        assertEquals(start.z + (end.z - start.z) * 0.25, shifted.z, ABSOLUTE_TOLERANCE)
    }

    /** 同一面保留牌軌道套用分界位移後應保持一致 yaw，且相鄰牌墩的實際 footprint 不重疊。 */
    @Test
    fun `single side reserved track keeps yaw and spacing`() {
        MahjongTableFacing.entries.forEach { facing ->
            repeat(SIDE_COUNT) { side ->
                val placements = (15 downTo 6).map { stack ->
                    wallPlacement(
                        tableFacing = facing,
                        placement = TileWallPlacement(
                            position = TileWallPosition(side, stack, 0),
                            offset = TileWallPlacementOffset(alongWallStacks = 0.25),
                        ),
                    )
                }

                assertEquals(1, placements.map { it.yaw }.distinct().size)
                placements.zipWithNext().forEach { (left, right) ->
                    assertFalse(left.toFootprint().overlaps(right.toFootprint()))
                }
            }
        }
    }

    /** 沿牌牆的小數位移跨過牆角時，終點應在兩面相鄰墩位之間連續內插。 */
    @Test
    fun `along wall offset crosses a corner continuously`() {
        val position = TileWallPosition(side = 0, stack = STACKS_PER_SIDE - 1, layer = 0)
        val start = wallPlacement(position = position)
        val nextSide = wallPlacement(position = TileWallPosition(side = 1, stack = 0, layer = 0))
        val shifted = wallPlacement(
            placement = TileWallPlacement(position, TileWallPlacementOffset(alongWallStacks = 0.5)),
        )

        assertEquals((start.x + nextSide.x) / 2.0, shifted.x, ABSOLUTE_TOLERANCE)
        assertEquals((start.z + nextSide.z) / 2.0, shifted.z, ABSOLUTE_TOLERANCE)
    }

    /** 朝桌心的正規化位移應縮短一個牌高的水平半徑，不改變高度。 */
    @Test
    fun `toward center offset follows the local radial direction`() {
        val position = TileWallPosition(side = 0, stack = 3, layer = 0)
        val base = wallPlacement(position = position)
        val shifted = wallPlacement(
            placement = TileWallPlacement(position, TileWallPlacementOffset(towardTableCenterTiles = 1.0)),
        )
        val baseRadius = hypot(base.x - CONTROLLER_CENTER_X, base.z - CONTROLLER_CENTER_Z)
        val shiftedRadius = hypot(shifted.x - CONTROLLER_CENTER_X, shifted.z - CONTROLLER_CENTER_Z)

        assertEquals(MahjongTileSize.BASE.height, baseRadius - shiftedRadius, ABSOLUTE_TOLERANCE)
        assertEquals(base.y, shifted.y, ABSOLUTE_TOLERANCE)
    }

    /** 垂直正規化位移一層應等於一個牌深與層間縫隙的合計高度。 */
    @Test
    fun `upward offset uses the wall layer step`() {
        val position = TileWallPosition(side = 0, stack = 2, layer = 0)
        val base = wallPlacement(position = position)
        val shifted = wallPlacement(
            placement = TileWallPlacement(position, TileWallPlacementOffset(upwardLayers = 1.0)),
        )

        assertEquals(
            expected = MahjongTileSize.BASE.depth + MahjongTileSize.BASE.padding,
            actual = shifted.y - base.y,
            absoluteTolerance = ABSOLUTE_TOLERANCE,
        )
    }

    /** 離散方向應相對基本墩位旋轉，不影響其世界座標。 */
    @Test
    fun `orientation rotates relative to the base wall yaw`() {
        val position = TileWallPosition(side = 2, stack = 4, layer = 0)
        val base = wallPlacement(position = position)
        val yawOffsets = mapOf(
            TileWallPlacementOrientation.DEFAULT to 0.0f,
            TileWallPlacementOrientation.CLOCKWISE_90 to 90.0f,
            TileWallPlacementOrientation.HALF_TURN to 180.0f,
            TileWallPlacementOrientation.COUNTERCLOCKWISE_90 to -90.0f,
        )

        yawOffsets.forEach { (orientation, yawOffset) ->
            val rotated = wallPlacement(placement = TileWallPlacement(position, orientation = orientation))
            assertEquals(base.x, rotated.x, ABSOLUTE_TOLERANCE)
            assertEquals(base.y, rotated.y, ABSOLUTE_TOLERANCE)
            assertEquals(base.z, rotated.z, ABSOLUTE_TOLERANCE)
            assertEquals((base.yaw + yawOffset).mod(360.0f), rotated.yaw, ABSOLUTE_TOLERANCE.toFloat())
        }
    }

    /** 四種桌子朝向都應保留規則 offset 的距離與高度，不把局部軸誤當成固定世界軸。 */
    @Test
    fun `placement offsets rotate consistently for every table facing`() {
        val position = TileWallPosition(side = 1, stack = 5, layer = 0)
        MahjongTableFacing.entries.forEach { facing ->
            val base = wallPlacement(tableFacing = facing, position = position)
            val shifted = wallPlacement(
                tableFacing = facing,
                placement = TileWallPlacement(
                    position = position,
                    offset = TileWallPlacementOffset(towardTableCenterTiles = 0.5, upwardLayers = 0.5),
                ),
            )
            val horizontalDistance = hypot(shifted.x - base.x, shifted.z - base.z)

            assertEquals(MahjongTileSize.BASE.height * 0.5, horizontalDistance, ABSOLUTE_TOLERANCE)
            assertEquals(
                expected = (MahjongTileSize.BASE.depth + MahjongTileSize.BASE.padding) * 0.5,
                actual = shifted.y - base.y,
                absoluteTolerance = ABSOLUTE_TOLERANCE,
            )
        }
    }

    /** 超出墩數或層數範圍應直接拒絕，不產生不合理座標。 */
    @Test
    fun `layout rejects out of range stack or layer`() {
        assertFailsWith<IllegalArgumentException> {
            wallPlacement(position = TileWallPosition(side = 0, stack = STACKS_PER_SIDE, layer = 0))
        }
        assertFailsWith<IllegalArgumentException> {
            wallPlacement(position = TileWallPosition(side = 0, stack = 0, layer = 2))
        }
    }

    /** 手牌應等距排列、對稱置中，`tileIndex` 0 在最大 X、遞增時往負向移動，跟牌牆 `stack` 排列方向一致。 */
    @Test
    fun `hand tiles are evenly spaced and centered`() {
        val first = handPlacement(MahjongTableSeatLayout.FOUR_PLAYER, tileIndex = 0)
        val last = handPlacement(MahjongTableSeatLayout.FOUR_PLAYER, tileIndex = HAND_SIZE - 1)
        val middle = handPlacement(MahjongTableSeatLayout.FOUR_PLAYER, tileIndex = (HAND_SIZE - 1) / 2)
        val stackStep = MahjongTileSize.BASE.width + MahjongTileSize.BASE.padding

        assertEquals((HAND_SIZE - 1) * stackStep, first.x - last.x, ABSOLUTE_TOLERANCE)
        assertEquals(CONTROLLER_CENTER_X, middle.x, ABSOLUTE_TOLERANCE)
        assertEquals(first.z, last.z, ABSOLUTE_TOLERANCE)
    }

    /** 手牌垂直於側面的距離應比牌牆更靠桌緣（比 `halfSpan` 更遠離桌子中心）。 */
    @Test
    fun `hand tiles sit closer to the table edge than the wall`() {
        val hand = handPlacement(MahjongTableSeatLayout.FOUR_PLAYER, tileIndex = 0)
        val wall = wallPlacement(position = TileWallPosition(side = 0, stack = 0, layer = 0))
        val centerZ = CONTROLLER_CENTER_Z

        assertEquals(true, (hand.z - centerZ) > (wall.z - centerZ), "Hand offset ${hand.z - centerZ} should exceed wall offset ${wall.z - centerZ}")
    }

    /**
     * 不同座位 index 應落在不同的世界局部側面，且不經過莊家相對旋轉（跟牌牆不同）。座位 1 落在
     * EAST（`seatIndexToTableSide` 的順時針方向，跟牌牆自身組裝用的逆時針 `SIDE_ORDER` 是兩套獨立
     * 方向，見 `seatIndexToTableSide` KDoc），對應 `rotateForSide` 的 EAST 公式 `(z, -x)`。
     */
    @Test
    fun `hand seat index selects physical side directly`() {
        val seatZero = handPlacement(MahjongTableSeatLayout.FOUR_PLAYER, seatIndex = 0)
        val seatOne = handPlacement(MahjongTableSeatLayout.FOUR_PLAYER, seatIndex = 1)

        assertEquals(seatZero.z - CONTROLLER_CENTER_Z, seatOne.x - CONTROLLER_CENTER_X, ABSOLUTE_TOLERANCE)
        assertEquals(-(seatZero.x - CONTROLLER_CENTER_X), seatOne.z - CONTROLLER_CENTER_Z, ABSOLUTE_TOLERANCE)
    }

    /** 超出手牌張數範圍應直接拒絕。 */
    @Test
    fun `hand layout rejects out of range tile index`() {
        assertFailsWith<IllegalArgumentException> { handPlacement(MahjongTableSeatLayout.FOUR_PLAYER, tileIndex = HAND_SIZE) }
        assertFailsWith<IllegalArgumentException> { handPlacement(MahjongTableSeatLayout.FOUR_PLAYER, tileIndex = -1) }
    }

    /** 摸牌位應落在立牌列尾端（`tileIndex = 0`，玩家右手邊）外一段看得出來的縫隙，不是緊貼。 */
    @Test
    fun `drawn tile sits beyond the hand row edge with a visible gap`() {
        val firstStanding = handPlacement(MahjongTableSeatLayout.FOUR_PLAYER, handSize = HAND_SIZE, tileIndex = 0)
        val drawn = drawnTilePlacement(MahjongTableSeatLayout.FOUR_PLAYER, standingTileCount = HAND_SIZE)
        val stackStep = MahjongTileSize.BASE.width + MahjongTileSize.BASE.padding
        val gap = MahjongTileSize.BASE.width * MahjongTileTableLayout.DRAWN_TILE_GAP_RATIO

        assertEquals(stackStep + gap, drawn.x - firstStanding.x, ABSOLUTE_TOLERANCE)
        assertEquals(firstStanding.z, drawn.z, ABSOLUTE_TOLERANCE)
    }

    /** 摸牌位垂直於側面的距離應跟手牌共用同一個 `HAND_EDGE_OFFSET`。 */
    @Test
    fun `drawn tile shares the hand row's distance from center`() {
        val hand = handPlacement(MahjongTableSeatLayout.FOUR_PLAYER, tileIndex = 0)
        val drawn = drawnTilePlacement(MahjongTableSeatLayout.FOUR_PLAYER, standingTileCount = HAND_SIZE)

        assertEquals(hand.z, drawn.z, ABSOLUTE_TOLERANCE)
    }

    /** 牌河第 7 張（index 6）應換到下一排，跟前 6 張的垂直距離不同、第 0 欄的 X 相同。 */
    @Test
    fun `discard pile wraps to a new row after the row size`() {
        val firstOfRowOne = discardPlacement(MahjongTableSeatLayout.FOUR_PLAYER, discardIndex = 0)
        val lastOfRowOne = discardPlacement(MahjongTableSeatLayout.FOUR_PLAYER, discardIndex = MahjongTileTableLayout.DISCARD_TILES_PER_ROW - 1)
        val firstOfRowTwo = discardPlacement(MahjongTableSeatLayout.FOUR_PLAYER, discardIndex = MahjongTileTableLayout.DISCARD_TILES_PER_ROW)

        assertEquals(firstOfRowOne.z, lastOfRowOne.z, ABSOLUTE_TOLERANCE)
        assertEquals(firstOfRowOne.x, firstOfRowTwo.x, ABSOLUTE_TOLERANCE)
        assertNotEquals(firstOfRowOne.z, firstOfRowTwo.z)
    }

    /** 側身標記只改變 yaw（多轉 90 度），不改變座標。 */
    @Test
    fun `sideways marked discard tile only rotates yaw`() {
        val upright = discardPlacement(MahjongTableSeatLayout.FOUR_PLAYER, discardIndex = 0, isSidewaysMarked = false)
        val sideways = discardPlacement(MahjongTableSeatLayout.FOUR_PLAYER, discardIndex = 0, isSidewaysMarked = true)

        assertEquals(upright.x, sideways.x, ABSOLUTE_TOLERANCE)
        assertEquals(upright.y, sideways.y, ABSOLUTE_TOLERANCE)
        assertEquals(upright.z, sideways.z, ABSOLUTE_TOLERANCE)
        assertEquals(TableLayoutConstants.SIDEWAYS_YAW_OFFSET, ((sideways.yaw - upright.yaw) + FULL_YAW_DEGREES) % FULL_YAW_DEGREES, ABSOLUTE_TOLERANCE.toFloat())
    }

    /** 牌河整體應比牌牆更靠近桌子中心。 */
    @Test
    fun `discard pile sits closer to the table center than the wall`() {
        val discard = discardPlacement(MahjongTableSeatLayout.FOUR_PLAYER, discardIndex = 0)
        val wall = wallPlacement(position = TileWallPosition(side = 0, stack = 0, layer = 0))
        val centerZ = CONTROLLER_CENTER_Z

        assertEquals(true, (discard.z - centerZ) < (wall.z - centerZ), "Discard offset ${discard.z - centerZ} should be less than wall offset ${wall.z - centerZ}")
    }

    /** 負數 discardIndex 應直接拒絕。 */
    @Test
    fun `discard layout rejects negative index`() {
        assertFailsWith<IllegalArgumentException> { discardPlacement(MahjongTableSeatLayout.FOUR_PLAYER, discardIndex = -1) }
    }

    /**
     * 牌山還有剩餘牌時，第 [MahjongTileTableLayout.DISCARD_SAFE_ROWS] 排放滿後不應該新增第四排——
     * 應該固定停在最後一個安全排，沿著同一排方向繼續延伸（`z` 不變，`x` 持續往外）。
     */
    @Test
    fun `discard pile extends the last safe row instead of adding a fourth row while wall remains`() {
        val lastSafeRowStart = (MahjongTileTableLayout.DISCARD_SAFE_ROWS - 1) * MahjongTileTableLayout.DISCARD_TILES_PER_ROW
        val lastTileOfSafeRows = discardPlacement(MahjongTableSeatLayout.FOUR_PLAYER, discardIndex = lastSafeRowStart, wallRemaining = true)
        val overflow = discardPlacement(MahjongTableSeatLayout.FOUR_PLAYER, discardIndex = lastSafeRowStart + MahjongTileTableLayout.DISCARD_TILES_PER_ROW, wallRemaining = true)

        assertEquals(lastTileOfSafeRows.z, overflow.z, ABSOLUTE_TOLERANCE)
        assertNotEquals(lastTileOfSafeRows.x, overflow.x)
    }

    /** 牌山已經摸完時，第四排應該正常往桌緣方向新增，不再固定停在最後一個安全排。 */
    @Test
    fun `discard pile adds a fourth row once the wall is exhausted`() {
        val lastSafeRowStart = (MahjongTileTableLayout.DISCARD_SAFE_ROWS - 1) * MahjongTileTableLayout.DISCARD_TILES_PER_ROW
        val lastTileOfSafeRows = discardPlacement(MahjongTableSeatLayout.FOUR_PLAYER, discardIndex = lastSafeRowStart, wallRemaining = false)
        val fourthRowFirstTile = discardPlacement(MahjongTableSeatLayout.FOUR_PLAYER, discardIndex = lastSafeRowStart + MahjongTileTableLayout.DISCARD_TILES_PER_ROW, wallRemaining = false)

        assertNotEquals(lastTileOfSafeRows.z, fourthRowFirstTile.z)
    }

    /** 角落有物件時，第一組副露與物件之間隔一個 [MahjongTileTableLayout.meldGroupGap]。沒有物件時從桌角開始。 */
    @Test
    fun `meld start leaves a group gap after corner props only when there are any`() {
        assertEquals(0.0, MahjongTileTableLayout.meldStartOffset(0.0, MahjongTileSize.BASE), ABSOLUTE_TOLERANCE)
        assertEquals(0.3 + MahjongTileTableLayout.meldGroupGap(MahjongTileSize.BASE), MahjongTileTableLayout.meldStartOffset(0.3, MahjongTileSize.BASE), ABSOLUTE_TOLERANCE)
    }

    /** [MahjongTileTableLayout.handPlacement] 帶上非零 `handShift` 時，整排牌等量往玩家自己方向平移，牌與牌間距不變。 */
    @Test
    fun `hand placement shifts the whole row without compressing spacing`() {
        val shift = 0.4
        val unshifted = handPlacement(MahjongTableSeatLayout.FOUR_PLAYER, tileIndex = 0)
        val shiftedFirst = handPlacement(MahjongTableSeatLayout.FOUR_PLAYER, tileIndex = 0, handShift = shift)
        val shiftedLast = handPlacement(MahjongTableSeatLayout.FOUR_PLAYER, tileIndex = HAND_SIZE - 1, handShift = shift)
        val stackStep = MahjongTileSize.BASE.width + MahjongTileSize.BASE.padding

        assertEquals(shift, unshifted.x - shiftedFirst.x, ABSOLUTE_TOLERANCE)
        assertEquals((HAND_SIZE - 1) * stackStep, shiftedFirst.x - shiftedLast.x, ABSOLUTE_TOLERANCE)
    }

    /** `stack` 每加 1，掉落動畫延遲該多加一個 `WAVE_STEP_TICKS`。`stack = 0` 完全不延遲。 */
    @Test
    fun `wall drop start delay grows linearly with stack`() {
        assertEquals(0, MahjongTileMotionTimings.wallDropStartDelayTicks(0))
        assertEquals(2 * MahjongTileMotionTimings.wallDropStartDelayTicks(1), MahjongTileMotionTimings.wallDropStartDelayTicks(2))
    }

    /** 總動畫時長應等於最後一墩（`stack = stacksPerSide - 1`）的延遲，加上單次動畫本身的時長。 */
    @Test
    fun `wall drop animation ticks accounts for the last stack plus a full animation`() {
        val stacksPerSide = 17
        val expected = MahjongTileMotionTimings.wallDropStartDelayTicks(stacksPerSide - 1) + TileMotionAnimationSpec.DEFAULT_DURATION_TICKS

        assertEquals(expected, MahjongTileMotionTimings.wallDropAnimationTicks(stacksPerSide))
    }

    /** 只有一墩（或零墩）時，不需要任何 stagger，總時長就是單次動畫時長。 */
    @Test
    fun `wall drop animation ticks has no stagger for a single stack`() {
        assertEquals(TileMotionAnimationSpec.DEFAULT_DURATION_TICKS, MahjongTileMotionTimings.wallDropAnimationTicks(1))
        assertEquals(TileMotionAnimationSpec.DEFAULT_DURATION_TICKS, MahjongTileMotionTimings.wallDropAnimationTicks(0))
    }

    /**
     * 每多一次抓取，延遲該多加一個 [MahjongTileMotionTimings.DEAL_TURN_STAGGER_TICKS]（只等上一次起飛
     * 播完，不等上一次整段落地）。`turnIndex = 0` 完全不延遲。
     */
    @Test
    fun `deal batch start delay grows by one turn stagger each time`() {
        assertEquals(0, MahjongTileMotionTimings.dealBatchStartDelayTicks(0))
        assertEquals(MahjongTileMotionTimings.DEAL_TURN_STAGGER_TICKS, MahjongTileMotionTimings.dealBatchStartDelayTicks(1))
        assertEquals(2 * MahjongTileMotionTimings.DEAL_TURN_STAGGER_TICKS, MahjongTileMotionTimings.dealBatchStartDelayTicks(2))
    }

    /** 總動畫時長應等於最後一批的延遲，加上單一批次本身（起飛＋隱形間隔＋落下）與最後統一翻牌的時長。 */
    @Test
    fun `deal animation ticks accounts for the last batch plus flip`() {
        val batchCount = 4
        val expected = MahjongTileMotionTimings.dealBatchStartDelayTicks(batchCount - 1) +
            MahjongTileMotionTimings.DEAL_LIFT_DURATION_TICKS +
            MahjongTileMotionTimings.DEAL_SNAP_GAP_TICKS +
            MahjongTileMotionTimings.DEAL_DROP_DURATION_TICKS +
            MahjongTileMotionTimings.DEAL_FLIP_GAP_TICKS +
            MahjongTileMotionTimings.DEAL_FLIP_DURATION_TICKS

        assertEquals(expected, MahjongTileMotionTimings.dealAnimationTicks(batchCount))
    }

    /** 只有一批（或零批）時，不需要任何批次間隔，總時長就是單一批次本身加上翻牌動畫的時長。 */
    @Test
    fun `deal animation ticks has no stagger for a single batch`() {
        val singleBatchDuration = MahjongTileMotionTimings.DEAL_LIFT_DURATION_TICKS +
            MahjongTileMotionTimings.DEAL_SNAP_GAP_TICKS +
            MahjongTileMotionTimings.DEAL_DROP_DURATION_TICKS +
            MahjongTileMotionTimings.DEAL_FLIP_GAP_TICKS +
            MahjongTileMotionTimings.DEAL_FLIP_DURATION_TICKS

        assertEquals(singleBatchDuration, MahjongTileMotionTimings.dealAnimationTicks(1))
        assertEquals(singleBatchDuration, MahjongTileMotionTimings.dealAnimationTicks(0))
    }

    /** 建立固定 controller 與可覆寫輸入的測試 placement。 */
    private fun wallPlacement(
        tableFacing: MahjongTableFacing = MahjongTableFacing.NORTH,
        dealerSeatIndex: Int = 0,
        position: TileWallPosition = TileWallPosition(side = 0, stack = 0, layer = 0),
        placement: TileWallPlacement = TileWallPlacement(position),
        stacksPerSide: Int = STACKS_PER_SIDE,
        sideCount: Int = SIDE_COUNT,
        quarterTurns: List<Int> = List(sideCount) { (dealerSeatIndex - it).mod(sideCount) },
        tileLayout: TableTileLayoutProfile = TableTileLayoutProfile.STANDARD,
    ): MahjongTileWallPlacement = MahjongTileTableLayout.wallPlacement(
        controllerX = 10,
        controllerY = 64,
        controllerZ = -4,
        tableFacing = tableFacing,
        sideLayout = MahjongTileWallSideLayout.resolve(
            arrangement = TileWallSideArrangement(
                reference = TileWallSideReference.TABLE,
                quarterTurns = quarterTurns,
            ),
            dealerSide = MahjongTableSide.SOUTH,
        ),
        tileLayout = tileLayout,
        sideStacks = TileWallSideStacks.uniform(sideCount, stacksPerSide),
        placement = placement,
    )

    /** 建立固定 controller 與可覆寫輸入的測試手牌 placement。 */
    private fun handPlacement(
        seatLayout: MahjongTableSeatLayout,
        tableFacing: MahjongTableFacing = MahjongTableFacing.NORTH,
        tileLayout: TableTileLayoutProfile = TableTileLayoutProfile.STANDARD,
        seatIndex: Int = 0,
        handSize: Int = HAND_SIZE,
        tileIndex: Int = 0,
        handShift: Double = 0.0,
    ): MahjongTileWallPlacement = MahjongTileTableLayout.handPlacement(
        controllerX = 10,
        controllerY = 64,
        controllerZ = -4,
        tableFacing = tableFacing,
        seatLayout = seatLayout,
        tileLayout = tileLayout,
        seatIndex = seatIndex,
        handSize = handSize,
        tileIndex = tileIndex,
        handShift = handShift,
    )

    /** 建立固定 controller 與可覆寫輸入的測試摸牌位 placement。 */
    private fun drawnTilePlacement(
        seatLayout: MahjongTableSeatLayout,
        tableFacing: MahjongTableFacing = MahjongTableFacing.NORTH,
        tileLayout: TableTileLayoutProfile = TableTileLayoutProfile.STANDARD,
        seatIndex: Int = 0,
        standingTileCount: Int = HAND_SIZE,
        handShift: Double = 0.0,
    ): MahjongTileWallPlacement = MahjongTileTableLayout.drawnTilePlacement(
        controllerX = 10,
        controllerY = 64,
        controllerZ = -4,
        tableFacing = tableFacing,
        seatLayout = seatLayout,
        tileLayout = tileLayout,
        seatIndex = seatIndex,
        standingTileCount = standingTileCount,
        handShift = handShift,
    )

    /** 建立固定 controller 與可覆寫輸入的測試牌河 placement。 */
    private fun discardPlacement(
        seatLayout: MahjongTableSeatLayout,
        tableFacing: MahjongTableFacing = MahjongTableFacing.NORTH,
        tileLayout: TableTileLayoutProfile = TableTileLayoutProfile.STANDARD,
        seatIndex: Int = 0,
        discardIndex: Int = 0,
        isSidewaysMarked: Boolean = false,
        sidewaysMarkedDiscardIndex: Int? = null,
        wallRemaining: Boolean = true,
    ): MahjongTileWallPlacement = MahjongTileTableLayout.discardPlacement(
        controllerX = 10,
        controllerY = 64,
        controllerZ = -4,
        tableFacing = tableFacing,
        seatLayout = seatLayout,
        tileLayout = tileLayout,
        seatIndex = seatIndex,
        discardIndex = discardIndex,
        isSidewaysMarked = isSidewaysMarked,
        sidewaysMarkedDiscardIndex = sidewaysMarkedDiscardIndex,
        wallRemaining = wallRemaining,
    )

    /** showcase 錨點固定落在 controller 的桌面中心，不受牌張、座位或桌子朝向影響。 */
    @Test
    fun `showcase stage is anchored at tabletop center`() {
        val placement = MahjongTileTableLayout.showcaseStagePlacement(controllerX = 10, controllerY = 64, controllerZ = -4)

        assertEquals(CONTROLLER_CENTER_X, placement.x, ABSOLUTE_TOLERANCE)
        assertEquals(65.0, placement.y, ABSOLUTE_TOLERANCE)
        assertEquals(CONTROLLER_CENTER_Z, placement.z, ABSOLUTE_TOLERANCE)
        assertEquals(0.0f, placement.yaw)
    }

    /** 一張躺平牌的世界水平 footprint，用來檢查不同墩是否重疊。 */
    private data class Footprint(val minX: Double, val maxX: Double, val minZ: Double, val maxZ: Double)

    /** 依 yaw 判斷躺平牌的沿墩排列方向與垂直方向何者對應世界 X／Z，算出其 footprint。 */
    private fun MahjongTileWallPlacement.toFootprint(): Footprint {
        val alongHalf = MahjongTileSize.BASE.width / 2.0
        val perpendicularHalf = MahjongTileSize.BASE.height / 2.0
        val normalizedYaw = ((yaw % FULL_YAW_DEGREES) + FULL_YAW_DEGREES) % FULL_YAW_DEGREES
        val (halfX, halfZ) = if (normalizedYaw == 0.0f || normalizedYaw == 180.0f) {
            alongHalf to perpendicularHalf
        } else {
            perpendicularHalf to alongHalf
        }
        return Footprint(minX = x - halfX, maxX = x + halfX, minZ = z - halfZ, maxZ = z + halfZ)
    }

    /** 只有 X 範圍與 Z 範圍都有正重疊時才視為碰撞。剛好貼齊的邊界不算碰撞。 */
    private fun Footprint.overlaps(other: Footprint): Boolean {
        val overlapX = minOf(maxX, other.maxX) - maxOf(minX, other.minX)
        val overlapZ = minOf(maxZ, other.maxZ) - maxOf(minZ, other.minZ)
        return overlapX > ABSOLUTE_TOLERANCE && overlapZ > ABSOLUTE_TOLERANCE
    }

    /** 座位正面朝向與該座位手牌、直立副露牌的 yaw 相同。 */
    @Test
    fun `seat yaw matches hand and upright meld tiles`() {
        MahjongTableFacing.entries.forEach { facing ->
            (0..3).forEach { seat ->
                val hand = MahjongTileTableLayout.handPlacement(
                    controllerX = 0,
                    controllerY = 64,
                    controllerZ = 0,
                    tableFacing = facing,
                    seatLayout = MahjongTableSeatLayout.FOUR_PLAYER,
                    tileLayout = TableTileLayoutProfile.STANDARD,
                    seatIndex = seat,
                    handSize = 13,
                    tileIndex = 0,
                )
                val meld = MahjongTileTableLayout.meldPlacement(
                    controllerX = 0,
                    controllerY = 64,
                    controllerZ = 0,
                    tableFacing = facing,
                    seatLayout = MahjongTableSeatLayout.FOUR_PLAYER,
                    tileLayout = TableTileLayoutProfile.STANDARD,
                    seatIndex = seat,
                    alongOffsetFromCorner = 0.1,
                    isSidewaysTile = false,
                )
                assertEquals(hand.yaw, MahjongTileTableLayout.seatYaw(facing, MahjongTableSeatLayout.FOUR_PLAYER, seat), "$facing seat $seat")
                assertEquals(meld.yaw, MahjongTileTableLayout.seatYaw(facing, MahjongTableSeatLayout.FOUR_PLAYER, seat), "$facing seat $seat")
            }
        }
    }

    /** 固定 controller 中心、每面墩數與浮點容許誤差。 */
    private companion object {
        /** 台麻的牌牆斜擺角度，6/256 圈。 */
        const val TILT_DEGREES: Double = 8.4375

        /** 牌寬方向與 X 軸夾角的餘弦超過這個值時，視為沿 X 軸排列的牌牆。 */
        const val ALONG_X: Double = 0.9

        const val STACKS_PER_SIDE: Int = 17

        /** 沒有實體牌牆時排在桌子中央的公開牌張數，例如日麻最多的寶牌指示牌。 */
        const val CENTER_ROW_TILES: Int = 5

        /** 讓整齊排列的牌河往桌心收、相鄰兩家仍不相碰的內縮距離。 */
        const val RIVER_INSET: Double = 0.04

        /** 讓整齊排列的牌河往桌心收、相鄰兩家仍不相碰的斜擺角度，2/256 圈。 */
        const val RIVER_TILT_DEGREES: Double = 2.8125

        /** 縮小測試使用的牌縮放倍率。 */
        const val SCALE: Double = 0.8

        /** 縮小的牌排成比標準牌牆還長的墩數。 */
        const val LONG_WALL_STACKS: Int = 22
        const val SIDE_COUNT: Int = 4
        const val THREE_PLAYER_SIDE_COUNT: Int = 3
        const val THREE_PLAYER_STACKS_PER_SIDE: Int = 18
        const val HAND_SIZE: Int = 13
        const val CONTROLLER_CENTER_X: Double = 10.5
        const val CONTROLLER_CENTER_Z: Double = -3.5
        const val ABSOLUTE_TOLERANCE: Double = 1e-9
        const val FULL_YAW_DEGREES: Float = 360.0f
    }
}
