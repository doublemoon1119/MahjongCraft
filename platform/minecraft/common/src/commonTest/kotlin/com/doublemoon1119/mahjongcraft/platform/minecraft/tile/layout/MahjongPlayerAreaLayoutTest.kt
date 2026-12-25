package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout

import com.doublemoon1119.mahjongcraft.logic.base.MeldType
import com.doublemoon1119.mahjongcraft.logic.base.RelativeDirection
import com.doublemoon1119.mahjongcraft.logic.base.platform.PublicHandOrder
import com.doublemoon1119.mahjongcraft.logic.table.TilePose
import com.doublemoon1119.mahjongcraft.logic.table.TilePoseState
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallPosition
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallSideArrangement
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallSideReference
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableFacing
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableSeatLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableSide
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.MahjongTileSize
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableDiscardArea
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableTileLayoutProfile
import com.doublemoon1119.mahjongcraft.platform.minecraft.extension.BundledMinecraftTestExtensions
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.MahjongTileWallPlacement
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.wall.fullWallClearance
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleModuleIds
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlin.uuid.Uuid
/** 以牌區的最終位置驗證牌與牌、牌與桌角物件之間不會重疊。 */
class MahjongPlayerAreaLayoutTest {
    /** 完整平放手牌沿用玩家順序，未攤牌的共享布局維持公開順序。 */
    @Test
    fun `fully face up hand keeps player order while concealed hand uses public order`() {
        val ids = List(13) { Uuid.random() }
        val standing = MahjongPlayerAreaLayout.compute(inputForPose(ids, handIsLaidDown = false))
        val laidDown = MahjongPlayerAreaLayout.compute(inputForPose(ids, handIsLaidDown = true))

        assertTrue(standing.standing.all { it.footprint == MahjongTileFootprint.STANDING })
        assertTrue(laidDown.standing.all { it.footprint == MahjongTileFootprint.LYING })
        assertEquals(PublicHandOrder.arrange(ids), standing.standing.map { it.tileId })
        assertEquals(ids, laidDown.standing.map { it.tileId })
    }

    /** 立牌順序可以公開時，直立的牌也照傳入順序排列，位置與公開順序共用同一組格位。 */
    @Test
    fun `public standing order keeps the supplied order for upright tiles`() {
        val ids = List(13) { Uuid.random() }
        val hidden = MahjongPlayerAreaLayout.compute(inputForPose(ids, handIsLaidDown = false))
        val public = MahjongPlayerAreaLayout.compute(inputForPose(ids, handIsLaidDown = false).copy(standingOrderPublic = true))

        assertTrue(public.standing.all { it.footprint == MahjongTileFootprint.STANDING })
        assertEquals(ids, public.standing.map { it.tileId })
        assertEquals(hidden.standing.map { it.placement }, public.standing.map { it.placement })
    }

    /** 立牌順序可以公開時，還沒理過的牌仍依補進的順序接在最右邊，其他立牌照傳入順序排列。 */
    @Test
    fun `public standing order still keeps unsorted tiles at the right end`() {
        val ids = List(13) { Uuid.random() }
        val unsorted = listOf(ids[7], ids[2], ids[4])

        val layout = MahjongPlayerAreaLayout.compute(
            input = inputForPose(ids, handIsLaidDown = false).copy(standingOrderPublic = true, unsortedTileIds = unsorted),
        )

        assertEquals(ids - unsorted.toSet() + unsorted, layout.standing.map { it.tileId })
    }

    /** 已攤牌的立牌遵循傳入牌序，關閉排序時不自作主張重排。摸牌位不加入立牌列。 */
    @Test
    fun `face up hand respects both supplied sorted and manual orders`() {
        val ids = listOf(
            Uuid.parse("00000000-0000-0000-0000-000000000003"),
            Uuid.parse("00000000-0000-0000-0000-000000000001"),
            Uuid.parse("00000000-0000-0000-0000-000000000002"),
        )
        val drawn = Uuid.random()
        listOf(ids, ids.reversed()).forEach { order ->
            val input = inputForPose(order, handIsLaidDown = true).copy(drawnTileId = drawn)
            val result = MahjongPlayerAreaLayout.compute(input)
            assertEquals(order, result.standing.map { it.tileId })
            assertTrue(result.standing.none { it.tileId == drawn })
        }
    }

    /** 同一手牌可同時有平放與直立牌，不將一張牌的姿態套用整手。 */
    @Test
    fun `mixed hand poses apply only to the selected physical tiles`() {
        val ids = List(4) { Uuid.random() }
        val input = inputForPose(ids, handIsLaidDown = false).copy(
            tilePoseStates = listOf(TilePoseState(ids.first(), TilePose.FACE_UP)),
        )
        val layout = MahjongPlayerAreaLayout.compute(input)
        assertEquals(PublicHandOrder.arrange(ids), layout.standing.map { it.tileId })
        assertEquals(MahjongTileFootprint.LYING, layout.standing.single { it.tileId == ids.first() }.footprint)
        assertTrue(layout.standing.filterNot { it.tileId == ids.first() }.all { it.footprint == MahjongTileFootprint.STANDING })
    }

    /** 各種人數、座位、桌子朝向、副露組合、移出張數與摸牌位下，牌區內的牌都不互相重疊。 */
    @Test
    fun `player area tiles never overlap each other`() {
        forEachLayout { input, layout ->
            val footprints = footprints(input, layout)
            footprints.forEachIndexed { index, first ->
                footprints.drop(index + 1).forEach { second ->
                    if (first.overlaps(second)) fail("${first.label} overlaps ${second.label} in $input")
                }
            }
        }
    }

    /** 手牌讓開桌角區時，連同一律預留的摸牌位剛好讓到保留的縫隙，不會讓得太少或太多。不需要讓開時維持置中。 */
    @Test
    fun `yielding hand keeps exactly the corner gap`() {
        forEachLayout { input, layout ->
            val handRight = MahjongTileTableLayout.handRowEdges(MahjongTileSize.BASE, input.standingTileIds.size, hasDrawnTile = true).right - layout.handShift
            val cornerTiles = layout.melds.flatten() + layout.setAside
            val cornerReach = cornerTiles.maxOfOrNull { tile -> requireNotNull(tile.alongOffsetFromCorner) + tile.halfAlong() } ?: 0.0
            val gap = MahjongTileTableLayout.MELD_AREA_CORNER_OFFSET - cornerReach - handRight
            if (layout.handShift > 0.0) {
                assertTrue(
                    actual = gap >= MahjongTileTableLayout.handCornerGap(MahjongTileSize.BASE) - EPSILON &&
                        gap <= MahjongTileTableLayout.handCornerGap(MahjongTileSize.BASE) + 2 * MahjongTileSize.BASE.padding + EPSILON,
                    message = "hand leaves $gap before the corner area in $input",
                )
            } else {
                assertEquals(0.0, layout.handShift, EPSILON)
                assertTrue(gap >= MahjongTileTableLayout.handCornerGap(MahjongTileSize.BASE) - EPSILON || cornerReach == 0.0, "centred hand reaches the corner area in $input")
            }
        }
    }

    /** 標準配置下，日麻的實體牌牆不會碰到手牌與桌角副露，有沒有牌牆算出的擺法完全相同。 */
    @Test
    fun `standard walls never move the riichi player area`() {
        forEachLayout { input, layout ->
            listOf(17, 18).forEach { stacks ->
                assertEquals(layout, MahjongPlayerAreaLayout.compute(input.copy(wallClearance = fullWallClearance(input.tileLayout, stacks))), "walls of $stacks stacks moved $input")
            }
        }
    }

    /**
     * 台麻的副露放在牌牆與手牌之間：各種副露、花牌張數、摸牌位與手牌是否推倒下，牌區內的牌彼此不重疊，也不碰到任何一面牌牆。
     * 副露那一列放不下的牌移到手牌那一列的右手邊，手牌往左讓。
     */
    @Test
    fun `taiwan player areas never overlap each other or the walls`() {
        val tileLayout = taiwanTileLayout()
        val seatLayout = MahjongTableSeatLayout.forPlayerCount(4)
        var overflowSeen = false
        MahjongTableFacing.entries.forEach { tableFacing ->
            val walls = wallFootprints(tableFacing, tileLayout)
            (0 until 4).forEach { seatIndex ->
                TAIWAN_MELD_PATTERNS.forEach { pattern ->
                    (0..pattern.size).forEach { meldCount ->
                        (0..TAIWAN_FLOWER_COUNT).forEach { flowerCount ->
                            listOf(false, true).forEach { hasDrawnTile ->
                                listOf(false, true).forEach { handIsLaidDown ->
                                    val ids = List(TAIWAN_HAND_SIZE - meldCount * MELD_HAND_TILES) { Uuid.random() }
                                    val drawn = Uuid.random().takeIf { hasDrawnTile }
                                    val input = MahjongPlayerAreaLayoutInput(
                                        controllerX = 0,
                                        controllerY = 0,
                                        controllerZ = 0,
                                        tableFacing = tableFacing,
                                        seatLayout = seatLayout,
                                        seatIndex = seatIndex,
                                        tileLayout = tileLayout,
                                        wallClearance = fullWallClearance(tileLayout, TAIWAN_WALL_STACKS),
                                        standingTileIds = ids,
                                        drawnTileId = drawn,
                                        melds = pattern.take(meldCount).map { it.create() },
                                        setAsideTileIds = List(flowerCount) { Uuid.random() },
                                        otherSeatTiles = MahjongSeatAreaObstacles.EMPTY,
                                        tilePoseStates = if (handIsLaidDown) (ids + listOfNotNull(drawn)).map { TilePoseState(it, TilePose.FACE_UP) } else emptyList(),
                                    )
                                    val layout = MahjongPlayerAreaLayout.compute(input)
                                    val footprints = footprints(input, layout)
                                    footprints.forEachIndexed { index, first ->
                                        footprints.drop(index + 1).forEach { second ->
                                            if (first.overlaps(second)) fail("${first.label} overlaps ${second.label} in $input")
                                        }
                                        walls.forEach { (label, wall) -> if (first.overlapsWall(wall)) fail("${first.label} overlaps $label in $input") }
                                    }
                                    // 副露與花牌分散在不同的列或疊高，代表有牌離開了牌牆與手牌之間的那一列。
                                    val seatYaw = MahjongTileTableLayout.seatYaw(tableFacing, seatLayout, seatIndex) * PI / HALF_TURN_DEGREES
                                    val rows = (layout.melds.flatten() + layout.setAside).map { tile ->
                                        val towardSeat = -(tile.placement.x - TABLE_CENTRE) * sin(seatYaw) + (tile.placement.z - TABLE_CENTRE) * cos(seatYaw)
                                        (towardSeat / ROW_RESOLUTION).roundToInt() to (tile.placement.y / ROW_RESOLUTION).roundToInt()
                                    }.toSet()
                                    if (rows.size > 1) overflowSeen = true
                                }
                            }
                        }
                    }
                }
            }
        }
        assertTrue(overflowSeen, "Expected the extreme combinations to move some melds next to the hand")
    }

    /**
     * 放得下的副露與花牌整列對齊立牌的中心，摸牌不移動副露，先宣告的在右邊。以台麻配置去掉斜擺檢查：台麻斜擺的牌牆左端
     * 靠近玩家，這一列會往右收，見 [taiwan melds slide right when the tilted wall blocks the centre]。
     */
    @Test
    fun `taiwan meld row is centred on the hand`() {
        val pon = MeldSpec(MeldType.Pon, RelativeDirection.Left, 3).create()
        val chi = MeldSpec(MeldType.Chi, RelativeDirection.Left, 3).create()
        listOf(false, true).forEach { hasDrawnTile ->
            val input = MahjongPlayerAreaLayoutInput(
                controllerX = 0,
                controllerY = 0,
                controllerZ = 0,
                tableFacing = MahjongTableFacing.NORTH,
                seatLayout = MahjongTableSeatLayout.forPlayerCount(4),
                seatIndex = 0,
                tileLayout = straightTaiwanTileLayout(),
                wallClearance = fullWallClearance(straightTaiwanTileLayout(), TAIWAN_WALL_STACKS),
                standingTileIds = List(10) { Uuid.random() },
                drawnTileId = Uuid.random().takeIf { hasDrawnTile },
                melds = listOf(pon, chi),
                setAsideTileIds = List(2) { Uuid.random() },
                otherSeatTiles = MahjongSeatAreaObstacles.EMPTY,
            )
            val layout = MahjongPlayerAreaLayout.compute(input)
            val rowXs = (layout.melds.flatten() + layout.setAside).map { MahjongTileTableLayout.MELD_AREA_CORNER_OFFSET - requireNotNull(it.alongOffsetFromCorner) }
            val rowCentre = (rowXs.min() + rowXs.max()) / 2.0
            val handEdges = MahjongTileTableLayout.handRowEdges(MahjongTileSize.BASE, input.standingTileIds.size, false)
            val standingCentre = (handEdges.left + handEdges.right) / 2.0 - MahjongPlayerAreaLayout.compute(input.copy(drawnTileId = null)).handShift

            assertEquals(standingCentre, rowCentre, EPSILON)
            assertEquals(layout.melds, MahjongPlayerAreaLayout.compute(input.copy(drawnTileId = null)).melds, "Drawing a tile must not move the melds")
            val ponXs = layout.melds[0].map { MahjongTileTableLayout.MELD_AREA_CORNER_OFFSET - requireNotNull(it.alongOffsetFromCorner) }
            val chiXs = layout.melds[1].map { MahjongTileTableLayout.MELD_AREA_CORNER_OFFSET - requireNotNull(it.alongOffsetFromCorner) }
            assertTrue(ponXs.min() > chiXs.max(), "Expected the first meld on the right")
        }
    }

    /** 台麻斜擺的牌牆左端靠近玩家，擋住牌牆與手牌之間那一列的左半邊，放得下的副露與花牌整列往右收，不再對齊立牌的中心。 */
    @Test
    fun `taiwan melds slide right when the tilted wall blocks the centre`() {
        fun rowCentre(tileLayout: TableTileLayoutProfile): Double {
            val input = MahjongPlayerAreaLayoutInput(
                controllerX = 0,
                controllerY = 0,
                controllerZ = 0,
                tableFacing = MahjongTableFacing.NORTH,
                seatLayout = MahjongTableSeatLayout.forPlayerCount(4),
                seatIndex = 0,
                tileLayout = tileLayout,
                wallClearance = fullWallClearance(tileLayout, TAIWAN_WALL_STACKS),
                standingTileIds = List(10) { Uuid.random() },
                drawnTileId = null,
                melds = listOf(MeldSpec(MeldType.Pon, RelativeDirection.Left, 3).create(), MeldSpec(MeldType.Chi, RelativeDirection.Left, 3).create()),
                setAsideTileIds = List(2) { Uuid.random() },
                otherSeatTiles = MahjongSeatAreaObstacles.EMPTY,
            )
            val layout = MahjongPlayerAreaLayout.compute(input)
            val rowXs = (layout.melds.flatten() + layout.setAside).map { MahjongTileTableLayout.MELD_AREA_CORNER_OFFSET - requireNotNull(it.alongOffsetFromCorner) }
            return (rowXs.min() + rowXs.max()) / 2.0
        }

        assertTrue(rowCentre(taiwanTileLayout()) > rowCentre(straightTaiwanTileLayout()) + EPSILON)
    }

    /** 斜擺的牌牆伸進桌角時，桌角副露從桌角往手牌方向讓開，四組槓都不碰到任何一面牌牆。 */
    @Test
    fun `corner melds step aside from a tilted wall`() {
        val tileLayout = TableTileLayoutProfile(wallYaw = TILTED_CORNER_YAW)
        val walls = wallFootprints(MahjongTableFacing.NORTH, tileLayout)
        val kans = TAIWAN_MELD_PATTERNS.first().take(CORNER_KAN_COUNT)
        (0 until 4).forEach { seatIndex ->
            val input = MahjongPlayerAreaLayoutInput(
                controllerX = 0,
                controllerY = 0,
                controllerZ = 0,
                tableFacing = MahjongTableFacing.NORTH,
                seatLayout = MahjongTableSeatLayout.forPlayerCount(4),
                seatIndex = seatIndex,
                tileLayout = tileLayout,
                wallClearance = fullWallClearance(tileLayout, TAIWAN_WALL_STACKS),
                standingTileIds = List(INITIAL_HAND_SIZE - CORNER_KAN_COUNT * MELD_HAND_TILES) { Uuid.random() },
                drawnTileId = null,
                melds = kans.map { it.create() },
                setAsideTileIds = emptyList(),
                otherSeatTiles = MahjongSeatAreaObstacles.EMPTY,
            )
            val layout = MahjongPlayerAreaLayout.compute(input)
            footprints(input, layout).forEach { tile ->
                walls.forEach { (label, wall) -> if (tile.overlapsWall(wall)) fail("${tile.label} overlaps $label at seat $seatIndex") }
            }
            val withoutWall = MahjongPlayerAreaLayout.compute(input.copy(wallClearance = null))
            assertTrue(layout.melds != withoutWall.melds, "Expected the tilted wall to move the corner melds at seat $seatIndex")
        }
    }

    /** 牌河散放時，桌角放不下的副露與移出的牌不排到伸進牌河的第二列，改疊在自己的牌上面。 */
    @Test
    fun `corner rows keep out of a scattered river`() {
        val tileLayout = TableTileLayoutProfile(wallYaw = TILTED_CORNER_YAW, discardArea = TableDiscardArea.SCATTERED)
        val bounds = MahjongTileTableLayout.scatterBounds(tileLayout, null)
        val river = SeatWallFootprint(x = TABLE_CENTRE, z = TABLE_CENTRE, halfWidth = bounds.reach, halfDepth = bounds.reach, cos = bounds.cos, sin = bounds.sin)
        val kans = TAIWAN_MELD_PATTERNS.first()
        (0 until 4).forEach { seatIndex ->
            val input = MahjongPlayerAreaLayoutInput(
                controllerX = 0,
                controllerY = 0,
                controllerZ = 0,
                tableFacing = MahjongTableFacing.NORTH,
                seatLayout = MahjongTableSeatLayout.forPlayerCount(4),
                seatIndex = seatIndex,
                tileLayout = tileLayout,
                wallClearance = null,
                standingTileIds = List(TAIWAN_HAND_SIZE - kans.size * MELD_HAND_TILES) { Uuid.random() },
                drawnTileId = null,
                melds = kans.map { it.create() },
                setAsideTileIds = List(TAIWAN_FLOWER_COUNT) { Uuid.random() },
                otherSeatTiles = MahjongSeatAreaObstacles.EMPTY,
            )
            val layout = MahjongPlayerAreaLayout.compute(input)
            val areaTiles = (layout.melds.flatten() + layout.setAside).map { it.tileId.toString() }.toSet()
            footprints(input, layout).filter { it.label in areaTiles }.forEach { tile ->
                if (tile.overlapsWall(river)) fail("${tile.label} reaches the scattered river at seat $seatIndex")
            }
        }
    }

    /** 摸牌位一律預留：日麻各種桌角副露與台麻的牌區，摸牌前後立牌、副露與移出的牌都不移動。 */
    @Test
    fun `drawing a tile moves nothing in the player area`() {
        forEachLayout { input, layout ->
            val withoutDrawn = MahjongPlayerAreaLayout.compute(input.copy(drawnTileId = null))
            assertEquals(withoutDrawn.handShift, layout.handShift, EPSILON, "Drawing moved the hand in $input")
            assertEquals(withoutDrawn.standing, layout.standing)
            assertEquals(withoutDrawn.melds, layout.melds)
            assertEquals(withoutDrawn.setAside, layout.setAside)
        }
        TAIWAN_MELD_PATTERNS.forEach { pattern ->
            (0..pattern.size).forEach { meldCount ->
                (0..TAIWAN_FLOWER_COUNT).forEach { flowerCount ->
                    val input = MahjongPlayerAreaLayoutInput(
                        controllerX = 0,
                        controllerY = 0,
                        controllerZ = 0,
                        tableFacing = MahjongTableFacing.NORTH,
                        seatLayout = MahjongTableSeatLayout.forPlayerCount(4),
                        seatIndex = 0,
                        tileLayout = taiwanTileLayout(),
                        wallClearance = fullWallClearance(taiwanTileLayout(), TAIWAN_WALL_STACKS),
                        standingTileIds = List(TAIWAN_HAND_SIZE - meldCount * MELD_HAND_TILES) { Uuid.random() },
                        drawnTileId = Uuid.random(),
                        melds = pattern.take(meldCount).map { it.create() },
                        setAsideTileIds = List(flowerCount) { Uuid.random() },
                        otherSeatTiles = MahjongSeatAreaObstacles.EMPTY,
                    )
                    val drawn = MahjongPlayerAreaLayout.compute(input)
                    val withoutDrawn = MahjongPlayerAreaLayout.compute(input.copy(drawnTileId = null))

                    assertEquals(withoutDrawn.handShift, drawn.handShift, EPSILON, "Drawing moved the hand in $input")
                    assertEquals(withoutDrawn.melds, drawn.melds)
                    assertEquals(withoutDrawn.setAside, drawn.setAside)
                }
            }
        }
    }

    /** 疊在橫放牌旁的加槓牌與那張橫放牌前後緊貼，中間只隔固定的小間距。 */
    @Test
    fun `added kan tile sits right beside the sideways tile`() {
        val addedKan = MeldSpec(MeldType.AddedKan, RelativeDirection.Right, 4).create()
        val input = MahjongPlayerAreaLayoutInput(
            controllerX = 0,
            controllerY = 0,
            controllerZ = 0,
            tableFacing = MahjongTableFacing.NORTH,
            seatLayout = MahjongTableSeatLayout.forPlayerCount(4),
            seatIndex = 0,
            tileLayout = TableTileLayoutProfile.STANDARD,
            wallClearance = null,
            standingTileIds = List(10) { Uuid.random() },
            drawnTileId = null,
            melds = listOf(addedKan),
            setAsideTileIds = emptyList(),
            otherSeatTiles = MahjongSeatAreaObstacles.EMPTY,
        )
        val meld = MahjongPlayerAreaLayout.compute(input).melds.single().associateBy { it.tileId }
        val claimed = meld.getValue(requireNotNull(addedKan.calledTileId)).placement
        val added = meld.getValue(addedKan.tileIds.last()).placement

        val distance = hypot(added.x - claimed.x, added.z - claimed.z)
        assertEquals(MahjongTileSize.BASE.width + MahjongTileSize.BASE.padding, distance, EPSILON)
    }

    /** 台麻的副露全部直立，加槓四張排成一列。 */
    @Test
    fun `taiwan melds stand upright and an added kan lies in one row`() {
        val addedKan = MeldSpec(MeldType.AddedKan, RelativeDirection.Right, 4).create()
        val input = MahjongPlayerAreaLayoutInput(
            controllerX = 0,
            controllerY = 0,
            controllerZ = 0,
            tableFacing = MahjongTableFacing.NORTH,
            seatLayout = MahjongTableSeatLayout.forPlayerCount(4),
            seatIndex = 0,
            tileLayout = taiwanTileLayout(),
            wallClearance = fullWallClearance(taiwanTileLayout(), TAIWAN_WALL_STACKS),
            standingTileIds = List(13) { Uuid.random() },
            drawnTileId = null,
            melds = listOf(addedKan),
            setAsideTileIds = emptyList(),
            otherSeatTiles = MahjongSeatAreaObstacles.EMPTY,
        )
        val meld = MahjongPlayerAreaLayout.compute(input).melds.single()

        assertTrue(meld.all { it.footprint == MahjongTileFootprint.LYING })
        assertEquals(addedKan.tileIds, meld.map { it.tileId })
        val offsets = meld.map { requireNotNull(it.alongOffsetFromCorner) }
        assertTrue(offsets.zipWithNext().all { (left, right) -> left > right }, "Expected the four tiles from left to right in saved order: $offsets")
    }

    /**
     * 四面完整牌牆每張牌的佔用範圍。
     *
     * @param tableFacing 桌子朝向。
     * @param tileLayout 桌面牌位配置。
     * @return 每張牌牆牌的範圍。
     */
    private fun wallFootprints(tableFacing: MahjongTableFacing, tileLayout: TableTileLayoutProfile): List<Pair<String, SeatWallFootprint>> {
        val sideLayout = MahjongTileWallSideLayout.resolve(
            arrangement = TileWallSideArrangement(reference = TileWallSideReference.TABLE, quarterTurns = listOf(0, 3, 2, 1)),
            dealerSide = MahjongTableSide.SOUTH,
        )
        fun place(side: Int, stack: Int) = MahjongTileTableLayout.wallPlacement(
            controllerX = 0,
            controllerY = 0,
            controllerZ = 0,
            tableFacing = tableFacing,
            sideLayout = sideLayout,
            tileLayout = tileLayout,
            sideStacks = TileWallSideStacks.uniform(sideCount = 4, stacksPerSide = TAIWAN_WALL_STACKS),
            position = TileWallPosition(side = side, stack = stack, layer = 0),
        )
        // 斜擺的牌牆以實際轉過的長方形表示，世界座標直接當成局部座標使用。
        return (0 until 4).flatMap { side ->
            (0 until TAIWAN_WALL_STACKS).map { stack ->
                val tile = place(side, stack)
                "wall $side/$stack" to seatFootprintOf(
                    x = tile.x,
                    z = tile.z,
                    relativeYawRadians = tile.yaw * PI / HALF_TURN_DEGREES,
                    width = MahjongTileSize.BASE.width,
                    depth = MahjongTileSize.BASE.height,
                )
            }
        }
    }

    /** @return 內建台麻的桌面牌位配置去掉牌牆斜擺。 */
    private fun straightTaiwanTileLayout(): TableTileLayoutProfile = taiwanTileLayout().copy(wallYaw = 0.0)

    /** @return 內建台麻登記的桌面牌位配置。 */
    private fun taiwanTileLayout(): TableTileLayoutProfile = TableTileLayoutProfileRegistryImpl().apply {
        BundledMinecraftTestExtensions.all.forEach { it.registerTableTileLayoutProfiles(this) }
    }.profileFor(TaiwanRuleModuleIds.TAIWAN)

    /**
     * 逐一產生測試用的牌區並計算位置。
     *
     * @param check 對每個牌區執行的檢查。
     */
    private fun forEachLayout(check: (MahjongPlayerAreaLayoutInput, MahjongPlayerAreaLayoutResult) -> Unit) {
        PLAYER_COUNTS.forEach { playerCount ->
            val seatLayout = MahjongTableSeatLayout.forPlayerCount(playerCount)
            (0 until playerCount).forEach { seatIndex ->
                MahjongTableFacing.entries.forEach { tableFacing ->
                    MELD_PATTERNS.forEach { pattern ->
                        (0..pattern.size).forEach { meldCount ->
                            (0..MAX_SET_ASIDE_TILES).forEach { setAsideCount ->
                                listOf(false, true).forEach { handIsLaidDown ->
                                    listOf(false, true).forEach { hasDrawnTile ->
                                        val ids = List(INITIAL_HAND_SIZE - meldCount * MELD_HAND_TILES) { Uuid.random() }
                                        val drawn = Uuid.random().takeIf { hasDrawnTile }
                                        val input = MahjongPlayerAreaLayoutInput(
                                            controllerX = 0,
                                            controllerY = 0,
                                            controllerZ = 0,
                                            tableFacing = tableFacing,
                                            seatLayout = seatLayout,
                                            seatIndex = seatIndex,
                                            tileLayout = TableTileLayoutProfile.STANDARD,
                                            wallClearance = null,
                                            standingTileIds = ids,
                                            drawnTileId = drawn,
                                            melds = pattern.take(meldCount).map { it.create() },
                                            setAsideTileIds = List(setAsideCount) { Uuid.random() },
                                            otherSeatTiles = MahjongSeatAreaObstacles.EMPTY,
                                            tilePoseStates = if (handIsLaidDown) (ids + listOfNotNull(drawn)).map { TilePoseState(it, TilePose.FACE_UP) } else emptyList(),
                                        )
                                        check(input, MahjongPlayerAreaLayout.compute(input))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    /** 建立姿態測試使用的最小牌區輸入。 */
    private fun inputForPose(ids: List<Uuid>, handIsLaidDown: Boolean): MahjongPlayerAreaLayoutInput = MahjongPlayerAreaLayoutInput(
        controllerX = 0,
        controllerY = 0,
        controllerZ = 0,
        tableFacing = MahjongTableFacing.NORTH,
        seatLayout = MahjongTableSeatLayout.forPlayerCount(4),
        seatIndex = 0,
        tileLayout = TableTileLayoutProfile.STANDARD,
        wallClearance = null,
        standingTileIds = ids,
        drawnTileId = null,
        melds = emptyList(),
        setAsideTileIds = emptyList(),
        otherSeatTiles = MahjongSeatAreaObstacles.EMPTY,
        tilePoseStates = if (handIsLaidDown) ids.map { TilePoseState(it, TilePose.FACE_UP) } else emptyList(),
    )

    /**
     * 算出牌區每張牌在桌面上佔用的範圍。
     *
     * @param input 牌區的輸入。
     * @param layout 牌區的最終位置。
     * @return 每張牌的佔用範圍。
     */
    private fun footprints(input: MahjongPlayerAreaLayoutInput, layout: MahjongPlayerAreaLayoutResult): List<Footprint> {
        val alongIsX = rowRunsAlongX(input)
        val tiles = layout.standing + layout.melds.flatten() + layout.setAside
        val tileFootprints = tiles.map { tile -> Footprint.of(tile.tileId.toString(), tile.placement, tile.halfAlong(), tile.halfAcross(), alongIsX, tile.height()) }
        val drawnFootprint = layout.drawnSlot.takeIf { (input.drawnTileId != null) }?.let { slot ->
            Footprint.of(
                label = "drawn slot",
                center = slot,
                halfAlong = MahjongTileSize.BASE.width / 2.0,
                halfAcross = if (input.tilePoseStates.any { it.tileId == input.drawnTileId && it.pose == TilePose.FACE_UP }) MahjongTileSize.BASE.height / 2.0 else MahjongTileSize.BASE.depth / 2.0,
                alongIsX = alongIsX,
                height = MahjongTileSize.BASE.height,
            )
        }
        return tileFootprints + listOfNotNull(drawnFootprint)
    }

    /**
     * 判斷這個座位的手牌沿世界 X 軸還是 Z 軸排列。
     *
     * @param input 牌區的輸入。
     * @return 沿世界 X 軸排列時為 true。
     */
    private fun rowRunsAlongX(input: MahjongPlayerAreaLayoutInput): Boolean {
        val (first, second) = (0..1).map { tileIndex ->
            MahjongTileTableLayout.handPlacement(
                controllerX = input.controllerX,
                controllerY = input.controllerY,
                controllerZ = input.controllerZ,
                tableFacing = input.tableFacing,
                seatLayout = input.seatLayout,
                tileLayout = TableTileLayoutProfile.STANDARD,
                seatIndex = input.seatIndex,
                handSize = 2,
                tileIndex = tileIndex,
            )
        }
        return abs(first.x - second.x) > abs(first.z - second.z)
    }

    /** @return 這張牌沿排列方向的半寬。 */
    private fun MahjongAreaTilePlacement.halfAlong(): Double = when (footprint) {
        MahjongTileFootprint.STANDING, MahjongTileFootprint.LYING -> MahjongTileSize.BASE.width / 2.0
        MahjongTileFootprint.LYING_SIDEWAYS -> MahjongTileSize.BASE.height / 2.0
    }

    /** @return 這張牌從底部量起的高度。 */
    private fun MahjongAreaTilePlacement.height(): Double = when (footprint) {
        MahjongTileFootprint.STANDING -> MahjongTileSize.BASE.height
        MahjongTileFootprint.LYING, MahjongTileFootprint.LYING_SIDEWAYS -> MahjongTileSize.BASE.depth
    }

    /** @return 這張牌垂直於排列方向的半寬。 */
    private fun MahjongAreaTilePlacement.halfAcross(): Double = when (footprint) {
        MahjongTileFootprint.STANDING -> MahjongTileSize.BASE.depth / 2.0
        MahjongTileFootprint.LYING -> MahjongTileSize.BASE.height / 2.0
        MahjongTileFootprint.LYING_SIDEWAYS -> MahjongTileSize.BASE.width / 2.0
    }

    /**
     * 桌面上的一塊立體範圍。
     *
     * @property label 失敗訊息使用的名稱。
     * @property minX 世界 X 最小值。
     * @property maxX 世界 X 最大值。
     * @property minY 世界 Y 最小值。
     * @property maxY 世界 Y 最大值。
     * @property minZ 世界 Z 最小值。
     * @property maxZ 世界 Z 最大值。
     */
    private data class Footprint(
        val label: String,
        val minX: Double,
        val maxX: Double,
        val minY: Double,
        val maxY: Double,
        val minZ: Double,
        val maxZ: Double,
    ) {
        /**
         * @param wall 牌牆的一張牌，可以斜放。牌牆只有兩層高，牌區的牌不會疊到牌牆上方，所以只比較水平範圍。
         * @return 水平範圍是否重疊。只碰到邊不算重疊。
         */
        fun overlapsWall(wall: SeatWallFootprint): Boolean = wall.overlapsAxisAligned(
            centerX = (minX + maxX) / 2.0,
            centerZ = (minZ + maxZ) / 2.0,
            halfX = (maxX - minX) / 2.0 - EPSILON,
            halfZ = (maxZ - minZ) / 2.0 - EPSILON,
        )

        /** @return 兩塊範圍是否重疊超過容許誤差。只碰到邊不算重疊，疊在上面的牌也不算。 */
        fun overlaps(other: Footprint): Boolean = minX < other.maxX - EPSILON &&
            other.minX < maxX - EPSILON &&
            minY < other.maxY - EPSILON &&
            other.minY < maxY - EPSILON &&
            minZ < other.maxZ - EPSILON &&
            other.minZ < maxZ - EPSILON

        companion object {
            /**
             * 依中心點與沿排列方向、垂直方向的半寬建立範圍。
             *
             * @param label 失敗訊息使用的名稱。
             * @param center 中心點。
             * @param halfAlong 沿排列方向的半寬。
             * @param halfAcross 垂直於排列方向的半寬。
             * @param alongIsX 排列方向是否為世界 X 軸。
             * @param height 從底部量起的高度。
             * @return 範圍。
             */
            fun of(
                label: String,
                center: MahjongTileWallPlacement,
                halfAlong: Double,
                halfAcross: Double,
                alongIsX: Boolean,
                height: Double,
            ): Footprint {
                val halfX = if (alongIsX) halfAlong else halfAcross
                val halfZ = if (alongIsX) halfAcross else halfAlong
                return Footprint(label, center.x - halfX, center.x + halfX, center.y, center.y + height, center.z - halfZ, center.z + halfZ)
            }
        }
    }

    /**
     * 測試用的一種副露。
     *
     * @property type 副露種類。
     * @property direction 鳴取來源方向。
     * @property tileCount 牌張數。
     */
    private data class MeldSpec(val type: MeldType, val direction: RelativeDirection, val tileCount: Int) {
        /** @return 依規格建立的副露。暗槓兩端蓋牌，其餘以第三張為鳴取的牌。 */
        fun create(): MahjongMeldTileGroup {
            val tiles = List(tileCount) { Uuid.random() }
            return MahjongMeldTileGroup(
                type = type,
                tileIds = tiles,
                calledTileId = tiles[2].takeIf { direction != RelativeDirection.Self },
                sourceDirection = direction,
                allTilesFaceDown = false,
                faceDownTileIds = if (type == MeldType.ClosedKan) setOf(tiles.first(), tiles.last()) else emptySet(),
            )
        }
    }

    private companion object {
        /** 兩塊範圍重疊的容許誤差。 */
        const val EPSILON: Double = 1e-6

        /** 桌心相對控制方塊座標的位移。 */
        const val TABLE_CENTRE: Double = 0.5

        /** 判斷兩張牌是否在同一列時取的精度。 */
        const val ROW_RESOLUTION: Double = 1e-4

        /** 半圈的角度。 */
        const val HALF_TURN_DEGREES: Double = 180.0

        /** 測試的人數。 */
        val PLAYER_COUNTS: List<Int> = listOf(3, 4)

        /** 起始手牌張數。 */
        const val INITIAL_HAND_SIZE: Int = 13

        /** 每組副露從手牌拿走的張數，槓的第四張由補牌補回。 */
        const val MELD_HAND_TILES: Int = 3

        /** 測試的最多移出張數。 */
        const val MAX_SET_ASIDE_TILES: Int = 4

        /** 台麻起始手牌張數。 */
        const val TAIWAN_HAND_SIZE: Int = 16

        /** 台麻最多的花牌張數。 */
        const val TAIWAN_FLOWER_COUNT: Int = 8

        /** 台麻有花牌時每面牌牆的墩數。 */
        const val TAIWAN_WALL_STACKS: Int = 18

        /** 讓牌牆一端伸進桌角的斜擺角度，6/256 圈。 */
        const val TILTED_CORNER_YAW: Double = 8.4375

        /** 桌角副露測試的槓數。 */
        const val CORNER_KAN_COUNT: Int = 4

        /** 台麻測試的副露順序，最多五組。第一種全是槓。 */
        val TAIWAN_MELD_PATTERNS: List<List<MeldSpec>> = listOf(
            List(5) { index -> if (index % 2 == 0) MeldSpec(MeldType.AddedKan, RelativeDirection.Right, 4) else MeldSpec(MeldType.OpenKan, RelativeDirection.Across, 4) },
            listOf(
                MeldSpec(MeldType.Chi, RelativeDirection.Left, 3),
                MeldSpec(MeldType.Pon, RelativeDirection.Across, 3),
                MeldSpec(MeldType.ClosedKan, RelativeDirection.Self, 4),
                MeldSpec(MeldType.Pon, RelativeDirection.Right, 3),
                MeldSpec(MeldType.AddedKan, RelativeDirection.Left, 4),
            ),
        )

        /** 測試的副露順序。每種順序依序取前幾組。 */
        val MELD_PATTERNS: List<List<MeldSpec>> = listOf(
            listOf(
                MeldSpec(MeldType.Pon, RelativeDirection.Left, 3),
                MeldSpec(MeldType.AddedKan, RelativeDirection.Right, 4),
                MeldSpec(MeldType.ClosedKan, RelativeDirection.Self, 4),
                MeldSpec(MeldType.OpenKan, RelativeDirection.Across, 4),
            ),
            listOf(
                MeldSpec(MeldType.Chi, RelativeDirection.Left, 3),
                MeldSpec(MeldType.Pon, RelativeDirection.Across, 3),
                MeldSpec(MeldType.Pon, RelativeDirection.Right, 3),
                MeldSpec(MeldType.AddedKan, RelativeDirection.Left, 4),
            ),
        )
    }
}
