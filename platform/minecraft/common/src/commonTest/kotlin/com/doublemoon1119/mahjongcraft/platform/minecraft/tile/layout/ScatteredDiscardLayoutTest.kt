package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout

import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableFacing
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableSeatLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableSide
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.MahjongTileSize
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableDiscardArea
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableTileLayoutProfile
import com.doublemoon1119.mahjongcraft.platform.minecraft.extension.BundledMinecraftTestExtensions
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.wall.FULL_WALL_SIDE_LAYOUT
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.wall.fullWallPlacements
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.wall.fullWallSideStacks
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleModuleIds
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeIdentifiedTileFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeDiscardPile
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlin.math.hypot
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid
/** 驗證散放牌河的位置表與挑位置：不重疊、不碰牌牆與擲骰區、內建台麻不會疊牌，先打出的牌不會移動。 */
class ScatteredDiscardLayoutTest {
    /**
     * 每一張位置表的位置都在牌河範圍內、兩兩不重疊，位置數多於台麻牌河上同時可能存在的牌數。有花牌與沒有花牌的牌桌都檢查。
     */
    @Test
    fun `every pattern fits the most discards a taiwan river can hold`() {
        TAIWAN_TABLES.forEach { (wallStacks, mostRiverTiles) ->
            val bounds = MahjongTileTableLayout.scatterBounds(taiwanTileLayout(), wallStacks)
            ScatteredDiscardLayout.PATTERN_SEEDS.forEach { seed ->
                val slots = ScatteredDiscardLayout.pattern(seed, bounds).slots

                assertTrue(slots.size >= mostRiverTiles, "Seed $seed has ${slots.size} slots for $wallStacks stacks, needs $mostRiverTiles")
                slots.forEach { slot -> assertTrue(ScatteredDiscardLayout.fits(slot, bounds), "Seed $seed slot leaves the river: $slot") }
                slots.forEachIndexed { index, first ->
                    slots.drop(index + 1).forEach { second -> assertFalse(ScatteredDiscardLayout.overlaps(first, second, MahjongTileSize.BASE), "Seed $seed: $first overlaps $second") }
                }
            }
        }
    }

    /** 位置表的每個位置都不碰到實際擺出的牌牆牌（含斜擺），整張牌都在擲骰區之外。角度涵蓋四個方向。 */
    @Test
    fun `patterns keep clear of the walls and the dice area and turn every way`() {
        val wallTiles = wallFootprints()
        val slots = ScatteredDiscardLayout.pattern(ScatteredDiscardLayout.PATTERN_SEEDS.first(), reach()).slots

        slots.forEach { slot ->
            val polygon = ScatteredDiscardLayout.corners(slot, MahjongTileSize.BASE).map { (x, z) -> SeatWallFootprint.Point(x, z) }
            assertTrue(wallTiles.none { it.overlapsConvex(polygon) }, "Slot reaches a wall: $slot")
            assertTrue(ScatteredDiscardLayout.distanceFromCentre(slot, MahjongTileSize.BASE) >= MahjongTileTableLayout.scatterDiceClearance(MahjongTileSize.BASE), "Slot enters the dice area: $slot")
        }
        assertTrue((0 until QUADRANTS).all { quadrant -> slots.any { (it.angleDegrees / QUARTER_TURN_DEGREES).toInt() == quadrant } })
    }

    /** 同一張桌子相鄰兩局用不同的位置表。 */
    @Test
    fun `consecutive rounds use different patterns`() {
        val random = Random(SEED)
        repeat(TABLES) {
            val tableId = Uuid.fromLongs(random.nextLong(), random.nextLong())
            (0 until ROUNDS).forEach { roundSerial ->
                assertNotEquals(
                    illegal = ScatteredDiscardLayout.pattern(ScatteredDiscardLayout.roundPatternSeed(tableId, roundSerial), reach()),
                    actual = ScatteredDiscardLayout.pattern(ScatteredDiscardLayout.roundPatternSeed(tableId, roundSerial + 1), reach()),
                    message = "Round $roundSerial and the next share a pattern",
                )
            }
        }
    }

    /**
     * 一局打到牌河最多的牌數，中間穿插被鳴走的牌：牌河上的牌都在桌面上、互不重疊。有空位時牌落在打牌者那一側。
     */
    @Test
    fun `a full taiwan round never stacks discards`() {
        val pattern = ScatteredDiscardLayout.pattern(ScatteredDiscardLayout.PATTERN_SEEDS.first(), reach())
        val requests = fullRound(Random(SEED))
        val placed = ScatteredDiscardLayout.assign(pattern, ScatteredDiscardLayout.PATTERN_SEEDS.first(), requests, MahjongTileSize.BASE)
        val inRiver = requests.filterNot { it.isTaken }.map { placed.getValue(it.tileId) }

        assertTrue(inRiver.all { it.y == 0.0 }, "A discard was stacked")
        inRiver.forEachIndexed { index, first -> inRiver.drop(index + 1).forEach { second -> assertFalse(ScatteredDiscardLayout.overlaps(first, second, MahjongTileSize.BASE)) } }
        requests.take(EARLY_DISCARDS).forEach { request ->
            val discard = placed.getValue(request.tileId)
            assertTrue(discard.x * request.towardX + discard.z * request.towardZ > 0.0, "Early discard $discard is not on its discarder's side")
        }
    }

    /**
     * 中央方塊完全沒有位置。桌面局況以外的位置用完之前，沒有牌壓到它的外圈。每一張位置表都檢查。
     */
    @Test
    fun `discards stay off the centre panel until the rest of the river is full`() {
        TAIWAN_TABLES.forEach { (wallStacks, mostRiverTiles) ->
            val bounds = MahjongTileTableLayout.scatterBounds(taiwanTileLayout(), wallStacks)
            ScatteredDiscardLayout.PATTERN_SEEDS.forEach { seed ->
                val pattern = ScatteredDiscardLayout.pattern(seed, bounds)
                assertTrue(pattern.slots.none { ScatteredDiscardLayout.touchesCentreSquare(it, CENTRE_BLOCK_REACH, MahjongTileSize.BASE) }, "Seed $seed reaches the centre block")
                assertTrue(pattern.slots.take(pattern.offPanelCount).none { ScatteredDiscardLayout.touchesCentreSquare(it, PANEL_REACH, MahjongTileSize.BASE) }, "Seed $seed counts a spot on the panel as free")

                val requests = fullRound(Random(SEED), mostRiverTiles)
                val placed = ScatteredDiscardLayout.assign(pattern, seed, requests, MahjongTileSize.BASE)
                val river = requests.filterNot { it.isTaken }.map { placed.getValue(it.tileId) }
                val (offPanel, onPanel) = river.withIndex().partition { !ScatteredDiscardLayout.touchesCentreSquare(it.value, bounds.panelReach, MahjongTileSize.BASE) }
                assertEquals(minOf(pattern.offPanelCount, river.size), offPanel.size, "Seed $seed covers the panel while other spots are free")
                assertTrue(onPanel.all { it.index >= pattern.offPanelCount }, "Seed $seed covers the panel too early")
            }
        }
    }

    /**
     * 牌牆離桌心越來越近時，每一張位置表都有位置，直到連範圍的角落都放不下一張牌。避開中央方塊就排不出位置時才放進去，
     * 位置仍都在範圍內、互不重疊。
     */
    @Test
    fun `patterns use the centre block only when nothing else is left`() {
        val size = MahjongTileSize.BASE
        val patterns = (0..INSET_STEPS).flatMap { step ->
            val profile = TableTileLayoutProfile(wallInset = FIRST_INSET + step * INSET_STEP, discardArea = TableDiscardArea.SCATTERED)
            val bounds = MahjongTileTableLayout.scatterBounds(profile, null)
            val patterns = ScatteredDiscardLayout.PATTERN_SEEDS.map { ScatteredDiscardLayout.pattern(it, bounds) }
            val hasRoom = hypot(bounds.reach - size.width, bounds.reach - size.height) > bounds.centerClearance + TOLERANCE_DISTANCE
            if (hasRoom) assertTrue(patterns.all { it.slots.isNotEmpty() }, "Inset ${profile.wallInset} has an empty pattern")
            patterns.forEach { pattern ->
                val inCentre = pattern.slots.any { ScatteredDiscardLayout.touchesCentreSquare(it, bounds.centerBlockReach, size) }
                assertTrue(pattern.usesCentreBlock || !inCentre, "Inset ${profile.wallInset} reaches the centre block")
                pattern.slots.forEachIndexed { index, first ->
                    assertTrue(ScatteredDiscardLayout.fits(first, bounds), "$first leaves the river")
                    pattern.slots.drop(index + 1).forEach { second -> assertFalse(ScatteredDiscardLayout.overlaps(first, second, size)) }
                }
            }
            patterns
        }
        assertTrue(patterns.any { it.usesCentreBlock && it.slots.isNotEmpty() })
        assertTrue(patterns.any { !it.usesCentreBlock })
        assertTrue(patterns.any { it.slots.isEmpty() })
    }

    /** 位置用完後往上疊：每張牌都貼在桌面或正下方同一個位置的牌上，同一層不重疊，被鳴走的牌不佔層數。 */
    @Test
    fun `discards beyond the pattern stack without floating`() {
        val size = MahjongTileSize.BASE
        val seed = ScatteredDiscardLayout.PATTERN_SEEDS.first()
        val pattern = ScatteredDiscardLayout.pattern(seed, reach())
        val requests = fullRound(Random(SEED), pattern.slots.size * STACKED_LAYERS)
        assertTrue(requests.any { it.isTaken })
        val placed = ScatteredDiscardLayout.assign(pattern, seed, requests, size)
        val river = requests.filterNot { it.isTaken }.map { placed.getValue(it.tileId) }

        river.chunked(pattern.slots.size).forEachIndexed { layer, tiles ->
            tiles.forEach { assertEquals(layer * (size.depth + size.padding), it.y, TOLERANCE, "$it floats or sinks on layer $layer") }
            assertEquals(pattern.slots.toSet(), tiles.map { it.copy(y = 0.0) }.toSet(), "Layer $layer does not use every spot once")
        }
    }

    /** 舊牌譜保存的種子不在目前挑選的位置表中，仍能排出位置表並放好整局的牌。 */
    @Test
    fun `a seed saved by an earlier version still arranges a full round`() {
        EARLIER_SEEDS.forEach { seed ->
            val pattern = ScatteredDiscardLayout.pattern(seed, reach())
            val requests = fullRound(Random(SEED))
            val placed = ScatteredDiscardLayout.assign(pattern, seed, requests, MahjongTileSize.BASE)
            val river = requests.filterNot { it.isTaken }.map { placed.getValue(it.tileId) }
            assertEquals(requests.size, placed.size)
            river.groupBy { it.y }.values.forEach { layer ->
                layer.forEachIndexed { index, first -> layer.drop(index + 1).forEach { second -> assertFalse(ScatteredDiscardLayout.overlaps(first, second, MahjongTileSize.BASE)) } }
            }
        }
    }

    /** 打出更多牌或鳴走剛打出的牌，都不會讓先打出的牌移動。 */
    @Test
    fun `discards keep their place as the round goes on`() {
        val pattern = ScatteredDiscardLayout.pattern(ScatteredDiscardLayout.PATTERN_SEEDS.first(), reach())
        val requests = fullRound(Random(SEED))
        val all = ScatteredDiscardLayout.assign(pattern, ScatteredDiscardLayout.PATTERN_SEEDS.first(), requests, MahjongTileSize.BASE)

        (1 until requests.size).forEach { count ->
            val prefix = ScatteredDiscardLayout.assign(pattern, ScatteredDiscardLayout.PATTERN_SEEDS.first(), requests.take(count), MahjongTileSize.BASE)
            requests.take(count - 1).forEach { request -> assertEquals(all.getValue(request.tileId), prefix.getValue(request.tileId)) }
        }
    }

    /** 牌桌上被鳴走的牌只離開，其他牌的位置不變。 */
    @Test
    fun `taking a discard leaves the other discards where they are`() {
        val tiles = List(3) { FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, it + 1)) }
        val pile = tiles.fold(FakeDiscardPile()) { acc, tile -> acc.discardTile(tile) }
        val tableId = Uuid.random()
        fun arrange(discardPile: FakeDiscardPile) = TableTileArrangement.arrange(
            input = TableTileArrangementInput(
                controllerX = 0,
                controllerY = 64,
                controllerZ = 0,
                tableFacing = MahjongTableFacing.NORTH,
                seatLayout = MahjongTableSeatLayout.forPlayerCount(2),
                table = FakeTableStateFactory.create(
                    id = tableId,
                    players = listOf(FakeMahjongPlayerFactory.create(Wind.EAST, discardPile = discardPile), FakeMahjongPlayerFactory.create(Wind.SOUTH)),
                ).toArrangementState(),
                tileLayout = taiwanTileLayout(),
                handPoseStates = emptyList(),
                wallProjection = null,
                wallClearance = null,
                faceUpWallTileIds = emptySet(),
            ),
        )
        val before = arrange(pile)
        val after = arrange(pile.takeLast())

        assertEquals(before.getValue(tiles[0].id).placement, after.getValue(tiles[0].id).placement)
        assertEquals(before.getValue(tiles[1].id).placement, after.getValue(tiles[1].id).placement)
        assertTrue(tiles[2].id !in after)
    }

    /**
     * 模擬一局：四家輪流打牌，偶爾有人鳴走剛打出的牌（被鳴走的牌不留在牌河），牌河上的牌數達到 [riverTiles]。
     *
     * @param random 模擬用的隨機序列。
     * @param riverTiles 最後留在牌河上的牌數。
     * @return 依打出先後排列的牌。
     */
    private fun fullRound(random: Random, riverTiles: Int = MOST_RIVER_TILES): List<ScatterRequest> {
        val towards = listOf(0.0 to 1.0, 1.0 to 0.0, 0.0 to -1.0, -1.0 to 0.0)
        val requests = mutableListOf<ScatterRequest>()
        var seat = 0
        while (requests.count { !it.isTaken } < riverTiles) {
            val (x, z) = towards[seat]
            val taken = random.nextInt(CLAIM_ONE_IN) == 0
            requests += ScatterRequest(Uuid.fromLongs(random.nextLong(), random.nextLong()), x, z, taken)
            seat = (seat + if (taken) 2 else 1) % towards.size
        }
        return requests
    }

    /** @return 有花牌的台麻四面完整牌牆每張牌的範圍，以南側座位的方向（也就是桌子座標）表示。 */
    private fun wallFootprints(): List<SeatWallFootprint> {
        val clearance = MahjongTileTableLayout.wallClearance(FULL_WALL_SIDE_LAYOUT, taiwanTileLayout(), fullWallSideStacks(TAIWAN_WALL_STACKS), fullWallPlacements(TAIWAN_WALL_STACKS))
        return MahjongTileTableLayout.seatWallClearance(clearance, MahjongTableSide.SOUTH).footprints
    }

    /** @return 有花牌的台麻牌桌的牌河範圍外緣。 */
    private fun reach(): ScatterBounds = MahjongTileTableLayout.scatterBounds(taiwanTileLayout(), TAIWAN_WALL_STACKS)

    /** @return 內建台麻登記的桌面牌位配置。 */
    private fun taiwanTileLayout(): TableTileLayoutProfile = TableTileLayoutProfileRegistryImpl().apply {
        BundledMinecraftTestExtensions.all.forEach { it.registerTableTileLayoutProfiles(this) }
    }.profileFor(TaiwanRuleModuleIds.TAIWAN)

    private companion object {
        /** 檢查牌牆靠近桌心時的第一個內縮距離。 */
        const val FIRST_INSET: Double = 0.5

        /** 相鄰兩個檢查的內縮距離相差多少。 */
        const val INSET_STEP: Double = 0.01

        /** 檢查的內縮距離最多幾格。 */
        const val INSET_STEPS: Int = 15

        /** 角落剛好放得下一張牌時容許的誤差。 */
        const val TOLERANCE_DISTANCE: Double = 1.0e-5

        /** 台麻有花牌時每面牌牆的墩數。 */
        const val TAIWAN_WALL_STACKS: Int = 18

        /**
         * 有花牌與沒有花牌的台麻牌桌，以及牌河上同時可能存在的最多牌數：活牌張數（總張數減王牌 16 張與發出的 65 張）加莊家第一打。
         * 被鳴走的牌離開牌河，鳴牌的人那一輪沒有摸牌，所以牌河上的牌不會超過這個數。
         */
        val TAIWAN_TABLES: List<Pair<Int, Int>> = listOf(18 to 144 - 16 - 65 + 1, 17 to 136 - 16 - 65 + 1)

        /** 模擬一局時牌河上的牌數，取有花牌時的最多牌數。 */
        const val MOST_RIVER_TILES: Int = 144 - 16 - 65 + 1

        /** 桌面局況中央方塊從桌心到每一邊的距離。 */
        const val CENTRE_BLOCK_REACH: Double = MahjongTileTableLayout.TABLE_CENTER_BLOCK_SIZE / 2.0

        /** 整個桌面局況從桌心到每一邊的距離。 */
        const val PANEL_REACH: Double = MahjongTileTableLayout.TABLE_CENTER_RESERVED_SIZE / 2.0

        /** 檢查疊放時的層數。 */
        const val STACKED_LAYERS: Int = 4

        /** 模組 0.4.0 使用、可能存在舊牌譜中的位置表種子。 */
        val EARLIER_SEEDS: List<Int> = listOf(12, 20, 29, 58, 136, 164, 291, 296)

        /** 高度比較的容許誤差。 */
        const val TOLERANCE: Double = 1.0e-9

        /** 模擬時每幾張牌有一張被鳴走。 */
        const val CLAIM_ONE_IN: Int = 6

        /** 一局初期必定落在打牌者那一側的牌數。 */
        const val EARLY_DISCARDS: Int = 12

        /** 隨機種子。 */
        const val SEED: Int = 7

        /** 檢查的桌子數。 */
        const val TABLES: Int = 20

        /** 每張桌子檢查的局數。 */
        const val ROUNDS: Int = 16

        /** 四分之一圈的個數。 */
        const val QUADRANTS: Int = 4

        /** 四分之一圈的角度。 */
        const val QUARTER_TURN_DEGREES: Float = 90.0f
    }
}
