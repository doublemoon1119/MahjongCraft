package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableFacing
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableSeatLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.MahjongTileSize
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableDiscardArea
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableTileLayoutProfile
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableTileLayoutProfileDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableWallStagger
import com.doublemoon1119.mahjongcraft.platform.minecraft.extension.BundledMinecraftTestExtensions
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.MahjongTileWallPlacement
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.wall.FULL_WALL_SIDE_LAYOUT
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.wall.fullWallPlacements
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.wall.fullWallSideStacks
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 驗證整齊排列的牌河：三排之後放到玩家右手邊的角落，再往上疊，不碰到其他玩家的牌河與還沒摸走的牌牆。 */
class RowDiscardLayoutTest {
    /** 第 19 張起放在主要區塊右邊，每排三張，由左往右、由桌心往桌緣排，三排與主要區塊對齊。 */
    @Test
    fun `discards after the third row fill the corner on the right`() {
        val river = river(TableTileLayoutProfile.STANDARD, seatIndex = 0, count = TILES_PER_LAYER)
        val size = MahjongTileSize.BASE
        (0 until ROWS).forEach { row ->
            val main = river.subList(row * MAIN_ROW_TILES, (row + 1) * MAIN_ROW_TILES)
            val corner = river.subList(MAIN_TILES + row * CORNER_ROW_TILES, MAIN_TILES + (row + 1) * CORNER_ROW_TILES)

            corner.forEach { assertEquals(main.first().z, it.z, TOLERANCE, "Row $row is not aligned") }
            corner.zipWithNext { left, right -> assertEquals(size.width + size.padding, right.x - left.x, TOLERANCE) }
            assertEquals(river[MAIN_TILES].x, corner.first().x, TOLERANCE)
        }
        assertTrue(river[MAIN_TILES].z < river[MAIN_TILES + CORNER_ROW_TILES].z, "The corner does not start with the row closest to the centre")
        assertTrue(river.all { it.y == river.first().y })
    }

    /** 不論側身標記牌在哪一格，角落區塊其他排的牌都不移動，兩個區塊之間至少隔半張牌寬。 */
    @Test
    fun `a sideways discard leaves a visible gap and does not move the corner`() {
        val size = MahjongTileSize.BASE
        val upright = river(TableTileLayoutProfile.STANDARD, seatIndex = 0, count = TILES_PER_LAYER)
        (0 until MAIN_TILES).forEach { sidewaysIndex ->
            val river = river(TableTileLayoutProfile.STANDARD, seatIndex = 0, count = TILES_PER_LAYER, sidewaysIndex = sidewaysIndex)
            assertEquals(upright.drop(MAIN_TILES), river.drop(MAIN_TILES))
            (0 until ROWS).forEach { row ->
                val lastIndex = (row + 1) * MAIN_ROW_TILES - 1
                val halfWidth = (if (lastIndex == sidewaysIndex) size.height else size.width) / 2.0
                val gap = river[MAIN_TILES + row * CORNER_ROW_TILES].x - size.width / 2.0 - (river[lastIndex].x + halfWidth)
                assertTrue(gap >= size.width / 2.0 - TOLERANCE, "Row $row leaves $gap with a sideways discard at $sidewaysIndex")
            }
        }
    }

    /** 放滿一層後從第一張的位置往上疊，每一層剛好貼在下一層上面，沒有層數上限。 */
    @Test
    fun `a full layer continues on top of the first discard`() {
        val size = MahjongTileSize.BASE
        val river = river(TableTileLayoutProfile.STANDARD, seatIndex = 0, count = TILES_PER_LAYER * LAYERS)
        river.forEachIndexed { index, tile ->
            val below = river[index % TILES_PER_LAYER]
            assertEquals(below.x, tile.x, TOLERANCE)
            assertEquals(below.z, tile.z, TOLERANCE)
            assertEquals(below.y + index / TILES_PER_LAYER * (size.depth + size.padding), tile.y, TOLERANCE)
        }
    }

    /** 側身標記牌只挪動自己那一層的那一排，上下兩層的牌留在原位，同一層仍不重疊。 */
    @Test
    fun `a sideways discard on one layer leaves the other layers in place`() {
        val count = TILES_PER_LAYER * LAYERS
        val upright = river(TableTileLayoutProfile.STANDARD, seatIndex = 0, count = count)
        (0 until count).forEach { sidewaysIndex ->
            val river = river(TableTileLayoutProfile.STANDARD, seatIndex = 0, count = count, sidewaysIndex = sidewaysIndex)
            river.chunked(TILES_PER_LAYER).forEachIndexed { layer, tiles ->
                if (layer != sidewaysIndex / TILES_PER_LAYER) assertEquals(upright.subList(layer * TILES_PER_LAYER, (layer + 1) * TILES_PER_LAYER), tiles)
                assertNoOverlap(tiles, "Sideways discard at $sidewaysIndex")
            }
        }
    }

    /**
     * 四面牌牆一張都沒摸走、每家牌河都放滿一層時，任何兩張牌都不重疊。涵蓋王牌留在任何位置的情況。
     *
     * 每一格輪流放側身標記牌，檢查標準配置與內建規則登記的整齊牌河配置，以及 17 墩與 18 墩的牌牆。
     */
    @Test
    fun `full rivers clear each other and every wall still standing`() {
        val registry = TableTileLayoutProfileRegistryImpl().apply { BundledMinecraftTestExtensions.all.forEach { it.registerTableTileLayoutProfiles(this) } }
        val profiles = (registry.registrationKeys.map(registry::profileFor) + TableTileLayoutProfile.STANDARD).filter { it.discardArea == TableDiscardArea.ROWS }.distinct()
        assertTrue(profiles.size > 1, "No built-in rule with its own layout uses rows")
        profiles.forEach { profile ->
            WALL_STACKS.forEach { stacks ->
                val wall = standingWall(profile, stacks)
                (0 until TILES_PER_LAYER).forEach { sidewaysIndex ->
                    val rivers = SEATS.flatMap { seat -> river(profile, seat, count = TILES_PER_LAYER, sidewaysIndex = sidewaysIndex) }
                    assertNoOverlap(rivers, "$profile sideways discard at $sidewaysIndex")
                    rivers.forEach { discard ->
                        assertTrue(wall.none { overlaps(it, discard) }, "$profile with $stacks stacks: $discard reaches the wall, sideways discard at $sidewaysIndex")
                    }
                }
            }
        }
    }

    /**
     * 登記得進去的斜擺與內縮牌牆都不碰到牌河，相鄰兩家的牌河也不重疊。角落放不下時改成放滿三排就往上疊，
     * 仍然登記得進去，也不列為已棄用。
     */
    @Test
    fun `tilted and inset walls clear the rivers with or without the corner`() {
        val profiles = TableWallStagger.entries.flatMap { stagger ->
            (0..TILT_STEPS step TILT_STEP).flatMap { step ->
                INSETS.map { inset -> TableTileLayoutProfile(wallInset = inset, wallStagger = stagger, wallYaw = step * TableTileLayoutProfile.WALL_YAW_STEP) }
            }
        }
        val (accepted, rejected) = profiles.partition(::registers)
        // 被拒絕的配置確實擺不下：牌牆超出桌面，或不用角落時相鄰兩家的牌河仍碰在一起。
        rejected.forEach { profile ->
            val rivers = SEATS.map { seat -> river(profile, seat, count = MAIN_TILES).map { it.flat() } }
            val meets = rivers.first().any { discard -> rivers.drop(1).flatten().any { ScatteredDiscardLayout.overlaps(it, discard, MahjongTileSize.BASE) } }
            val leavesTable = MahjongTileTableLayout.wallTableOverhang(MahjongTileTableLayout.STANDARD_WALL_STACKS_PER_SIDE, profile) > 0.0
            assertTrue(meets || leavesTable, "$profile is rejected although it fits")
        }
        val (withCorner, stacked) = accepted.partition(MahjongTileTableLayout::discardCornerFits)
        assertTrue(withCorner.any { it.wallYaw > 0.0 }, "No tilted wall leaves room for the corner")
        assertTrue(stacked.isNotEmpty(), "Every accepted wall leaves room for the corner")

        accepted.forEach { profile ->
            val usesCorner = profile in withCorner
            assertNull(MahjongTileTableLayout.centreDiscardReason(profile), "$profile")
            val layerTiles = if (usesCorner) TILES_PER_LAYER else MAIN_TILES
            val wall = standingWall(profile, MahjongTileTableLayout.STANDARD_WALL_STACKS_PER_SIDE)
            (0 until layerTiles).forEach { sidewaysIndex ->
                val rivers = SEATS.map { seat -> river(profile, seat, count = layerTiles, sidewaysIndex = sidewaysIndex) }
                rivers.first().forEach { discard ->
                    assertTrue(wall.none { overlaps(it, discard) }, "$profile: $discard reaches the wall, sideways discard at $sidewaysIndex")
                    assertTrue(rivers.drop(1).flatten().none { overlaps(it, discard) }, "$profile: $discard reaches another river, sideways discard at $sidewaysIndex")
                }
            }
        }
    }

    /** 角落放不下時，第 19 張起從第一張的位置往上疊，每一層只有主要區塊。 */
    @Test
    fun `discards stack after three rows when the corner has no room`() {
        val profile = (0..TILT_STEPS).map { step -> TableTileLayoutProfile(wallYaw = step * TableTileLayoutProfile.WALL_YAW_STEP) }
            .first { !MahjongTileTableLayout.discardCornerFits(it) }
        assertTrue(registers(profile), "$profile")

        val size = profile.tileSize
        val river = river(profile, seatIndex = 0, count = MAIN_TILES * LAYERS)
        assertEquals(MAIN_TILES, river.take(MAIN_TILES).map { it.x to it.z }.distinct().size)
        river.forEachIndexed { index, tile ->
            val below = river[index % MAIN_TILES]
            assertEquals(below.x, tile.x, TOLERANCE)
            assertEquals(below.z, tile.z, TOLERANCE)
            assertEquals(below.y + index / MAIN_TILES * (size.depth + size.padding), tile.y, TOLERANCE)
        }
    }

    /** @return 配置登記得進去時為 true。 */
    private fun registers(profile: TableTileLayoutProfile): Boolean = runCatching { TableTileLayoutProfileRegistryImpl().register(TableTileLayoutProfileDefinition("example:rows", profile)) }.isSuccess

    /** 同一組牌中任兩張都不重疊。 */
    private fun assertNoOverlap(tiles: List<MahjongTileWallPlacement>, message: String) = tiles.forEachIndexed { index, first ->
        tiles.drop(index + 1).forEach { second -> assertFalse(overlaps(first, second), "$message: $first overlaps $second") }
    }

    /** 兩張平放的牌在水平方向是否重疊，斜放的牌以實際的長方形判斷。 */
    private fun overlaps(first: MahjongTileWallPlacement, second: MahjongTileWallPlacement): Boolean = ScatteredDiscardLayout.overlaps(first.flat(), second.flat(), CONTACT_SIZE)

    /** 換成以水平位置與角度表示的一張牌。 */
    private fun MahjongTileWallPlacement.flat() = ScatteredDiscard(x = x, y = 0.0, z = z, angleDegrees = yaw)

    /** @return 四面完整牌牆下層的每一張牌。 */
    private fun standingWall(profile: TableTileLayoutProfile, stacks: Int): List<MahjongTileWallPlacement> = fullWallPlacements(stacks).filter { it.position.layer == 0 }.map { placement ->
        MahjongTileTableLayout.wallPlacement(
            controllerX = 0,
            controllerY = 0,
            controllerZ = 0,
            tableFacing = MahjongTableFacing.NORTH,
            sideLayout = FULL_WALL_SIDE_LAYOUT,
            tileLayout = profile,
            sideStacks = fullWallSideStacks(stacks),
            placement = placement,
        )
    }

    /** @return 一位玩家打出 [count] 張牌時的牌河，[sidewaysIndex] 那一張側身。 */
    private fun river(profile: TableTileLayoutProfile, seatIndex: Int, count: Int, sidewaysIndex: Int? = null): List<MahjongTileWallPlacement> = (0 until count).map { index ->
        MahjongTileTableLayout.discardPlacement(
            controllerX = 0,
            controllerY = 0,
            controllerZ = 0,
            tableFacing = MahjongTableFacing.NORTH,
            seatLayout = MahjongTableSeatLayout.FOUR_PLAYER,
            tileLayout = profile,
            seatIndex = seatIndex,
            discardIndex = index,
            isSidewaysMarked = index == sidewaysIndex,
            sidewaysMarkedDiscardIndex = sidewaysIndex,
        )
    }

    private companion object {
        /** 位置比較的容許誤差。 */
        const val TOLERANCE: Double = 1.0e-9

        /** 每個區塊的排數。 */
        const val ROWS: Int = 3

        /** 主要區塊每排的張數。 */
        const val MAIN_ROW_TILES: Int = 6

        /** 主要區塊的張數。 */
        const val MAIN_TILES: Int = 18

        /** 角落區塊每排的張數。 */
        const val CORNER_ROW_TILES: Int = 3

        /** 每一層的張數。 */
        const val TILES_PER_LAYER: Int = 27

        /** 檢查疊放時的層數。 */
        const val LAYERS: Int = 4

        /** 四個座位。 */
        val SEATS: IntRange = 0..3

        /** 內建整齊牌河規則的牌牆每面最多的墩數。 */
        val WALL_STACKS: List<Int> = listOf(17, 18)

        /** 檢查的斜擺角度最多幾格。 */
        const val TILT_STEPS: Int = 16

        /** 相鄰兩個檢查的斜擺角度相差幾格。 */
        const val TILT_STEP: Int = 2

        /** 檢查的牌牆內縮距離。 */
        val INSETS: List<Double> = listOf(0.0, 0.05, 0.1, 0.15)

        /** 不含牌間縫隙的牌，用來判斷牌本身是否重疊，貼齊時容許浮點誤差。 */
        val CONTACT_SIZE: MahjongTileSize = MahjongTileSize.BASE.let { it.copy(width = it.width - 1.0e-6, height = it.height - 1.0e-6, padding = 0.0) }
    }
}
