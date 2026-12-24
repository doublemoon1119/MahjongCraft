package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.motion

import com.doublemoon1119.mahjongcraft.logic.table.TilePose
import com.doublemoon1119.mahjongcraft.logic.tile.component.TileRegion
import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.AnimationStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.MahjongTileSize
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.ArrangedTile
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.MahjongTileWallPlacement
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.TileRowKey
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

/** 驗證移牌與收起攤開的手牌在同一步時的先後。 */
class TableStepMotionStagesTest {
    /** 測試玩家。 */
    private val player = Uuid.random()

    /** 移到贏家面前的牌。 */
    private val wonTile = Uuid.random()

    /** 贏家的一張立牌。 */
    private val handTile = Uuid.random()

    /** 立牌。 */
    private val hand = TileRowKey(TileRegion.HAND, player, null)

    /** 移出區。 */
    private val area = TileRowKey(TileRegion.SET_ASIDE, player, "test:won")

    /** 攤開的手牌等和牌張落定才蓋起來，移牌期間讓位時也維持攤開。 */
    @Test
    fun `a revealed hand is put away after the set aside tile has landed`() {
        val previous = arrangement(arranged(wonTile, TileRowKey(TileRegion.MELD, player, "0"), 5.0), arranged(handTile, hand, 0.0))
        val next = arrangement(arranged(wonTile, area, 8.0), arranged(handTile, hand, 1.0, TilePose.FACE_DOWN))

        val stages = TableStepMotionStages.plan(previous, next)

        assertEquals(listOf(TileMotionKind.FLIGHT, TileMotionKind.SLIDE), stages.first.map { it.kind })
        assertEquals(TilePose.FACE_UP, stages.first.single { it.tileId == handTile }.toPose)
        val concealing = stages.stages.last().single()
        assertEquals(handTile to TileMotionKind.TURN, concealing.tileId to concealing.kind)
        val firstDuration = TableStepMotionPlanner.stepDurationTicks(stages.first)
        assertEquals(firstDuration + TableStepMotionPlanner.durationTicks(concealing), stages.durationTicks)
        val steps = stages.steps(startGameTime = 100L, size = MahjongTileSize(width = 0.1, height = 0.15, depth = 0.08, padding = 0.0))
        val waits = steps.getValue(handTile).filterIsInstance<AnimationStep.WaitUntil>().map { it.gameTime }
        assertEquals(100L + firstDuration, waits.last())
    }

    /** 沒有牌移入移出區，或手牌本來就沒有攤開時只有一段，與單獨規劃相同。 */
    @Test
    fun `other steps keep a single stage`() {
        val meld = TileRowKey(TileRegion.MELD, player, "0")
        val revealed = arrangement(arranged(wonTile, meld, 5.0), arranged(handTile, hand, 0.0))
        val concealed = arrangement(arranged(wonTile, meld, 5.0), arranged(handTile, hand, 0.0, TilePose.FACE_DOWN))
        val standing = arrangement(arranged(wonTile, meld, 5.0), arranged(handTile, hand, 0.0, TilePose.UPRIGHT))
        val movedWhileStanding = arrangement(arranged(wonTile, area, 8.0), arranged(handTile, hand, 1.0, TilePose.UPRIGHT))

        listOf(revealed to concealed, standing to movedWhileStanding, null to movedWhileStanding).forEach { (previous, next) ->
            assertEquals(listOf(TableStepMotionPlanner.plan(previous, next)), TableStepMotionStages.plan(previous, next).stages)
        }
    }

    /** 以牌識別碼索引擺放。 */
    private fun arrangement(vararg tiles: ArrangedTile): Map<Uuid, ArrangedTile> = tiles.associateBy { it.tileId }

    /** 建立一張擺放在 [x] 的牌。 */
    private fun arranged(tileId: Uuid, row: TileRowKey, x: Double, pose: TilePose = TilePose.FACE_UP) = ArrangedTile(tileId, row, 0, MahjongTileWallPlacement(x, 0.0, 0.0, 0f), pose)
}
