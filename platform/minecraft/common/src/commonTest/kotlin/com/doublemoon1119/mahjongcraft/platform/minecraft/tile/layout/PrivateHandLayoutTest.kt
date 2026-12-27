package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout

import com.doublemoon1119.mahjongcraft.logic.base.MeldType
import com.doublemoon1119.mahjongcraft.logic.base.RelativeDirection
import com.doublemoon1119.mahjongcraft.logic.base.platform.PublicHandOrder
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableFacing
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableSeatLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.MahjongTileSize
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableTileLayoutProfile
import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.DiceAnimationVector
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.motion.MahjongTileMotionTimings
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.motion.TileDisplayMotion
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.motion.TileMotionAnimationSpec
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.MahjongTileWallPlacement
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.TileDisplayTransform
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.TileLean
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.uuid.Uuid
/** 驗證私人手牌布局的理牌、動畫銜接與共享牌張交接。 */
class PrivateHandLayoutTest {
    /** 第一張固定測試牌的識別碼。 */
    private val firstId = Uuid.parse("00000000-0000-0000-0000-000000000001")

    /** 第二張固定測試牌的識別碼。 */
    private val secondId = Uuid.parse("00000000-0000-0000-0000-000000000002")

    /** 第三張固定測試牌的識別碼。 */
    private val thirdId = Uuid.parse("00000000-0000-0000-0000-000000000003")

    /** 逐張平放要求即刻交回該牌，即使原生姿態封包尚未抵達也不暫留私人牌位。 */
    @Test
    fun `individual release immediately yields one tile while other upright tiles stay private`() {
        val layout = PrivateHandLayout(MahjongTileSize.BASE)
        val inputs = transforms(firstId to transform(0.0), secondId to transform(1.0))
        val order = listOf(firstId, secondId)
        val initial = layout.update(
            time = 0.0,
            standingOrder = order,
            drawnId = null,
            inputs = inputs,
            releaseHand = false,
        )
        assertTrue(initial.keys.containsAll(order))
        val released = layout.update(
            time = 1.0,
            standingOrder = order,
            drawnId = null,
            inputs = inputs,
            releaseHand = false,
            releaseTileIds = setOf(firstId),
        )
        assertFalse(firstId in released)
        assertTrue(secondId in released)
        val delayed = layout.update(
            time = 2.0,
            standingOrder = order,
            drawnId = null,
            inputs = inputs - firstId,
            releaseHand = false,
            releaseTileIds = setOf(firstId),
        )
        assertFalse(firstId in delayed)
        assertTrue(secondId in delayed)
    }

    /** 共享呈現原地把手牌蓋下（例如流局沒聽的手牌）時，牌在本人看到的格位原地翻面，不跳回共享呈現的格位。 */
    @Test
    fun `tiles turning face down in place stay in their private slots`() {
        val layout = PrivateHandLayout(MahjongTileSize.BASE)
        // 共享呈現的順序與本人排列相反。
        val standing = transforms(firstId to transform(1.0), secondId to transform(0.0))
        val order = listOf(firstId, secondId)
        val arranged = layout.update(time = 0.0, standingOrder = order, drawnId = null, inputs = standing, releaseHand = false)
        val concealed = transforms(
            firstId to transform(1.0).copy(poseDegrees = faceDownDegrees),
            secondId to transform(0.0).copy(poseDegrees = faceDownDegrees),
        )
        layout.update(time = 1.0, standingOrder = order, drawnId = null, inputs = concealed, releaseHand = false)
        val settled = layout.update(time = 40.0, standingOrder = order, drawnId = null, inputs = concealed, releaseHand = false)

        order.forEach { id ->
            assertEquals(arranged.getValue(id).position, settled.getValue(id).position, "Tile $id turns where it stood.")
            assertEquals(faceDownDegrees, settled.getValue(id).poseDegrees)
        }
    }

    /** 要攤開的手牌剛好不必排序、只翻成正面時，牌邊翻邊移到共享呈現的格位並交回，蓋回去後本人與其他人看到同一份順序。 */
    @Test
    fun `tiles laid open without being sorted move to their shared slots`() {
        val layout = PrivateHandLayout(MahjongTileSize.BASE)
        val order = listOf(firstId, secondId)
        // 共享呈現的順序與本人排列相反。
        val standing = transforms(firstId to transform(1.0), secondId to transform(0.0))
        val arranged = layout.update(time = 0.0, standingOrder = order, drawnId = null, inputs = standing, releaseHand = false, releaseOnMoveIds = order.toSet())
        val laidOpen = standing.mapValues { (_, input) -> input.copy(target = input.target.copy(poseDegrees = -faceDownDegrees)) }

        val turning = layout.update(time = 1.0, standingOrder = order, drawnId = null, inputs = laidOpen, releaseHand = false, releaseOnMoveIds = order.toSet())
        val settled = layout.update(time = 40.0, standingOrder = order, drawnId = null, inputs = laidOpen, releaseHand = false, releaseOnMoveIds = order.toSet())

        order.forEach { id -> assertEquals(arranged.getValue(id).position, turning.getValue(id).position, "Tile $id starts from where it stood.") }
        assertTrue(settled.isEmpty(), "The shared layout shows the tiles once they lie open.")
        val concealed = standing.mapValues { (_, input) -> input.copy(target = input.target.copy(poseDegrees = faceDownDegrees)) }
        assertTrue(layout.update(time = 41.0, standingOrder = order, drawnId = null, inputs = concealed, releaseHand = false, releaseOnMoveIds = order.toSet()).isEmpty())
    }

    /** 攤牌時交回的手牌放倒後又立起，即使仍在換位置就交回的名單上，也重新依本人排列顯示。 */
    @Test
    fun `tiles that stand up again after being laid open return to the private order`() {
        val layout = PrivateHandLayout(MahjongTileSize.BASE)
        val order = listOf(firstId, secondId)
        fun update(time: Double, inputs: Map<Uuid, TileDisplayInput>) = layout.update(time = time, standingOrder = order, drawnId = null, inputs = inputs, releaseHand = false, releaseOnMoveIds = order.toSet())
        // 本人把識別碼的順序反過來排時，共享呈現攤牌前會換位置。
        val sorted = transforms(firstId to transform(1.0), secondId to transform(0.0))
        update(time = 0.0, inputs = transforms(firstId to transform(0.0), secondId to transform(1.0)))
        assertTrue(update(time = 1.0, inputs = sorted).isEmpty(), "Sorted tiles are released.")
        update(time = 10.0, inputs = sorted.mapValues { (_, input) -> input.copy(target = input.target.copy(poseDegrees = -faceDownDegrees)) })

        update(time = 20.0, inputs = sorted)
        val settled = update(time = 60.0, inputs = sorted)

        assertEquals(order.toSet(), settled.keys)
        assertTrue(settled.getValue(firstId).position.x < settled.getValue(secondId).position.x, "The hand is back in the private order.")
    }

    /** 換位置就交回的牌在共享呈現排序之前維持本人排列，共享位置一換就交回並從此不再接管。沒換位置的牌稍後一起交回，不會用本人格位壓在排好的牌上。 */
    @Test
    fun `tiles released on move stay arranged until the shared layout moves them`() {
        val layout = PrivateHandLayout(MahjongTileSize.BASE)
        val order = listOf(firstId, secondId)
        val standing = transforms(firstId to transform(1.0), secondId to transform(0.0))
        layout.update(time = 0.0, standingOrder = order, drawnId = null, inputs = standing, releaseHand = false)
        val waiting = layout.update(
            time = 1.0,
            standingOrder = order,
            drawnId = null,
            inputs = standing,
            releaseHand = false,
            releaseOnMoveIds = order.toSet(),
        )
        assertTrue(waiting.keys.containsAll(order))

        val sorted = transforms(firstId to transform(0.0), secondId to transform(0.0))
        val moved = layout.update(
            time = 2.0,
            standingOrder = order,
            drawnId = null,
            inputs = sorted,
            releaseHand = false,
            releaseOnMoveIds = order.toSet(),
        )
        assertFalse(firstId in moved)
        assertTrue(secondId in moved)

        // 交回的牌仍然直立、仍在本人排列裡，之後的幀也不再接管，不會滑回本人格位。
        val later = layout.update(
            time = 3.0,
            standingOrder = order,
            drawnId = null,
            inputs = sorted,
            releaseHand = false,
            releaseOnMoveIds = order.toSet(),
        )
        assertFalse(firstId in later)
        assertTrue(secondId in later)

        val settled = layout.update(
            time = 5.0,
            standingOrder = order,
            drawnId = null,
            inputs = sorted,
            releaseHand = false,
            releaseOnMoveIds = order.toSet(),
        )
        assertTrue(settled.isEmpty())
    }

    /** 靜止牌張依私人牌序占用固定格位，並保留獨立摸牌位。 */
    @Test
    fun `static hand uses sorted private slots and drawn slot`() {
        val layout = PrivateHandLayout(MahjongTileSize.BASE)
        val inputs = transforms(
            firstId to transform(0.0),
            secondId to transform(1.0),
            thirdId to transform(2.0),
        )

        val frame = layout.update(
            time = 0.0,
            standingOrder = listOf(secondId, firstId),
            drawnId = thirdId,
            inputs = inputs,
            releaseHand = false,
        )

        assertEquals(transform(0.0), frame.getValue(secondId))
        assertEquals(transform(1.0), frame.getValue(firstId))
        assertEquals(transform(2.0), frame.getValue(thirdId))
    }

    /** 縮小的牌以縮小的牌距排列，與共享牌區的格位一致。 */
    @Test
    fun `scaled hand uses the scaled tile step`() {
        val size = MahjongTileSize.BASE.scaled(SCALE)
        val layout = PrivateHandLayout(size)
        val inputs = transforms(
            firstId to transform(0.0, size),
            secondId to transform(1.0, size),
            thirdId to transform(2.0, size),
        )

        val frame = layout.update(
            time = 0.0,
            standingOrder = listOf(secondId, firstId),
            drawnId = thirdId,
            inputs = inputs,
            releaseHand = false,
        )

        assertEquals(transform(0.0, size), frame.getValue(secondId))
        assertEquals(transform(1.0, size), frame.getValue(firstId))
        assertEquals(transform(2.0, size), frame.getValue(thirdId))
    }

    /** 理牌過渡完成後會抵達新的格位終點。 */
    @Test
    fun `reorder reaches the new endpoint`() {
        val layout = PrivateHandLayout(MahjongTileSize.BASE)
        val inputs = transforms(firstId to transform(0.0), secondId to transform(1.0))

        layout.update(
            time = 0.0,
            standingOrder = listOf(firstId, secondId),
            drawnId = null,
            inputs = inputs,
            releaseHand = false,
        )
        layout.update(
            time = 0.0,
            standingOrder = listOf(secondId, firstId),
            drawnId = null,
            inputs = inputs,
            releaseHand = false,
        )
        val endpoint = layout.update(
            time = MahjongTileMotionTimings.ROW_ARC_DURATION_TICKS.toDouble(),
            standingOrder = listOf(secondId, firstId),
            drawnId = null,
            inputs = inputs,
            releaseHand = false,
        )

        assertEquals(transform(1.0), endpoint.getValue(firstId))
        assertEquals(transform(0.0), endpoint.getValue(secondId))
    }

    /**
     * 打出立牌中的牌：離開時那一格先空著，其餘牌與摸牌位不動，打出的牌跟著共享動畫離開。讓位時其餘牌補位，摸到的牌以弧線
     * 插入並往前進方向傾斜。
     */
    @Test
    fun `discarding leaves a gap until the hand makes room for the drawn tile`() {
        val layout = PrivateHandLayout(MahjongTileSize.BASE)
        val drawnId = Uuid.parse("00000000-0000-0000-0000-000000000004")
        val before = transforms(firstId to transform(-1.0), secondId to transform(0.0), thirdId to transform(1.0), drawnId to transform(2.5))
        val held = layout.update(time = 0.0, standingOrder = listOf(firstId, secondId, thirdId), drawnId = drawnId, inputs = before, releaseHand = false)
        val discarded = input(transform(8.0).copy(poseDegrees = 90.0f), flight(startedAt = 1L))
        val departing = transforms(firstId to transform(-1.0), thirdId to transform(1.0), drawnId to transform(2.5)) + (secondId to discarded)

        layout.update(time = 1.0, standingOrder = listOf(firstId, null, thirdId), drawnId = drawnId, inputs = departing, releaseHand = false)
        val gap = layout.update(time = 3.0, standingOrder = listOf(firstId, null, thirdId), drawnId = drawnId, inputs = departing, releaseHand = false)

        assertEquals(held.getValue(firstId), gap.getValue(firstId))
        assertEquals(held.getValue(thirdId), gap.getValue(thirdId))
        assertEquals(held.getValue(drawnId), gap.getValue(drawnId))
        assertEquals(discarded.sample(3.0), gap.getValue(secondId), "The discarded tile follows its shared departure.")
        val madeRoom = transforms(firstId to transform(-1.0), thirdId to transform(0.0), drawnId to transform(1.0)) + (secondId to discarded)
        val order = listOf(firstId, drawnId, thirdId)
        layout.update(time = 5.0, standingOrder = order, drawnId = null, inputs = madeRoom, releaseHand = false)
        val inserting = layout.update(time = 8.0, standingOrder = order, drawnId = null, inputs = madeRoom, releaseHand = false)

        assertTrue(inserting.getValue(drawnId).position.y > 0.0, "The drawn tile is carried over the hand.")
        assertTrue(inserting.getValue(drawnId).lean.degrees != 0.0f, "The drawn tile leans toward its slot.")
        assertEquals(held.getValue(firstId), inserting.getValue(firstId))
    }

    /**
     * 共享位置比本人排列先到：摸到的牌在共享擺放中已經換到立牌裡的格位，本人排列仍把它當成摸牌。它留在摸牌位，
     * 等本人排列換過來後一樣以弧線插入，不會先直接滑到格位。
     */
    @Test
    fun `drawn tile still arcs in when the shared positions arrive before the private order`() {
        val layout = PrivateHandLayout(MahjongTileSize.BASE)
        val drawnId = Uuid.parse("00000000-0000-0000-0000-000000000004")
        val before = transforms(firstId to transform(-1.0), secondId to transform(0.0), thirdId to transform(1.0), drawnId to transform(2.5))
        val held = layout.update(time = 0.0, standingOrder = listOf(firstId, secondId, thirdId), drawnId = drawnId, inputs = before, releaseHand = false)
        val discarded = input(transform(8.0).copy(poseDegrees = 90.0f), flight(startedAt = 1L))
        val departing = transforms(firstId to transform(-1.0), thirdId to transform(1.0), drawnId to transform(2.5)) + (secondId to discarded)
        layout.update(time = 1.0, standingOrder = listOf(firstId, null, thirdId), drawnId = drawnId, inputs = departing, releaseHand = false)
        val madeRoom = transforms(firstId to transform(-1.0), thirdId to transform(1.0), drawnId to transform(0.0)) + (secondId to discarded)

        val early = layout.update(time = 4.0, standingOrder = listOf(firstId, null, thirdId), drawnId = drawnId, inputs = madeRoom, releaseHand = false)
        val stillEarly = layout.update(time = 4.5, standingOrder = listOf(firstId, null, thirdId), drawnId = drawnId, inputs = madeRoom, releaseHand = false)

        assertEquals(held.getValue(drawnId), early.getValue(drawnId), "The drawn tile waits in the drawn slot.")
        assertEquals(held.getValue(drawnId), stillEarly.getValue(drawnId), "The drawn tile waits in the drawn slot.")
        val order = listOf(firstId, drawnId, thirdId)
        layout.update(time = 5.0, standingOrder = order, drawnId = null, inputs = madeRoom, releaseHand = false)
        val inserting = layout.update(time = 8.0, standingOrder = order, drawnId = null, inputs = madeRoom, releaseHand = false)

        assertTrue(inserting.getValue(drawnId).position.y > 0.0, "The drawn tile is carried over the hand.")
        assertTrue(inserting.getValue(drawnId).lean.degrees != 0.0f, "The drawn tile leans toward its slot.")
    }

    /**
     * 理過接在右邊的牌時，共享位置只差封包座標的量化誤差：牌排沿用原本的座標，越過其他牌的牌繼續以弧線移動，不會變成直接平移。
     */
    @Test
    fun `quantized shared positions do not restart a tile crossing the hand`() {
        val layout = PrivateHandLayout(MahjongTileSize.BASE)
        val inputs = transforms(firstId to transform(0.0), secondId to transform(1.0), thirdId to transform(2.0))
        layout.update(
            time = 0.0,
            standingOrder = listOf(firstId, secondId, thirdId),
            drawnId = null,
            inputs = inputs,
            releaseHand = false,
            unsortedIds = listOf(thirdId),
        )
        val sorted = listOf(thirdId, firstId, secondId)
        layout.update(time = 1.0, standingOrder = sorted, drawnId = null, inputs = inputs, releaseHand = false)
        fun quantized(slot: Double) = transform(slot).let { it.copy(position = it.position.copy(x = it.position.x + 0.00003)) }
        val jittered = transforms(thirdId to quantized(0.0), firstId to quantized(1.0), secondId to quantized(2.0))

        layout.update(time = 1.5, standingOrder = sorted, drawnId = null, inputs = jittered, releaseHand = false)
        val crossing = layout.update(time = 4.0, standingOrder = sorted, drawnId = null, inputs = jittered, releaseHand = false)

        assertTrue(crossing.getValue(thirdId).position.y > 0.0, "The tile keeps crossing over the hand.")
        assertTrue(crossing.getValue(thirdId).lean.degrees != 0.0f, "The tile keeps leaning toward its slot.")
    }

    /**
     * 理牌時好幾張牌一起越過其他牌、彼此還要對調順序：移動格數少的先升起、飛得較低，格數多的晚升起、飛得較高。
     * 讓位的牌等它們都升起才平移，讓完後它們才落下，彼此不會碰撞。
     */
    @Test
    fun `tiles crossing the hand together fly in layers`() {
        val layout = PrivateHandLayout(MahjongTileSize.BASE)
        val fourthId = Uuid.parse("00000000-0000-0000-0000-000000000004")
        val fifthId = Uuid.parse("00000000-0000-0000-0000-000000000005")
        val inputs = transforms(
            firstId to transform(0.0),
            secondId to transform(1.0),
            thirdId to transform(2.0),
            fourthId to transform(3.0),
            fifthId to transform(4.0),
        )
        layout.update(
            time = 0.0,
            standingOrder = listOf(firstId, secondId, thirdId, fourthId, fifthId),
            drawnId = null,
            inputs = inputs,
            releaseHand = false,
            unsortedIds = listOf(fourthId, fifthId),
        )
        // 第五張移四格到最前面，第四張移一格；兩張彼此對調，其餘三張往右讓位。
        val sorted = listOf(fifthId, firstId, fourthId, secondId, thirdId)
        fun at(time: Double) = layout.update(time = 1.0 + time, standingOrder = sorted, drawnId = null, inputs = inputs, releaseHand = false)
        at(0.0)

        val lowerRising = at(MahjongTileMotionTimings.ROW_ARC_STAGGER_TICKS / 2.0)
        assertTrue(lowerRising.getValue(fourthId).position.y > 0.0, "The shorter move takes off first.")
        assertEquals(transform(4.0), lowerRising.getValue(fifthId), "The longer move waits before taking off.")
        val carryStart = MahjongTileMotionTimings.rowCrossingCarryStartTick(1).toDouble()
        val beforeCarry = at(carryStart - 0.5)
        assertEquals(transform(2.0), beforeCarry.getValue(thirdId), "The hand makes room only once the crossing tiles are up.")

        val lowerStart = MahjongTileMotionTimings.rowCrossingLowerStartTick(1).toDouble()
        val carrying = at((carryStart + lowerStart) / 2.0)
        assertTrue(carrying.getValue(fifthId).position.y > carrying.getValue(fourthId).position.y, "The longer move flies above the shorter one.")
        val lowering = at(lowerStart)
        assertEquals(transform(4.0).position.x, lowering.getValue(thirdId).position.x, 0.000001, "The hand has made room before the tiles come down.")

        val landed = at(MahjongTileMotionTimings.rowCrossingEndTick(1).toDouble())
        sorted.forEachIndexed { slot, id -> assertEquals(transform(slot.toDouble()), landed.getValue(id)) }
    }

    /** 這一步才從牌牆進來的牌先佔格位、不顯示在手牌。落下時才接管，飛進自己的格位。 */
    @Test
    fun `tile still in the wall reserves its slot until it lands`() {
        val layout = PrivateHandLayout(MahjongTileSize.BASE)
        val replacementId = Uuid.parse("00000000-0000-0000-0000-000000000000")
        // 共享的公開順序把識別碼最小的補牌排在最左邊，其餘三張已讓出那一格。
        val inWall = transforms(firstId to transform(-0.5), secondId to transform(0.5), thirdId to transform(1.5)) +
            (replacementId to input(transform(6.0).copy(poseDegrees = faceDownDegrees)))
        val order = listOf(firstId, replacementId, secondId, thirdId)

        val waiting = layout.update(time = 0.0, standingOrder = order, drawnId = null, inputs = inWall, releaseHand = false)

        assertEquals(listOf(-1.5, 0.5, 1.5).map { transform(it).position.x }, listOf(firstId, secondId, thirdId).map { waiting.getValue(it).position.x })
        assertFalse(replacementId in waiting)
        val landing = inWall + (replacementId to input(transform(-1.5), motion(transform(6.0), transform(-1.5))))
        layout.update(time = 1.0, standingOrder = order, drawnId = null, inputs = landing, releaseHand = false)
        val landed = layout.update(time = TileMotionAnimationSpec.DEFAULT_DURATION_TICKS + 1.0, standingOrder = order, drawnId = null, inputs = landing, releaseHand = false)

        assertEquals(transform(-0.5).position.x, landed.getValue(replacementId).position.x, 0.000001)
    }

    /** 直接補進立牌、還沒理過的牌在本人排列中接在最右邊，與其他人看到的位置相同。理牌時才越過其他牌插進本人順序。 */
    @Test
    fun `unsorted replacement stays at the right end until the hand is sorted`() {
        val layout = PrivateHandLayout(MahjongTileSize.BASE)
        // 識別碼排在最前面：理牌後的公開順序會把它放在最左邊，本人的順序也把它理到最前面。
        val replacementId = Uuid.parse("00000000-0000-0000-0000-000000000000")
        val waiting = transforms(firstId to transform(-1.5), secondId to transform(-0.5), thirdId to transform(0.5), replacementId to transform(1.5))
        val unsortedOrder = listOf(firstId, secondId, thirdId, replacementId)
        layout.update(time = 0.0, standingOrder = unsortedOrder, drawnId = null, inputs = waiting, releaseHand = false, unsortedIds = listOf(replacementId))
        val settled = layout.update(time = 30.0, standingOrder = unsortedOrder, drawnId = null, inputs = waiting, releaseHand = false, unsortedIds = listOf(replacementId))
        assertFalse(layout.isMoving(), "A hand standing in place is not moving.")

        assertEquals(transform(1.5).position.x, settled.getValue(replacementId).position.x, 0.000001, "The unsorted tile stays at the right end.")
        assertEquals(transform(-1.5).position.x, settled.getValue(firstId).position.x, 0.000001)
        val sortedOrder = listOf(replacementId, firstId, secondId, thirdId)
        val sorted = transforms(replacementId to transform(-1.5), firstId to transform(-0.5), secondId to transform(0.5), thirdId to transform(1.5))
        layout.update(time = 31.0, standingOrder = sortedOrder, drawnId = null, inputs = sorted, releaseHand = false)
        val inserting = layout.update(time = 35.0, standingOrder = sortedOrder, drawnId = null, inputs = sorted, releaseHand = false)

        assertTrue(inserting.getValue(replacementId).position.y > 0.0, "Sorting carries the tile over the hand.")
        assertEquals(0.0, inserting.getValue(firstId).position.y, "The rest of the hand slides without lifting.")
        assertTrue(layout.isMoving(), "Tiles on their way to new places are moving.")
        layout.update(time = 31.0 + SETTLED_AFTER_TICKS, standingOrder = sortedOrder, drawnId = null, inputs = sorted, releaseHand = false)
        assertFalse(layout.isMoving(), "Tiles that reached their new places are not moving.")
    }

    /**
     * 補進一張牌、共享擺放整排往右挪半格時，即使本機認定還沒理過的牌與共享擺放不同（逐張推算的中心對不上），
     * 本人整排的兩端仍與共享擺放一致，不沿用舊中心往左多伸出半格。
     */
    @Test
    fun `row follows the shared row ends when unsorted tiles differ from the shared layout`() {
        val layout = PrivateHandLayout(MahjongTileSize.BASE)
        val replacementId = Uuid.parse("00000000-0000-0000-0000-000000000000")
        layout.update(
            time = 0.0,
            standingOrder = listOf(firstId, secondId, thirdId),
            drawnId = null,
            inputs = transforms(firstId to transform(-1.0), secondId to transform(0.0), thirdId to transform(1.0)),
            releaseHand = false,
        )
        // 共享擺放已把補進的牌理到最左邊；本機仍認為它還沒理過，接在最右邊。
        val shifted = transforms(replacementId to transform(-1.0), firstId to transform(0.0), secondId to transform(1.0), thirdId to transform(2.0))
        val order = listOf(firstId, secondId, thirdId, replacementId)
        layout.update(time = 1.0, standingOrder = order, drawnId = null, inputs = shifted, releaseHand = false, unsortedIds = listOf(replacementId))
        val settled = layout.update(time = 30.0, standingOrder = order, drawnId = null, inputs = shifted, releaseHand = false, unsortedIds = listOf(replacementId))
        val shown = order.map { settled.getValue(it).position.x }

        assertEquals(transform(-1.0).position.x, shown.min(), 0.000001)
        assertEquals(transform(2.0).position.x, shown.max(), 0.000001)
    }

    /**
     * 原本的牌先換到加牌後的位置、本人排列下一刻才多一張牌時，本人整排的兩端仍與共享擺放一致。
     * 先換好的位置已記成上次的位置，不能因此判斷牌排沒動而沿用舊中心。
     */
    @Test
    fun `row adopts the new ends when a tile joins after the others already moved`() {
        val layout = PrivateHandLayout(MahjongTileSize.BASE)
        val replacementId = Uuid.parse("00000000-0000-0000-0000-000000000000")
        val order = listOf(firstId, secondId, thirdId)
        layout.update(
            time = 0.0,
            standingOrder = order,
            drawnId = null,
            inputs = transforms(firstId to transform(-1.0), secondId to transform(0.0), thirdId to transform(1.0)),
            releaseHand = false,
        )
        // 共享擺放先把原本三張換到加牌後的位置，左邊空出一格給補進的牌；本人排列還是三張。
        val moved = transforms(firstId to transform(0.0), secondId to transform(1.0), thirdId to transform(2.0))
        layout.update(time = 1.0, standingOrder = order, drawnId = null, inputs = moved, releaseHand = false)
        // 下一刻本人排列多了補進的牌，接在最右邊、還沒理過。
        val joined = order + replacementId
        val inputs = moved + transforms(replacementId to transform(-1.0))
        layout.update(time = 2.0, standingOrder = joined, drawnId = null, inputs = inputs, releaseHand = false, unsortedIds = listOf(replacementId))
        val settled = layout.update(time = 30.0, standingOrder = joined, drawnId = null, inputs = inputs, releaseHand = false, unsortedIds = listOf(replacementId))
        val shown = joined.map { settled.getValue(it).position.x }

        assertEquals(transform(-1.0).position.x, shown.min(), 0.000001)
        assertEquals(transform(2.0).position.x, shown.max(), 0.000001)
    }

    /** 手牌第一次出現在立牌（例如發完牌翻起）後再理牌時，不是插入：沒有任何牌被提起。 */
    @Test
    fun `first appearance of the hand is not treated as an insertion`() {
        val layout = PrivateHandLayout(MahjongTileSize.BASE)
        val inputs = transforms(firstId to transform(-1.0), secondId to transform(0.0), thirdId to transform(1.0))
        layout.update(time = 0.0, standingOrder = listOf(firstId, secondId, thirdId), drawnId = null, inputs = inputs, releaseHand = false)
        // 理牌後第三張移到最前面，其餘兩張維持前後順序。
        layout.update(time = 1.0, standingOrder = listOf(thirdId, firstId, secondId), drawnId = null, inputs = inputs, releaseHand = false)

        val middle = layout.update(time = 3.0, standingOrder = listOf(thirdId, firstId, secondId), drawnId = null, inputs = inputs, releaseHand = false)

        assertTrue(middle.values.all { it.position.y == 0.0 && it.lean == TileLean.NONE }, "No tile is lifted as if it were inserted.")
    }

    /** 立牌組成不變、只是重新排序（例如切換自動理牌）時，整副直接到位，不播放平移或插入。 */
    @Test
    fun `pure re-sort snaps the whole hand into place`() {
        val layout = PrivateHandLayout(MahjongTileSize.BASE)
        val inputs = transforms(firstId to transform(-1.0), secondId to transform(0.0), thirdId to transform(1.0))
        layout.update(time = 0.0, standingOrder = listOf(firstId, secondId, thirdId), drawnId = null, inputs = inputs, releaseHand = false)
        val settled = layout.update(time = 10.0, standingOrder = listOf(firstId, secondId, thirdId), drawnId = null, inputs = inputs, releaseHand = false)

        val sorted = layout.update(time = 11.0, standingOrder = listOf(thirdId, firstId, secondId), drawnId = null, inputs = inputs, releaseHand = false)

        assertEquals(settled.getValue(firstId).position.x, sorted.getValue(thirdId).position.x, 0.000001)
        assertEquals(settled.getValue(secondId).position.x, sorted.getValue(firstId).position.x, 0.000001)
        assertEquals(settled.getValue(thirdId).position.x, sorted.getValue(secondId).position.x, 0.000001)
        assertTrue(sorted.values.all { it.position.y == 0.0 && it.lean == TileLean.NONE })
    }

    /** 第一次接手時正在翻牌：位置直接是本人格位，只有姿態依共享的翻牌動畫轉動。 */
    @Test
    fun `flipping tiles are placed in the private order before they turn face up`() {
        val layout = PrivateHandLayout(MahjongTileSize.BASE)
        val flip = TileDisplayMotion(
            startedAt = 0L,
            spec = TileMotionAnimationSpec(durationTicks = 4, startPoseRotationDegrees = -90.0f, endPoseRotationDegrees = 0.0f),
            startOffset = DiceAnimationVector.ZERO,
            startYawOffset = 0.0f,
        )
        // 共享位置依公開順序；本人順序與公開順序相反。
        val (left, right) = PublicHandOrder.arrange(listOf(firstId, secondId))
        val inputs = displayInputs(left to input(transform(0.0), flip), right to input(transform(1.0), flip))

        val flipping = layout.update(time = 1.0, standingOrder = listOf(right, left), drawnId = null, inputs = inputs, releaseHand = false)

        assertTrue(flipping.getValue(right).position.x < flipping.getValue(left).position.x, "Tiles sit in the private order while flipping.")
        assertTrue(flipping.values.all { it.poseDegrees < 0.0f }, "The tiles are still turning up from face down.")
        val faceUp = layout.update(time = 4.0, standingOrder = listOf(right, left), drawnId = null, inputs = inputs, releaseHand = false)
        assertTrue(faceUp.values.all { it.poseDegrees == 0.0f })
    }

    /** 第一次接手時牌正從別處飛來、途中翻面（例如換牌收到的牌）：從飛行中的位置接著飛到本人格位，不直接出現在手牌裡。 */
    @Test
    fun `tiles flying in while they turn up keep flying to their private slots`() {
        val layout = PrivateHandLayout(MahjongTileSize.BASE)
        val flight = TileDisplayMotion(
            startedAt = 0L,
            spec = TileMotionAnimationSpec(durationTicks = 10, startPoseRotationDegrees = -90.0f, endPoseRotationDegrees = 0.0f, liftCarryLower = true),
            startOffset = DiceAnimationVector(x = 0.0, y = 0.0, z = -1.0),
            startYawOffset = 0.0f,
        )
        val inputs = displayInputs(firstId to input(transform(0.0)), secondId to input(transform(1.0), flight))

        val positions = (0..10).map { tick ->
            layout.update(time = tick.toDouble(), standingOrder = listOf(firstId, secondId), drawnId = null, inputs = inputs, releaseHand = false).getValue(secondId).position
        }

        assertEquals(transform(1.0).position.z - 1.0, positions.first().z, 0.000001, "The tile starts where the shared motion starts.")
        assertTrue(positions.zipWithNext().all { (earlier, later) -> later.z >= earlier.z && later.z - earlier.z < 0.5 }, "The tile never jumps.")
        assertEquals(transform(1.0).position, positions.last())
    }

    /** 立牌數量變少但原生資料尚未更新時，沿用原生舊中心，不自行壓縮牌列。 */
    @Test
    fun `shortened hand keeps the old native row positions`() {
        val layout = PrivateHandLayout(MahjongTileSize.BASE)
        val native = transforms(
            firstId to transform(-1.0),
            secondId to transform(0.0),
            thirdId to transform(1.0),
        )

        layout.update(
            time = 0.0,
            standingOrder = listOf(firstId, secondId, thirdId),
            drawnId = null,
            inputs = native,
            releaseHand = false,
        )
        val shortened = layout.update(
            time = 1.0,
            standingOrder = listOf(firstId, secondId),
            drawnId = null,
            inputs = native,
            releaseHand = false,
        )

        assertEquals(transform(-1.0), shortened.getValue(firstId))
        assertEquals(transform(0.0), shortened.getValue(secondId))
    }

    /** 尚未發出的蓋牌不應在取得立牌資料前被私人布局接管。 */
    @Test
    fun `face down native tile is not claimed before it is dealt`() {
        val layout = PrivateHandLayout(MahjongTileSize.BASE)
        val faceDown = transform(0.0).copy(poseDegrees = 180.0f)
        val frame = layout.update(
            time = 0.0,
            standingOrder = listOf(firstId, secondId),
            drawnId = null,
            inputs = displayInputs(firstId to input(faceDown), secondId to input(transform(1.0))),
            releaseHand = false,
        )

        assertFalse(frame.containsKey(firstId))
        assertEquals(transform(1.0), frame.getValue(secondId))
    }

    /** 摸牌轉為立牌後會納入新的立牌格位，而不是停留在獨立摸牌位。 */
    @Test
    fun `drawn tile joins the standing row when it becomes standing`() {
        val layout = PrivateHandLayout(MahjongTileSize.BASE)
        val native = transforms(firstId to transform(0.0), secondId to transform(1.0))

        layout.update(
            time = 0.0,
            standingOrder = listOf(firstId),
            drawnId = secondId,
            inputs = native,
            releaseHand = false,
        )
        val standing = layout.update(
            time = 1.0,
            standingOrder = listOf(firstId, secondId),
            drawnId = null,
            inputs = native,
            releaseHand = false,
        )

        assertEquals(transform(1.0), standing.getValue(secondId))
    }

    /** 摸到的牌併入手牌後仍在最右邊時貼著桌面平移，不會抬起來。 */
    @Test
    fun `a drawn tile that stays at the right end slides without lifting`() {
        val layout = PrivateHandLayout(MahjongTileSize.BASE)
        val drawn = Uuid.random()
        val inputs = transforms(firstId to transform(0.0), secondId to transform(1.0), drawn to transform(3.0))
        layout.update(time = 0.0, standingOrder = listOf(firstId, secondId), drawnId = drawn, inputs = inputs, releaseHand = false)

        val merged = transforms(firstId to transform(0.0), secondId to transform(1.0), drawn to transform(2.0))
        val heights = (0..40).map { quarter ->
            layout.update(
                time = 1.0 + quarter / 4.0,
                standingOrder = listOf(firstId, secondId, drawn),
                drawnId = null,
                inputs = merged,
                releaseHand = false,
            ).getValue(drawn).position.y
        }

        assertEquals(setOf(transform(0.0).position.y), heights.toSet())
    }

    /** 理牌尚未完成時收到新終點，會從目前位置重新銜接而非跳回舊起點。 */
    @Test
    fun `new target during reorder resumes from current position`() {
        val layout = PrivateHandLayout(MahjongTileSize.BASE)
        val initial = transforms(firstId to transform(0.0), secondId to transform(1.0))
        layout.update(
            time = 0.0,
            standingOrder = listOf(firstId, secondId),
            drawnId = null,
            inputs = initial,
            releaseHand = false,
        )
        layout.update(
            time = 0.0,
            standingOrder = listOf(secondId, firstId),
            drawnId = null,
            inputs = initial,
            releaseHand = false,
        )

        val changed = transforms(firstId to transform(10.0), secondId to transform(11.0))
        val resumed = layout.update(
            time = 2.0,
            standingOrder = listOf(secondId, firstId),
            drawnId = null,
            inputs = changed,
            releaseHand = false,
        )
        val endpoint = layout.update(
            time = 7.0,
            standingOrder = listOf(secondId, firstId),
            drawnId = null,
            inputs = changed,
            releaseHand = false,
        )

        assertTrue(resumed.getValue(firstId).position.x < transform(11.0).position.x)
        assertEquals(transform(11.0).position.x, endpoint.getValue(firstId).position.x, 0.000001)
    }

    /** 原生資料缺少一張牌時保留其他牌的格位，不將後面的牌壓縮。 */
    @Test
    fun `missing input does not compress remaining slots`() {
        val layout = PrivateHandLayout(MahjongTileSize.BASE)
        val frame = layout.update(
            time = 0.0,
            standingOrder = listOf(firstId, secondId, thirdId),
            drawnId = null,
            inputs = transforms(firstId to transform(0.0), thirdId to transform(2.0)),
            releaseHand = false,
        )

        assertFalse(frame.containsKey(secondId))
        assertEquals(transform(0.0), frame.getValue(firstId))
        assertEquals(transform(2.0), frame.getValue(thirdId))
    }

    /** 多張牌各自有原生動畫時，私人布局仍會同時追蹤，不會取消整副手牌。 */
    @Test
    fun `multiple native animations remain independently tracked`() {
        val layout = PrivateHandLayout(MahjongTileSize.BASE)
        val animated = displayInputs(
            firstId to input(transform(0.0), motion = motion(transform(-1.0), transform(0.0))),
            secondId to input(transform(1.0), motion = motion(transform(-1.0), transform(1.0))),
        )

        val frame = layout.update(
            time = 1.0,
            standingOrder = listOf(firstId, secondId),
            drawnId = null,
            inputs = animated,
            releaseHand = false,
        )

        assertEquals(setOf(firstId, secondId), frame.keys)
    }

    /** 和牌或完整攤牌時立即釋放私人布局，不從私人牌位滑到共享位置。 */
    @Test
    fun `release hand hands tiles back to shared layout`() {
        val layout = PrivateHandLayout(MahjongTileSize.BASE)
        val initial = transforms(firstId to transform(0.0))
        layout.update(
            time = 0.0,
            standingOrder = listOf(firstId),
            drawnId = null,
            inputs = initial,
            releaseHand = false,
        )

        val shared = transforms(firstId to transform(10.0))
        val duringHandoff = layout.update(
            time = 1.0,
            standingOrder = listOf(firstId),
            drawnId = null,
            inputs = shared,
            releaseHand = true,
        )
        val finished = layout.update(
            time = 5.0,
            standingOrder = listOf(firstId),
            drawnId = null,
            inputs = shared,
            releaseHand = true,
        )
        val released = layout.update(
            time = 6.0,
            standingOrder = listOf(firstId),
            drawnId = null,
            inputs = shared,
            releaseHand = true,
        )

        assertTrue(duringHandoff.isEmpty())
        assertTrue(finished.isEmpty())
        assertTrue(released.isEmpty())
    }

    /** 完整攤牌時不覆寫共享動畫，倒牌可直接沿用原生的位置與姿態。 */
    @Test
    fun `release hand does not override an active shared animation`() {
        val layout = PrivateHandLayout(MahjongTileSize.BASE)
        layout.update(
            time = 0.0,
            standingOrder = listOf(firstId),
            drawnId = null,
            inputs = transforms(firstId to transform(0.0)),
            releaseHand = false,
        )

        val shared = displayInputs(
            firstId to input(
                target = transform(10.0),
                motion = motion(transform(0.0), transform(10.0)),
            ),
        )
        val duringHandoff = layout.update(
            time = 1.0,
            standingOrder = listOf(firstId),
            drawnId = null,
            inputs = shared,
            releaseHand = true,
        )
        val moving = layout.update(
            time = 3.0,
            standingOrder = listOf(firstId),
            drawnId = null,
            inputs = shared,
            releaseHand = true,
        )
        val released = layout.update(
            time = 5.0,
            standingOrder = listOf(firstId),
            drawnId = null,
            inputs = shared,
            releaseHand = true,
        )

        assertTrue(duringHandoff.isEmpty())
        assertTrue(moving.isEmpty())
        assertTrue(released.isEmpty())
    }

    /** 原生資料短暫缺席時保留交接中的牌，超過寬限時間後才移除。 */
    @Test
    fun `missing input uses a short handoff grace period`() {
        val layout = PrivateHandLayout(MahjongTileSize.BASE)
        val inputs = transforms(firstId to transform(0.0))
        layout.update(
            time = 0.0,
            standingOrder = listOf(firstId),
            drawnId = null,
            inputs = inputs,
            releaseHand = false,
        )

        val grace = layout.update(
            time = 1.0,
            standingOrder = listOf(firstId),
            drawnId = null,
            inputs = emptyMap(),
            releaseHand = false,
        )
        val expired = layout.update(
            time = 4.0,
            standingOrder = listOf(firstId),
            drawnId = null,
            inputs = emptyMap(),
            releaseHand = false,
        )

        assertTrue(grace.containsKey(firstId))
        assertTrue(expired.isEmpty())
    }

    /** 清除會移除全部私人布局並重設時間，避免換桌後沿用舊牌張狀態。 */
    @Test
    fun `clear removes all private entries`() {
        val layout = PrivateHandLayout(MahjongTileSize.BASE)
        val inputs = transforms(firstId to transform(0.0))
        layout.update(
            time = 10.0,
            standingOrder = listOf(firstId),
            drawnId = null,
            inputs = inputs,
            releaseHand = false,
        )

        layout.clear()

        assertTrue(
            actual = layout.update(
                time = 0.0,
                standingOrder = emptyList(),
                drawnId = null,
                inputs = inputs,
                releaseHand = false,
            ).isEmpty(),
        )
    }

    /** 時間回退時仍以最後時間取樣，動畫不會倒退。 */
    @Test
    fun `time going backwards does not rewind animation`() {
        val layout = PrivateHandLayout(MahjongTileSize.BASE)
        val inputs = displayInputs(
            firstId to input(transform(0.0), motion = motion(transform(-1.0), transform(0.0))),
        )

        val later = layout.update(
            time = 3.0,
            standingOrder = listOf(firstId),
            drawnId = null,
            inputs = inputs,
            releaseHand = false,
        ).getValue(firstId)
        val earlier = layout.update(
            time = 1.0,
            standingOrder = listOf(firstId),
            drawnId = null,
            inputs = inputs,
            releaseHand = false,
        ).getValue(firstId)

        assertEquals(later, earlier)
    }

    /** 四個座位方向皆以相同牌距理牌，不假設牌列沿世界 X 軸。 */
    @Test
    fun `all seat directions retain their own row geometry`() {
        listOf(0.0f, 90.0f, 180.0f, 270.0f).forEach { yaw ->
            val step = MahjongTileSize.BASE.width + MahjongTileSize.BASE.padding
            val angle = yaw * PI / 180.0
            val first = transform(0.0).copy(yawDegrees = yaw)
            val second = TileDisplayTransform(
                position = DiceAnimationVector(cos(angle) * step, 0.0, sin(angle) * step),
                yawDegrees = yaw,
                poseDegrees = 0.0f,
            )
            val frame = PrivateHandLayout(MahjongTileSize.BASE).update(
                time = 0.0,
                standingOrder = listOf(secondId, firstId),
                drawnId = null,
                inputs = transforms(firstId to first, secondId to second),
                releaseHand = false,
            )
            assertEquals(second.position.x, frame.getValue(firstId).position.x, 0.000001)
            assertEquals(second.position.z, frame.getValue(firstId).position.z, 0.000001)
            assertEquals(first.position.x, frame.getValue(secondId).position.x, 0.000001)
            assertEquals(first.position.z, frame.getValue(secondId).position.z, 0.000001)
        }
    }

    /** 摸牌併入立牌時，先從獨立摸牌位出發，等原生位置到齊後仍抵達新格位。 */
    @Test
    fun `drawn merge remains continuous until new native positions arrive`() {
        val layout = PrivateHandLayout(MahjongTileSize.BASE)
        val old = transforms(firstId to transform(0.0), secondId to transform(1.5))
        layout.update(
            time = 0.0,
            standingOrder = listOf(firstId),
            drawnId = secondId,
            inputs = old,
            releaseHand = false,
        )
        val started = layout.update(
            time = 1.0,
            standingOrder = listOf(firstId, secondId),
            drawnId = null,
            inputs = old,
            releaseHand = false,
        )
        assertEquals(transform(1.5), started.getValue(secondId))
        val aligned = transforms(firstId to transform(-0.5), secondId to transform(0.5))
        layout.update(
            time = 2.0,
            standingOrder = listOf(firstId, secondId),
            drawnId = null,
            inputs = aligned,
            releaseHand = false,
        )
        // 剛加入立牌的牌以弧線插入，要等插入動畫播完。
        val finished = layout.update(
            time = 2.0 + MahjongTileMotionTimings.ROW_ARC_DURATION_TICKS,
            standingOrder = listOf(firstId, secondId),
            drawnId = null,
            inputs = aligned,
            releaseHand = false,
        )
        assertEquals(transform(0.5).position.x, finished.getValue(secondId).position.x, 0.000001)
        assertEquals(transform(-0.5).position.x, finished.getValue(firstId).position.x, 0.000001)
    }

    /** 舊幀交給 renderer 後，下一次布局更新不會回頭修改舊幀內容。 */
    @Test
    fun `published display frame is not mutated by the next update`() {
        val layout = PrivateHandLayout(MahjongTileSize.BASE)
        val inputs = transforms(firstId to transform(0.0), secondId to transform(1.0))
        val firstFrame = layout.update(
            time = 0.0,
            standingOrder = listOf(firstId, secondId),
            drawnId = null,
            inputs = inputs,
            releaseHand = false,
        )
        val saved = firstFrame.toMap()
        layout.update(
            time = 1.0,
            standingOrder = listOf(secondId, firstId),
            drawnId = null,
            inputs = inputs,
            releaseHand = false,
        )
        assertEquals(saved, firstFrame)
    }

    /** 一張牌離手時，只交接該張牌，其他立牌仍從私人位置補位。 */
    @Test
    fun `departing tile does not reset the rest of the private hand`() {
        val layout = PrivateHandLayout(MahjongTileSize.BASE)
        val old = transforms(firstId to transform(-1.0), secondId to transform(0.0), thirdId to transform(1.0))
        val before = layout.update(
            time = 0.0,
            standingOrder = listOf(thirdId, secondId, firstId),
            drawnId = null,
            inputs = old,
            releaseHand = false,
        )
        val discarded = transform(8.0).copy(poseDegrees = 90.0f)
        val next = transforms(firstId to discarded, secondId to transform(-0.5), thirdId to transform(0.5))
        val start = layout.update(
            time = 1.0,
            standingOrder = listOf(thirdId, secondId),
            drawnId = null,
            inputs = next,
            releaseHand = false,
        )
        assertEquals(before.getValue(thirdId), start.getValue(thirdId))
        assertEquals(before.getValue(firstId), start.getValue(firstId))
        val finished = layout.update(
            time = 6.0,
            standingOrder = listOf(thirdId, secondId),
            drawnId = null,
            inputs = next,
            releaseHand = false,
        )
        assertFalse(firstId in finished)
        assertEquals(transform(-0.5).position.x, finished.getValue(thirdId).position.x, 0.000001)
        assertEquals(transform(0.5).position.x, finished.getValue(secondId).position.x, 0.000001)
    }

    /** 共享呈現把離手的牌原地抬起後隱形時，本人從自己看到的格位往上抬，不先移到共享排列的格位；隱形後就不再顯示。 */
    @Test
    fun `a tile lifted away rises from its private slot and leaves once hidden`() {
        val layout = PrivateHandLayout(MahjongTileSize.BASE)
        val height = 0.25
        val old = transforms(firstId to transform(-1.0), secondId to transform(0.0), thirdId to transform(1.0))
        val before = layout.update(time = 0.0, standingOrder = listOf(thirdId, secondId, firstId), drawnId = null, inputs = old, releaseHand = false)
        val shared = transform(-1.0)
        val peak = shared.copy(position = shared.position.copy(y = shared.position.y + height))
        val lifted = input(target = peak, motion = motion(shared, peak).copy(spec = TileMotionAnimationSpec(durationTicks = 4, startPoseRotationDegrees = 0.0f, endPoseRotationDegrees = 0.0f)))
        val lifting = old + (firstId to lifted)

        layout.update(time = 0.0, standingOrder = listOf(thirdId, secondId, null), drawnId = null, inputs = lifting, releaseHand = false)
        val risen = layout.update(time = 4.0, standingOrder = listOf(thirdId, secondId, null), drawnId = null, inputs = lifting, releaseHand = false).getValue(firstId)

        val privateSlot = before.getValue(firstId)
        assertEquals(privateSlot.position.x, risen.position.x, 0.000001)
        assertEquals(privateSlot.position.z, risen.position.z, 0.000001)
        assertEquals(privateSlot.position.y + height, risen.position.y, 0.000001)
        val hidden = lifting + (firstId to lifted.copy(visible = false))
        assertFalse(firstId in layout.update(time = 4.5, standingOrder = listOf(thirdId, secondId, null), drawnId = null, inputs = hidden, releaseHand = false))
        val reappeared = lifting + (firstId to input(transform(5.0)))
        assertFalse(firstId in layout.update(time = 6.0, standingOrder = listOf(thirdId, secondId, null), drawnId = null, inputs = reappeared, releaseHand = false))
    }

    /** 原生交接的旋轉緩出設定必須保留，不能只有位置沿用原有曲線。 */
    @Test
    fun `handoff retains shared rotation easing`() {
        val layout = PrivateHandLayout(MahjongTileSize.BASE)
        val initial = transform(0.0)
        layout.update(
            time = 0.0,
            standingOrder = listOf(firstId),
            drawnId = null,
            inputs = transforms(firstId to initial),
            releaseHand = false,
        )
        val target = transform(4.0).copy(poseDegrees = 90.0f)
        val moving = input(
            target = target,
            motion = motion(initial, target).copy(
                spec = TileMotionAnimationSpec(
                    startPoseRotationDegrees = 0.0f,
                    endPoseRotationDegrees = 90.0f,
                    easeRotation = true,
                ),
            ),
        )
        layout.update(
            time = 0.0,
            standingOrder = emptyList(),
            drawnId = null,
            inputs = displayInputs(firstId to moving),
            releaseHand = false,
        )
        val frame = layout.update(
            time = 2.0,
            standingOrder = emptyList(),
            drawnId = null,
            inputs = displayInputs(firstId to moving),
            releaseHand = false,
        )
        assertEquals(moving.sample(2.0).poseDegrees, frame.getValue(firstId).poseDegrees)
    }

    /** 位置封包延後超過寬限時間時，也不能把減少張數前的座標誤認成新中心。 */
    @Test
    fun `delayed native positions never shift the cached row center`() {
        val layout = PrivateHandLayout(MahjongTileSize.BASE)
        val old = transforms(firstId to transform(-1.0), secondId to transform(0.0), thirdId to transform(1.0))
        layout.update(
            time = 0.0,
            standingOrder = listOf(firstId, secondId, thirdId),
            drawnId = null,
            inputs = old,
            releaseHand = false,
        )
        layout.update(
            time = 1.0,
            standingOrder = listOf(firstId, secondId),
            drawnId = null,
            inputs = old,
            releaseHand = false,
        )
        // 共享位置一直沒到時，本人排列依原本的牌排中心補位。
        val settled = layout.update(
            time = 20.0,
            standingOrder = listOf(firstId, secondId),
            drawnId = null,
            inputs = old,
            releaseHand = false,
        )
        assertEquals(transform(-0.5).position.x, settled.getValue(firstId).position.x, 0.000001)
        assertEquals(transform(0.5).position.x, settled.getValue(secondId).position.x, 0.000001)
    }

    /** 摸牌先收到合併位置、本人排列稍後才到時，牌排中心仍維持原位，摸到的牌留在摸牌位，之後以弧線插入。 */
    @Test
    fun `native merge arriving before snapshot does not move the row center`() {
        val layout = PrivateHandLayout(MahjongTileSize.BASE)
        layout.update(
            time = 0.0,
            standingOrder = listOf(firstId),
            drawnId = secondId,
            inputs = transforms(firstId to transform(0.0), secondId to transform(1.5)),
            releaseHand = false,
        )
        val aligned = transforms(firstId to transform(-0.5), secondId to transform(0.5))
        layout.update(
            time = 1.0,
            standingOrder = listOf(firstId),
            drawnId = secondId,
            inputs = aligned,
            releaseHand = false,
        )
        val waiting = layout.update(
            time = 10.0,
            standingOrder = listOf(firstId),
            drawnId = secondId,
            inputs = aligned,
            releaseHand = false,
        )
        assertEquals(transform(0.0).position.x, waiting.getValue(firstId).position.x, 0.000001)
        assertEquals(transform(1.5).position.x, waiting.getValue(secondId).position.x, 0.000001)
        layout.update(
            time = 11.0,
            standingOrder = listOf(firstId, secondId),
            drawnId = null,
            inputs = aligned,
            releaseHand = false,
        )
        val finished = layout.update(
            time = 11.0 + MahjongTileMotionTimings.ROW_ARC_DURATION_TICKS,
            standingOrder = listOf(firstId, secondId),
            drawnId = null,
            inputs = aligned,
            releaseHand = false,
        )
        assertEquals(transform(-0.5).position.x, finished.getValue(firstId).position.x, 0.000001)
        assertEquals(transform(0.5).position.x, finished.getValue(secondId).position.x, 0.000001)
    }

    /** 身分重複是壞資料，不得以 map 覆蓋方式偷偷產生另一份選牌對照。 */
    @Test
    fun `duplicate hand identity is not used for private mapping`() {
        val frame = PrivateHandLayout(MahjongTileSize.BASE).update(
            time = 0.0,
            standingOrder = listOf(firstId, firstId),
            drawnId = null,
            inputs = transforms(firstId to transform(0.0)),
            releaseHand = false,
        )
        assertTrue(frame.isEmpty())
    }

    /** 整手換成全新的牌時沒有舊位置可比，新牌全部立起且位置一致後，改用新的牌排中心。 */
    @Test
    fun `replaced hand adopts the new native row center`() {
        val layout = PrivateHandLayout(MahjongTileSize.BASE)
        val fourthId = Uuid.parse("00000000-0000-0000-0000-000000000004")
        layout.update(
            time = 0.0,
            standingOrder = listOf(firstId, secondId),
            drawnId = null,
            inputs = transforms(firstId to transform(-0.5), secondId to transform(0.5)),
            releaseHand = false,
        )
        layout.update(
            time = 1.0,
            standingOrder = listOf(thirdId, fourthId),
            drawnId = null,
            inputs = transforms(
                thirdId to transform(5.0).copy(poseDegrees = -90.0f),
                fourthId to transform(6.0).copy(poseDegrees = -90.0f),
            ),
            releaseHand = false,
        )
        val dealt = transforms(thirdId to transform(1.5), fourthId to transform(2.5))
        layout.update(time = 2.0, standingOrder = listOf(thirdId, fourthId), drawnId = null, inputs = dealt, releaseHand = false)
        val settled = layout.update(time = 20.0, standingOrder = listOf(thirdId, fourthId), drawnId = null, inputs = dealt, releaseHand = false)

        assertEquals(transform(1.5).position.x, settled.getValue(thirdId).position.x, 0.000001)
        assertEquals(transform(2.5).position.x, settled.getValue(fourthId).position.x, 0.000001)
    }

    /** 暗槓後嶺上牌還在王牌區時，留下的立牌不等嶺上牌落地，就依伺服器讓位後的位置移動。 */
    @Test
    fun `closed kan yields the standing tiles before the replacement lands`() {
        ClosedKanFixture.all().forEach { kan ->
            val layout = kan.settledBeforeKan()

            layout.update(time = 10.0, standingOrder = kan.after, drawnId = kan.replacement, inputs = kan.beforeInputs, releaseHand = false)
            layout.update(time = 11.0, standingOrder = kan.after, drawnId = kan.replacement, inputs = kan.yieldedBeforeLandingInputs, releaseHand = false)
            val settled = layout.update(time = 20.0, standingOrder = kan.after, drawnId = kan.replacement, inputs = kan.yieldedBeforeLandingInputs, releaseHand = false)

            kan.assertStandingYielded(settled)
        }
    }

    /** 暗槓後立牌只剩一張、嶺上牌晚到時，快照先到的順序下，每個座位與桌子朝向的留下立牌與嶺上牌最後都在伺服器讓位後的位置。 */
    @Test
    fun `closed kan keeps the yielded positions when the snapshot arrives first`() {
        ClosedKanFixture.all().forEach { kan ->
            val layout = kan.settledBeforeKan()

            layout.update(time = 10.0, standingOrder = kan.after, drawnId = kan.replacement, inputs = kan.beforeInputs, releaseHand = false)
            layout.update(time = 11.0, standingOrder = kan.after, drawnId = kan.replacement, inputs = kan.movedInputs, releaseHand = false)
            layout.update(time = 20.0, standingOrder = kan.after, drawnId = kan.replacement, inputs = kan.landedInputs, releaseHand = false)
            val settled = layout.update(time = 40.0, standingOrder = kan.after, drawnId = kan.replacement, inputs = kan.landedInputs, releaseHand = false)

            kan.assertYielded(settled)
        }
    }

    /** 暗槓後立牌只剩一張、嶺上牌晚到時，位置先到的順序下，每個座位與桌子朝向的留下立牌與嶺上牌最後都在伺服器讓位後的位置。 */
    @Test
    fun `closed kan keeps the yielded positions when positions arrive first`() {
        ClosedKanFixture.all().forEach { kan ->
            val layout = kan.settledBeforeKan()

            layout.update(time = 10.0, standingOrder = kan.before, drawnId = kan.beforeDrawn, inputs = kan.movedInputs, releaseHand = false)
            layout.update(time = 11.0, standingOrder = kan.after, drawnId = kan.replacement, inputs = kan.movedInputs, releaseHand = false)
            layout.update(time = 20.0, standingOrder = kan.after, drawnId = kan.replacement, inputs = kan.landedInputs, releaseHand = false)
            val settled = layout.update(time = 40.0, standingOrder = kan.after, drawnId = kan.replacement, inputs = kan.landedInputs, releaseHand = false)

            kan.assertYielded(settled)
        }
    }

    /**
     * 以實際桌面座標重現三組碰（其中一組已加槓）之後的暗槓：三張立牌與剛摸到的牌一起槓掉，立牌只剩一張，
     * 嶺上牌先蓋在王牌區、稍後才落到摸牌位。
     *
     * @property seatIndex 暗槓玩家的座位。
     * @property tableFacing 桌子的世界朝向。
     */
    private class ClosedKanFixture(
        private val seatIndex: Int,
        private val tableFacing: MahjongTableFacing,
    ) {
        /** 暗槓前的立牌：三張要槓的牌與一張留下的牌。 */
        val before: List<Uuid> = List(4) { Uuid.random() }

        /** 暗槓前剛摸到、會一起槓掉的牌。 */
        val beforeDrawn: Uuid = Uuid.random()

        /** 暗槓後留下的立牌。 */
        val after: List<Uuid> = listOf(before.last())

        /** 嶺上牌。 */
        val replacement: Uuid = Uuid.random()

        /** 暗槓前已有的三組碰，第一組已加槓。 */
        private val existingMelds: List<MahjongMeldTileGroup> = listOf(
            pon(type = MeldType.AddedKan, direction = RelativeDirection.Left, tileCount = 4),
            pon(type = MeldType.Pon, direction = RelativeDirection.Across, tileCount = 3),
            pon(type = MeldType.Pon, direction = RelativeDirection.Right, tileCount = 3),
        )

        /** 新的暗槓。 */
        private val closedKan: MahjongMeldTileGroup = (before.dropLast(1) + beforeDrawn).let { tiles ->
            MahjongMeldTileGroup(
                type = MeldType.ClosedKan,
                tileIds = tiles,
                calledTileId = null,
                sourceDirection = RelativeDirection.Self,
                allTilesFaceDown = false,
                faceDownTileIds = setOf(tiles.first(), tiles.last()),
            )
        }

        /** 嶺上牌還在王牌區時的位置。 */
        private val replacementInWall = TileDisplayTransform(
            position = DiceAnimationVector(0.5, 1.1, 0.5),
            yawDegrees = 0.0f,
            poseDegrees = FACE_DOWN_DEGREES,
        )

        /** 暗槓前伺服器擺好的立牌與摸牌位，嶺上牌還在王牌區。 */
        val beforeInputs: Map<Uuid, TileDisplayInput> = handInputs(standing = before, drawnId = beforeDrawn, melds = existingMelds) +
            (replacement to TileDisplayInput(target = replacementInWall, motion = null, visible = true))

        /** 暗槓後伺服器已移好立牌與副露，嶺上牌還在王牌區。 */
        val movedInputs: Map<Uuid, TileDisplayInput> = closedKan.tileIds.associateWith {
            TileDisplayInput(target = replacementInWall.copy(poseDegrees = FACE_UP_DEGREES), motion = null, visible = true)
        } + handInputs(standing = after, drawnId = null, melds = existingMelds + closedKan) +
            (replacement to TileDisplayInput(target = replacementInWall, motion = null, visible = true))

        /** 嶺上牌落到摸牌位後。 */
        val landedInputs: Map<Uuid, TileDisplayInput> = movedInputs + expectedInputs()

        /** 伺服器已把留下的立牌移到嶺上牌落地後的位置，嶺上牌還在王牌區。 */
        val yieldedBeforeLandingInputs: Map<Uuid, TileDisplayInput> = movedInputs + expectedInputs().filterKeys { it != replacement }

        /** @return 暗槓前已穩定的私人布局。 */
        fun settledBeforeKan(): PrivateHandLayout = PrivateHandLayout(MahjongTileSize.BASE).apply {
            update(time = 0.0, standingOrder = before, drawnId = beforeDrawn, inputs = beforeInputs, releaseHand = false)
            update(time = 5.0, standingOrder = before, drawnId = beforeDrawn, inputs = beforeInputs, releaseHand = false)
        }

        /**
         * 確認留下的立牌與嶺上牌最後顯示在伺服器讓位後的位置。沒有被私人布局接管的牌以共享位置顯示。
         *
         * @param frame 私人布局最後一幀。
         */
        fun assertYielded(frame: Map<Uuid, TileDisplayTransform>) {
            val expected = expectedInputs()
            listOf(after.single(), replacement).forEach { id ->
                val target = expected.getValue(id).target.position
                val actual = frame[id]?.position ?: target
                assertEquals(target.x, actual.x, POSITION_TOLERANCE, "x of $id at seat $seatIndex facing $tableFacing")
                assertEquals(target.z, actual.z, POSITION_TOLERANCE, "z of $id at seat $seatIndex facing $tableFacing")
            }
        }

        /**
         * 確認留下的立牌顯示在伺服器讓位後的位置。沒有被私人布局接管時以共享位置顯示。
         *
         * @param frame 私人布局最後一幀。
         */
        fun assertStandingYielded(frame: Map<Uuid, TileDisplayTransform>) {
            val id = after.single()
            val target = expectedInputs().getValue(id).target.position
            val actual = frame[id]?.position ?: target
            assertEquals(target.x, actual.x, POSITION_TOLERANCE, "x at seat $seatIndex facing $tableFacing")
            assertEquals(target.z, actual.z, POSITION_TOLERANCE, "z at seat $seatIndex facing $tableFacing")
        }

        /** @return 暗槓後伺服器擺好的立牌與嶺上牌。 */
        private fun expectedInputs(): Map<Uuid, TileDisplayInput> = handInputs(standing = after, drawnId = replacement, melds = existingMelds + closedKan)

        /**
         * 依伺服器的擺法算出立牌與摸牌位的共享終點。
         *
         * @param standing 立牌。
         * @param drawnId 摸牌位的牌。沒有時為 null。
         * @param melds 用來算讓位的副露。
         * @return 各牌的原生輸入。
         */
        private fun handInputs(
            standing: List<Uuid>,
            drawnId: Uuid?,
            melds: List<MahjongMeldTileGroup>,
        ): Map<Uuid, TileDisplayInput> {
            val shift = MahjongPlayerAreaLayout.handShift(
                tileLayout = TableTileLayoutProfile.STANDARD,
                wallClearance = null,
                otherSeatTiles = MahjongSeatAreaObstacles.EMPTY,
                melds = melds,
                setAsideTileCount = 0,
                standingTileCount = standing.size,
                playerCount = 4,
            )
            val standingInputs = PublicHandOrder.arrange(standing).mapIndexed { orderIndex, id ->
                id to MahjongTileTableLayout.handPlacement(
                    controllerX = 0,
                    controllerY = 0,
                    controllerZ = 0,
                    tableFacing = tableFacing,
                    seatLayout = SEAT_LAYOUT,
                    tileLayout = TableTileLayoutProfile.STANDARD,
                    seatIndex = seatIndex,
                    handSize = standing.size,
                    tileIndex = standing.size - 1 - orderIndex,
                    handShift = shift,
                ).toStandingInput()
            }
            val drawnInput = drawnId?.let { id ->
                id to MahjongTileTableLayout.drawnTilePlacement(
                    controllerX = 0,
                    controllerY = 0,
                    controllerZ = 0,
                    tableFacing = tableFacing,
                    seatLayout = SEAT_LAYOUT,
                    tileLayout = TableTileLayoutProfile.STANDARD,
                    seatIndex = seatIndex,
                    standingTileCount = standing.size,
                    handShift = shift,
                ).toStandingInput()
            }
            return (standingInputs + listOfNotNull(drawnInput)).toMap()
        }

        /**
         * 建立一組測試副露，第三張是鳴取的牌。
         *
         * @param type 副露種類。
         * @param direction 鳴取來源方向。
         * @param tileCount 牌張數。
         * @return 測試副露。
         */
        private fun pon(type: MeldType, direction: RelativeDirection, tileCount: Int): MahjongMeldTileGroup {
            val tiles = List(tileCount) { Uuid.random() }
            return MahjongMeldTileGroup(
                type = type,
                tileIds = tiles,
                calledTileId = tiles[2],
                sourceDirection = direction,
                allTilesFaceDown = false,
                faceDownTileIds = emptySet(),
            )
        }

        /** @return 直立牌的原生輸入。 */
        private fun MahjongTileWallPlacement.toStandingInput(): TileDisplayInput = TileDisplayInput(
            target = TileDisplayTransform(position = DiceAnimationVector(x, y, z), yawDegrees = yaw, poseDegrees = 0.0f),
            motion = null,
            visible = true,
        )

        /** 暗槓重現用的桌面設定。 */
        companion object {
            /** @return 四人桌每個座位與每個桌子朝向的暗槓重現。 */
            fun all(): List<ClosedKanFixture> = MahjongTableFacing.entries.flatMap { facing ->
                (0 until SEAT_LAYOUT.playerCount).map { seat -> ClosedKanFixture(seatIndex = seat, tableFacing = facing) }
            }

            /** 四人日麻的座位布局。 */
            val SEAT_LAYOUT: MahjongTableSeatLayout = MahjongTableSeatLayout.forPlayerCount(4)

            /** 牌面朝上平放的翻轉角。 */
            const val FACE_UP_DEGREES: Float = 90.0f

            /** 牌面朝下平放的翻轉角。 */
            const val FACE_DOWN_DEGREES: Float = -90.0f

            /** 座標比較容許誤差。 */
            const val POSITION_TOLERANCE: Double = 0.000001
        }
    }

    /** 將牌張終點快速組成原生輸入資料。 */
    private fun transforms(vararg values: Pair<Uuid, TileDisplayTransform>): Map<Uuid, TileDisplayInput> = values.associate { (id, target) ->
        id to input(target)
    }

    /** 將完整原生輸入資料組成布局更新所需的索引。 */
    private fun displayInputs(vararg values: Pair<Uuid, TileDisplayInput>): Map<Uuid, TileDisplayInput> = values.toMap()

    /** 建立單張可見牌的原生輸入。 */
    private fun input(target: TileDisplayTransform, motion: TileDisplayMotion? = null): TileDisplayInput = TileDisplayInput(
        target = target,
        motion = motion,
        visible = true,
    )

    /** 建立從指定起點前往終點的測試動畫。 */
    private fun motion(from: TileDisplayTransform, to: TileDisplayTransform): TileDisplayMotion = TileDisplayMotion(
        startedAt = 0L,
        spec = TileMotionAnimationSpec(
            startPoseRotationDegrees = from.poseDegrees,
            endPoseRotationDegrees = to.poseDegrees,
        ),
        startOffset = DiceAnimationVector(
            x = from.position.x - to.position.x,
            y = from.position.y - to.position.y,
            z = from.position.z - to.position.z,
        ),
        startYawOffset = from.yawDegrees - to.yawDegrees,
    )

    /**
     * 建立在 [startedAt] 開始、從手牌飛出去的測試動畫。
     *
     * @param startedAt 動畫開始的時間。
     * @return 測試動畫。
     */
    private fun flight(startedAt: Long): TileDisplayMotion = TileDisplayMotion(
        startedAt = startedAt,
        spec = TileMotionAnimationSpec(
            durationTicks = MahjongTileMotionTimings.DISCARD_FLIGHT_DURATION_TICKS,
            startPoseRotationDegrees = 0.0f,
            endPoseRotationDegrees = 90.0f,
        ),
        startOffset = DiceAnimationVector(-8.0 * (MahjongTileSize.BASE.width + MahjongTileSize.BASE.padding), 0.0, 0.0),
        startYawOffset = 0.0f,
    )

    /** 蓋著的牌（例如還在牌牆上）的翻轉角。 */
    private val faceDownDegrees: Float = -90.0f

    /**
     * 建立指定格位的直立牌，牌距採用牌寬加微小間距。
     *
     * @param slot 格位。
     * @param size 牌的大小。
     * @return 該格位的直立牌。
     */
    private fun transform(slot: Double, size: MahjongTileSize = MahjongTileSize.BASE): TileDisplayTransform = TileDisplayTransform(
        position = DiceAnimationVector(
            x = slot * (size.width + size.padding),
            y = 0.0,
            z = 0.0,
        ),
        yawDegrees = 0.0f,
        poseDegrees = 0.0f,
    )

    private companion object {
        /** 縮小牌桌的牌縮放倍率。 */
        const val SCALE = 0.8

        /** 遠長於任何一次理牌過渡的 tick 數，過了這段時間每張牌都已到位。 */
        const val SETTLED_AFTER_TICKS = 200.0
    }
}
