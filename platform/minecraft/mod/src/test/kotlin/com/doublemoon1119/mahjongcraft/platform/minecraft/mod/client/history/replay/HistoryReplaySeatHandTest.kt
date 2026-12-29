package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.replay

import com.doublemoon1119.mahjongcraft.logic.table.TilePose
import com.doublemoon1119.mahjongcraft.logic.tile.component.TileRegion
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.MahjongTileSize
import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.DiceAnimationVector
import com.doublemoon1119.mahjongcraft.platform.minecraft.history.HistoryReplayArrangement
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.scene.GuideSceneTile
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTilePose
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.ArrangedTile
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.MahjongTileWallPlacement
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.TileRowKey
import kotlin.math.round
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/** 驗證選某一家的視角時，那一家的手牌移到鏡頭前面，其他牌留在桌上。 */
class HistoryReplaySeatHandTest {
    /** 只有那一家立著的牌移過去並往後傾斜，捨牌與別家的手牌不變。 */
    @Test
    fun `only the viewed seat's standing tiles move`() {
        val arranged = mapOf(
            0 to arranged(0, TileRegion.HAND, seat = 1),
            1 to arranged(1, TileRegion.DRAWN, seat = 1),
            2 to arranged(2, TileRegion.DISCARD, seat = 1, pose = TilePose.FACE_UP),
            3 to arranged(3, TileRegion.HAND, seat = 2),
        )
        val hand = HistoryReplaySeatHand()
        val shown = hand.settle(arranged, frame(arranged, closeUpSeat = 1))

        assertTrue(hand.settled)
        assertEquals(listOf(1.0 + OFFSET.y, 1.0 + OFFSET.y, 1.0, 1.0), shown.map { it.y.rounded() })
        assertEquals(listOf(TILT, TILT, null, null), shown.map { it.poseDegrees })
    }

    /** 轉動鏡頭後手牌回到桌上立直，與原本的樣子相同。 */
    @Test
    fun `the hand returns to the table when the camera is turned`() {
        val arranged = mapOf(0 to arranged(0, TileRegion.HAND, seat = 1))
        val hand = HistoryReplaySeatHand()
        hand.settle(arranged, frame(arranged, closeUpSeat = 1))
        val shown = hand.settle(arranged, frame(arranged, closeUpSeat = null))

        assertTrue(hand.settled)
        assertEquals(0.0, hand.progress)
        assertEquals(tiles(arranged), shown)
    }

    /** 換成另一家時，原本那家的手牌先回到桌上，新的一家才移過來。 */
    @Test
    fun `another seat's hand comes after the previous one is back`() {
        val arranged = mapOf(0 to arranged(0, TileRegion.HAND, seat = 1), 1 to arranged(1, TileRegion.HAND, seat = 2))
        val hand = HistoryReplaySeatHand()
        hand.settle(arranged, frame(arranged, closeUpSeat = 1))

        val switching = hand.apply(tiles(arranged), frame(arranged, closeUpSeat = 2).copy(elapsed = 0.05.seconds)) { OFFSET }
        assertTrue(switching[0].y > 1.0)
        assertEquals(1.0, switching[1].y)
        assertFalse(hand.settled)

        val shown = hand.settle(arranged, frame(arranged, closeUpSeat = 2))
        assertEquals(listOf(1.0, 1.0 + OFFSET.y), shown.map { it.y.rounded() })
    }

    /** 選擇攤開手牌時，其他幾家的手牌在原位攤平，移到鏡頭前面的那一家仍然立著。 */
    @Test
    fun `laid hands stay on the table while the viewed hand stands`() {
        val arranged = mapOf(0 to arranged(0, TileRegion.HAND, seat = 1), 1 to arranged(1, TileRegion.HAND, seat = 2))
        val hand = HistoryReplaySeatHand()
        val straight = hand.settle(arranged, frame(arranged, closeUpSeat = 1).copy(handsLaid = true))
        assertEquals(listOf(TILT, 90f), straight.map { it.poseDegrees })

        val turned = hand.settle(arranged, frame(arranged, closeUpSeat = null).copy(handsLaid = true))
        assertEquals(listOf<Float?>(90f, 90f), turned.map { it.poseDegrees })
    }

    /** 移到鏡頭前面的手牌，桌上的樣子仍然立在原位。攤平的手牌在桌上也是攤平的。 */
    @Test
    fun `the look on the table ignores the camera`() {
        val arranged = mapOf(0 to arranged(0, TileRegion.HAND, seat = 1), 1 to arranged(1, TileRegion.HAND, seat = 2))
        val hand = HistoryReplaySeatHand()
        hand.settle(arranged, frame(arranged, closeUpSeat = 1).copy(handsLaid = true))

        val onTable = tiles(arranged).map(hand::onTable)

        assertEquals(tiles(arranged)[0].transform(), onTable[0])
        assertEquals(90f, onTable[1].poseDegrees)
    }

    /** 直接換到另一步時，新的手牌馬上在鏡頭前面，已經不在手上的牌馬上在桌上。 */
    @Test
    fun `jumping to another step does not move tiles across`() {
        val before = mapOf(0 to arranged(0, TileRegion.HAND, seat = 1), 1 to arranged(1, TileRegion.HAND, seat = 1))
        val after = mapOf(0 to arranged(0, TileRegion.HAND, seat = 1), 1 to arranged(1, TileRegion.DISCARD, seat = 1, pose = TilePose.FACE_UP))
        val hand = HistoryReplaySeatHand()
        hand.settle(before, frame(before, closeUpSeat = 1))
        hand.jump()

        val shown = hand.apply(tiles(after), frame(after, closeUpSeat = 1)) { OFFSET }

        assertEquals(listOf(1.0 + OFFSET.y, 1.0), shown.map { it.y.rounded() })
    }

    /** 那一家攤牌後沒有立著的牌時，手牌回到桌上。 */
    @Test
    fun `a revealed hand returns to the table`() {
        val standing = mapOf(0 to arranged(0, TileRegion.HAND, seat = 1))
        val revealed = mapOf(0 to arranged(0, TileRegion.HAND, seat = 1, pose = TilePose.FACE_UP))
        val hand = HistoryReplaySeatHand()
        hand.settle(standing, frame(standing, closeUpSeat = 1))

        val shown = hand.settle(revealed, frame(revealed, closeUpSeat = 1))

        assertEquals(tiles(revealed), shown)
    }

    /** 以同樣的條件前進到牌都停下。 */
    private fun HistoryReplaySeatHand.settle(arranged: Map<Int, ArrangedTile>, frame: HistoryReplaySeatHand.Frame): List<GuideSceneTile> = (1..SETTLING_FRAMES).fold(emptyList()) { _, _ -> apply(tiles(arranged), frame) { OFFSET } }

    /** 捨去移動剩下的極小距離。 */
    private fun Double.rounded(): Double = round(this * ROUNDING) / ROUNDING

    /**
     * 一幀的條件，每一幀經過半秒。
     *
     * @param arranged 擺好的牌桌。
     * @param closeUpSeat 手牌要移到鏡頭前面的那一家。
     * @return 條件。
     */
    private fun frame(arranged: Map<Int, ArrangedTile>, closeUpSeat: Int?): HistoryReplaySeatHand.Frame = HistoryReplaySeatHand.Frame(
        arranged = arranged,
        tileSize = MahjongTileSize.BASE,
        closeUpSeat = closeUpSeat,
        handsLaid = false,
        tilt = TILT,
        elapsed = 0.5.seconds,
        ticks = 10.0,
    )

    /**
     * 建立一張擺好的牌。
     *
     * @param index 局內牌索引。
     * @param region 所在區域。
     * @param seat 所屬玩家的初始座位。
     * @param pose 姿態。
     * @return 擺好的牌。
     */
    private fun arranged(index: Int, region: TileRegion, seat: Int, pose: TilePose = TilePose.UPRIGHT): ArrangedTile = ArrangedTile(
        tileId = HistoryReplayArrangement.tileId(index),
        row = TileRowKey(region, HistoryReplayArrangement.playerId(seat), null),
        orderInRow = index,
        placement = MahjongTileWallPlacement(index.toDouble(), 1.0, 0.0, 0f),
        pose = pose,
    )

    /**
     * 依擺放建立場景中的牌。
     *
     * @param arranged 擺好的牌桌。
     * @return 場景中的牌。
     */
    private fun tiles(arranged: Map<Int, ArrangedTile>): List<GuideSceneTile> = arranged.map { (index, tile) ->
        GuideSceneTile(
            assetKey = null,
            x = tile.placement.x,
            y = tile.placement.y,
            z = tile.placement.z,
            yaw = tile.placement.yaw,
            pose = if (tile.pose == TilePose.UPRIGHT) MahjongTilePose.STANDING else MahjongTilePose.FACE_UP,
            key = index,
        )
    }

    private companion object {
        /** 手牌往後傾斜的角度。 */
        const val TILT: Float = 45f

        /** 足以讓牌停下的幀數。 */
        const val SETTLING_FRAMES: Int = 10

        /** 比較位置時保留到小數第三位。 */
        const val ROUNDING: Double = 1000.0

        /** 整排手牌移動多少。 */
        val OFFSET: DiceAnimationVector = DiceAnimationVector(x = 0.0, y = 0.5, z = 1.0)
    }
}
