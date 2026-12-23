package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.motion

import com.doublemoon1119.mahjongcraft.logic.table.TilePose
import com.doublemoon1119.mahjongcraft.logic.tile.component.TileRegion
import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.AnimationStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.MahjongAnimationSounds
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.MahjongTileSize
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.path.SAMPLES_PER_TICK
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.MahjongTileWallPlacement
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.PassingLane
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.TileRowKey
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證規劃好的牌動作展開成的動畫步驟，與對局中牌實體播放的順序、時間和聲音相同。 */
class PlannedTileMotionStepsTest {
    /** 摸牌：原地抬起、隱形移到目的地、等一下再出現並落下，落地播放摸牌聲。 */
    @Test
    fun `draw lifts hides moves and drops with the draw sound`() {
        val motion = motion(TileMotionKind.DRAW, TileRegion.WALL, TileRegion.DRAWN, TilePose.FACE_DOWN, TilePose.UPRIGHT)
        val peakY = FROM.y + MahjongTileMotionTimings.DRAW_LIFT_HEIGHT
        val end = START + TableStepMotionPlanner.durationTicks(motion)

        assertEquals(
            expected = listOf(
                AnimationStep.WaitUntil(START),
                AnimationStep.Teleport(FROM.x, peakY, FROM.z, FROM.yaw),
                AnimationStep.Custom(TilePose.FACE_DOWN),
                AnimationStep.PlayMotion(
                    durationTicks = MahjongTileMotionTimings.DRAW_LIFT_DURATION_TICKS,
                    arcHeight = 0.0,
                    startOffsetX = 0.0,
                    startOffsetY = FROM.y - peakY,
                    startOffsetZ = 0.0,
                    startPoseRotationDegrees = -90.0f,
                    endPoseRotationDegrees = -90.0f,
                ),
                AnimationStep.SetInvisible(true),
                AnimationStep.Teleport(TO.x, TO.y, TO.z, TO.yaw),
                AnimationStep.Custom(TilePose.UPRIGHT),
                AnimationStep.WaitUntil(START + MahjongTileMotionTimings.DRAW_LIFT_DURATION_TICKS + MahjongTileMotionTimings.DRAW_SNAP_GAP_TICKS),
                AnimationStep.SetInvisible(false),
                AnimationStep.PlayMotion(
                    durationTicks = MahjongTileMotionTimings.DRAW_DROP_DURATION_TICKS,
                    arcHeight = 0.0,
                    startOffsetX = 0.0,
                    startOffsetY = MahjongTileMotionTimings.DRAW_LIFT_HEIGHT,
                    startOffsetZ = 0.0,
                    startPoseRotationDegrees = 0.0f,
                    endPoseRotationDegrees = 0.0f,
                ),
                AnimationStep.PlaySound(MahjongAnimationSounds.DRAW_TILE_LAND, 0.35f, 1.1f, end, end + MahjongAnimationSounds.EVENT_GRACE_TICKS),
            ),
            actual = PlannedTileMotionSteps.steps(motion, START, MahjongTileSize.BASE),
        )
    }

    /** 飛到牌河是一段拋物線，落地播放捨牌聲。飛到副露區播放副露聲。不播聲音時沒有聲音步驟。 */
    @Test
    fun `flights arc to the destination with the landing sound of the area`() {
        val discard = PlannedTileMotionSteps.steps(motion(TileMotionKind.FLIGHT, TileRegion.HAND, TileRegion.DISCARD, TilePose.UPRIGHT, TilePose.FACE_UP), START, MahjongTileSize.BASE)
        val meld = PlannedTileMotionSteps.steps(motion(TileMotionKind.FLIGHT, TileRegion.DISCARD, TileRegion.MELD, TilePose.FACE_UP, TilePose.FACE_UP), START, MahjongTileSize.BASE)
        val silent = PlannedTileMotionSteps.steps(motion(TileMotionKind.FLIGHT, TileRegion.HAND, TileRegion.DISCARD, TilePose.UPRIGHT, TilePose.FACE_UP), START, MahjongTileSize.BASE, playLandingSound = false)

        val flight = discard.filterIsInstance<AnimationStep.PlayMotion>().single()
        assertEquals(MahjongTileMotionTimings.DISCARD_ARC_HEIGHT, flight.arcHeight)
        assertEquals(FROM.x - TO.x, flight.startOffsetX)
        assertEquals(0.0f to 90.0f, flight.startPoseRotationDegrees to flight.endPoseRotationDegrees)
        assertEquals(MahjongAnimationSounds.TILE_DISCARD_LAND, discard.filterIsInstance<AnimationStep.PlaySound>().single().soundId)
        assertEquals(MahjongAnimationSounds.TILE_MELD_LAND, meld.filterIsInstance<AnimationStep.PlaySound>().single().soundId)
        assertTrue(silent.none { it is AnimationStep.PlaySound })
    }

    /** 立著越過其他牌的弧線往前傾。平移、翻面與直接擺放沒有落地聲。 */
    @Test
    fun `upright arcs lean and row moves are silent`() {
        val arc = PlannedTileMotionSteps.steps(motion(TileMotionKind.ARC, TileRegion.HAND, TileRegion.HAND, TilePose.UPRIGHT, TilePose.UPRIGHT), START, MahjongTileSize.BASE)
        val kinds = listOf(TileMotionKind.SLIDE, TileMotionKind.TURN, TileMotionKind.PLACE)

        val motion = arc.filterIsInstance<AnimationStep.PlayMotion>().single()
        assertTrue(motion.liftCarryLower)
        assertEquals(MahjongTileMotionTimings.ROW_ARC_LEAN_DEGREES, motion.leanDegrees)
        kinds.forEach { kind ->
            assertTrue(PlannedTileMotionSteps.steps(motion(kind, TileRegion.HAND, TileRegion.HAND, TilePose.UPRIGHT, TilePose.FACE_UP), START, MahjongTileSize.BASE).none { it is AnimationStep.PlaySound })
        }
    }

    /**
     * 分層越過其他牌的牌依層數起飛、原地升到這一層的高度，全部升起後才橫移，讓位完成後落下，落下的時間與規劃的時長一致。
     */
    @Test
    fun `a layered crossing lifts, waits for the others, carries and lowers`() {
        val layered = motion(TileMotionKind.ARC, TileRegion.HAND, TileRegion.HAND, TilePose.UPRIGHT, TilePose.UPRIGHT)
            .copy(crossingLayer = 1, rowTopCrossingLayer = 2)

        val steps = PlannedTileMotionSteps.steps(layered, START, MahjongTileSize.BASE)

        val waits = steps.filterIsInstance<AnimationStep.WaitUntil>().map { it.gameTime }
        assertEquals(
            expected = listOf(
                START,
                START + MahjongTileMotionTimings.rowCrossingTakeOffTick(1),
                START + MahjongTileMotionTimings.rowCrossingCarryStartTick(2),
                START + MahjongTileMotionTimings.rowCrossingLowerStartTick(2),
            ),
            actual = waits,
        )
        val (lift, carry, lower) = steps.filterIsInstance<AnimationStep.PlayMotion>()
        val height = MahjongTileMotionTimings.rowArcHeight(MahjongTileSize.BASE, 1)
        assertEquals(-height, lift.startOffsetY, 0.000001)
        assertTrue(carry.liftCarryLower)
        assertEquals(0.0, carry.arcHeight)
        assertEquals(height, lower.startOffsetY, 0.000001)
        assertEquals(
            expected = START + TableStepMotionPlanner.durationTicks(layered),
            actual = START + MahjongTileMotionTimings.rowCrossingLowerStartTick(2) + lower.durationTicks,
        )
    }

    /** 同一排有牌分層越過時，讓位的牌等它們都升起才平移，在它們開始落下時讓完。 */
    @Test
    fun `sliding waits until the layered tiles are up`() {
        val sliding = motion(TileMotionKind.SLIDE, TileRegion.HAND, TileRegion.HAND, TilePose.UPRIGHT, TilePose.UPRIGHT).copy(rowTopCrossingLayer = 2)

        val steps = PlannedTileMotionSteps.steps(sliding, START, MahjongTileSize.BASE)

        val carryStart = MahjongTileMotionTimings.rowCrossingCarryStartTick(2)
        assertEquals(START + carryStart, steps.filterIsInstance<AnimationStep.WaitUntil>().last().gameTime)
        assertEquals(MahjongTileMotionTimings.rowCrossingLowerStartTick(2) - carryStart, steps.filterIsInstance<AnimationStep.PlayMotion>().single().durationTicks)
    }

    /** 一步之中先離開、再讓位、最後摸牌落下。一起落到同一排的牌只有一張播放落地聲。 */
    @Test
    fun `a step starts each phase after the previous one and plays one sound per landing row`() {
        val discard = motion(TileMotionKind.FLIGHT, TileRegion.HAND, TileRegion.DISCARD, TilePose.UPRIGHT, TilePose.FACE_UP)
        val slide = motion(TileMotionKind.SLIDE, TileRegion.HAND, TileRegion.HAND, TilePose.UPRIGHT, TilePose.UPRIGHT)
        val melds = List(2) { motion(TileMotionKind.FLIGHT, TileRegion.HAND, TileRegion.MELD, TilePose.UPRIGHT, TilePose.FACE_UP) }

        val steps = PlannedTileMotionSteps.forStep(listOf(discard, slide) + melds, START, MahjongTileSize.BASE)

        assertEquals(AnimationStep.WaitUntil(START), steps.getValue(discard.tileId).first())
        assertEquals(AnimationStep.WaitUntil(START + MahjongTileMotionTimings.DISCARD_FLIGHT_DURATION_TICKS), steps.getValue(slide.tileId).first())
        assertEquals(1, melds.count { meld -> steps.getValue(meld.tileId).any { it is AnimationStep.PlaySound } })
    }

    /** 放到走道上：比照摸牌原地抬起、隱形移到走道上方，再背面朝上落下，落地播放摸牌聲。 */
    @Test
    fun `moving into the lane lifts, hides and drops face down like a draw`() {
        val motion = motion(TileMotionKind.INTO_LANE, TileRegion.HAND, TileRegion.SET_ASIDE, TilePose.UPRIGHT, TilePose.FACE_DOWN)
        val draw = motion.copy(kind = TileMotionKind.DRAW)

        val steps = PlannedTileMotionSteps.steps(motion, START, MahjongTileSize.BASE)

        assertEquals(PlannedTileMotionSteps.steps(draw, START, MahjongTileSize.BASE), steps)
        val (lift, drop) = steps.filterIsInstance<AnimationStep.PlayMotion>()
        assertEquals(TilePose.UPRIGHT.rotationDegrees, lift.startPoseRotationDegrees, "The tile keeps facing its owner while it rises.")
        assertEquals(0.0 to 0.0, lift.startOffsetX to lift.startOffsetZ)
        assertEquals(TilePose.FACE_DOWN.rotationDegrees, drop.startPoseRotationDegrees)
        assertEquals(TableStepMotionPlanner.durationTicks(draw), TableStepMotionPlanner.durationTicks(motion))
        assertEquals(listOf(MahjongAnimationSounds.DRAW_TILE_LAND), steps.filterIsInstance<AnimationStep.PlaySound>().map { it.soundId })
    }

    /** 放回手牌：比照摸牌，背面朝上原地抬起、隱形移到手牌位置上方，再直立落下，落地播放摸牌聲。 */
    @Test
    fun `moving out of the lane lifts, hides and drops upright like a draw`() {
        val motion = motion(TileMotionKind.OUT_OF_LANE, TileRegion.SET_ASIDE, TileRegion.HAND, TilePose.FACE_DOWN, TilePose.UPRIGHT)

        val steps = PlannedTileMotionSteps.steps(motion, START, MahjongTileSize.BASE)

        assertEquals(PlannedTileMotionSteps.steps(motion.copy(kind = TileMotionKind.DRAW), START, MahjongTileSize.BASE), steps)
        val (lift, drop) = steps.filterIsInstance<AnimationStep.PlayMotion>()
        assertEquals(TilePose.FACE_DOWN.rotationDegrees, lift.startPoseRotationDegrees)
        assertEquals(TilePose.UPRIGHT.rotationDegrees to TilePose.UPRIGHT.rotationDegrees, drop.startPoseRotationDegrees to drop.endPoseRotationDegrees)
        assertEquals(listOf(MahjongAnimationSounds.DRAW_TILE_LAND), steps.filterIsInstance<AnimationStep.PlaySound>().map { it.soundId })
    }

    /** 交給相鄰玩家：原地升起，在空中沿走道繞過兩條走道相交的桌角，到對方的走道上落下並播放副露聲；朝向只在桌角轉動。 */
    @Test
    fun `passing to a neighbour lifts, rounds the shared corner and drops`() {
        val from = MahjongTileWallPlacement(0.2, 1.0, LANE, 0.0f)
        val to = MahjongTileWallPlacement(-LANE, 1.0, 0.2, 90.0f)
        val motion = passMotion(from, to)

        val steps = PlannedTileMotionSteps.steps(motion, START, MahjongTileSize.BASE)

        val motions = steps.filterIsInstance<AnimationStep.PlayMotion>()
        val liftHeight = MahjongTileMotionTimings.PASS_LIFT_HEIGHT
        assertEquals(-liftHeight, motions.first().startOffsetY, TOLERANCE)
        assertEquals(liftHeight, motions.last().startOffsetY, TOLERANCE)
        assertEquals(TableStepMotionPlanner.durationTicks(motion), motions.sumOf { it.durationTicks })
        assertEquals(3, motions.size, "The tile rises, slides in one go and drops.")
        val airborne = airborne(motion)
        assertTrue(airborne.all { abs(it.y - (1.0 + liftHeight)) < TOLERANCE }, "The tile slides at one height in the air.")
        assertTrue(airborne.all { it.x <= 0.2 + TOLERANCE && it.z >= 0.2 - TOLERANCE }, "The tile rounds the corner between the two lanes.")
        assertTrue(airborne.filter { abs(it.z - LANE) < TOLERANCE }.all { abs(it.yaw.mod(360.0f)) < YAW_TOLERANCE }, "The tile keeps its yaw along its own lane.")
        assertEquals(to, steps.filterIsInstance<AnimationStep.Teleport>().last().let { MahjongTileWallPlacement(it.x, it.y, it.z, it.yaw) })
        val landing = START + TableStepMotionPlanner.durationTicks(motion)
        assertEquals(listOf(MahjongAnimationSounds.TILE_MELD_LAND to landing), steps.filterIsInstance<AnimationStep.PlaySound>().map { it.soundId to it.playAtGameTime })
    }

    /** 交給對家：與交給相鄰玩家同一個方向繞過兩個桌角，中間沿第三家的走道前進。 */
    @Test
    fun `passing across the table rounds two corners in one direction`() {
        val from = MahjongTileWallPlacement(0.2, 1.0, LANE, 0.0f)
        val to = MahjongTileWallPlacement(-0.2, 1.0, -LANE, 180.0f)
        val neighbour = passMotion(from, MahjongTileWallPlacement(-LANE, 1.0, 0.2, 90.0f))
        val across = passMotion(from, to)

        val airborne = airborne(across)

        val alongThirdLane = airborne.filter { abs(it.x + LANE) < TOLERANCE }
        assertTrue(alongThirdLane.isNotEmpty(), "The tile travels along the lane between the two players.")
        assertTrue(alongThirdLane.all { abs(it.yaw.mod(360.0f) - 90.0f) < YAW_TOLERANCE })
        assertTrue(airborne.none { it.x > 0.2 + TOLERANCE }, "Both groups circulate in the same direction.")
        assertTrue(TableStepMotionPlanner.durationTicks(across) > TableStepMotionPlanner.durationTicks(neighbour))
    }

    /** 交給另一側的相鄰玩家時從另一側的桌角繞過。 */
    @Test
    fun `passing to the other neighbour rounds the other corner`() {
        val from = MahjongTileWallPlacement(0.2, 1.0, LANE, 0.0f)
        val to = MahjongTileWallPlacement(LANE, 1.0, -0.2, 270.0f)

        val airborne = airborne(passMotion(from, to))

        assertTrue(airborne.all { it.x >= 0.2 - TOLERANCE && it.z >= -0.2 - TOLERANCE })
    }

    /** 縮小的牌：摸牌抬起、越過其他牌與翻牌抬起的高度都依牌的高度等比縮小，捨牌拋物線不變。 */
    @Test
    fun `lift heights follow the tile size`() {
        val size = MahjongTileSize.BASE.scaled(SCALE)
        val draw = PlannedTileMotionSteps.steps(motion(TileMotionKind.DRAW, TileRegion.WALL, TileRegion.DRAWN, TilePose.FACE_DOWN, TilePose.UPRIGHT), START, size)
        val arc = PlannedTileMotionSteps.steps(motion(TileMotionKind.ARC, TileRegion.HAND, TileRegion.HAND, TilePose.UPRIGHT, TilePose.UPRIGHT), START, size)
        val flight = PlannedTileMotionSteps.steps(motion(TileMotionKind.FLIGHT, TileRegion.HAND, TileRegion.DISCARD, TilePose.UPRIGHT, TilePose.FACE_UP), START, size)
        val flip = TileRevealFlipSteps.steps(FROM.x, FROM.y, FROM.z, FROM.yaw, size, soundGameTime = null)

        assertEquals(FROM.y + MahjongTileMotionTimings.DRAW_LIFT_HEIGHT * SCALE, draw.filterIsInstance<AnimationStep.Teleport>().first().y, TOLERANCE)
        assertEquals(MahjongTileMotionTimings.rowArcHeight(MahjongTileSize.BASE) * SCALE, arc.filterIsInstance<AnimationStep.PlayMotion>().single().arcHeight, TOLERANCE)
        assertEquals(MahjongTileMotionTimings.DISCARD_ARC_HEIGHT, flight.filterIsInstance<AnimationStep.PlayMotion>().single().arcHeight)
        assertEquals(FROM.y + TileRevealFlipSteps.LIFT_HEIGHT * SCALE, flip.filterIsInstance<AnimationStep.Teleport>().first().y, TOLERANCE)
    }

    /**
     * 交給其他玩家的牌在空中滑行時，逐格取樣的位置。
     *
     * @param motion 交給其他玩家的動作。
     * @return 從升到最高到開始落下之間的位置與朝向。
     */
    private fun airborne(motion: PlannedTileMotion): List<MahjongTileWallPlacement> {
        val steps = PlannedTileMotionSteps.steps(motion, START, MahjongTileSize.BASE)
        val first = START + MahjongTileMotionTimings.PASS_LIFT_DURATION_TICKS
        val last = START + TableStepMotionPlanner.durationTicks(motion) - MahjongTileMotionTimings.PASS_LIFT_DURATION_TICKS
        return (first * SAMPLES_PER_TICK..last * SAMPLES_PER_TICK).map { sample ->
            TileAnimationSampler.sample(steps, checkNotNull(motion.from), motion.toPose, sample.toDouble() / SAMPLES_PER_TICK).placement
        }
    }

    /**
     * 建立一個動作。
     *
     * @param kind 動作種類。
     * @param fromRegion 起點區域。
     * @param toRegion 終點區域。
     * @param fromPose 起點姿態。
     * @param toPose 終點姿態。
     * @return 動作。
     */
    private fun motion(kind: TileMotionKind, fromRegion: TileRegion, toRegion: TileRegion, fromPose: TilePose, toPose: TilePose): PlannedTileMotion = PlannedTileMotion(
        tileId = Uuid.random(),
        kind = kind,
        fromRow = TileRowKey(fromRegion, OWNER, null),
        toRow = TileRowKey(toRegion, OWNER, null),
        from = FROM,
        to = TO,
        fromPose = fromPose,
        toPose = toPose,
    )

    /**
     * 建立交給其他玩家的動作。
     *
     * @param from 起點走道上的位置。
     * @param to 終點走道上的位置。
     * @return 動作。
     */
    private fun passMotion(from: MahjongTileWallPlacement, to: MahjongTileWallPlacement): PlannedTileMotion = PlannedTileMotion(
        tileId = Uuid.random(),
        kind = TileMotionKind.PASS,
        fromRow = TileRowKey(TileRegion.SET_ASIDE, OWNER, PASSING_AREA),
        toRow = TileRowKey(TileRegion.SET_ASIDE, Uuid.random(), PASSING_AREA),
        from = from,
        to = to,
        fromPose = TilePose.FACE_DOWN,
        toPose = TilePose.FACE_DOWN,
        passingLane = PassingLane(0.0, 0.0),
    )

    /** 測試共用的位置與時間。 */
    private companion object {
        /** 動作開始的遊戲 tick。 */
        const val START = 100L

        /** 走道離桌心的距離。 */
        const val LANE = 1.1

        /** 正要交給其他玩家的牌區。 */
        const val PASSING_AREA = "test:passing"

        /** 牌原本的位置。 */
        val FROM = MahjongTileWallPlacement(1.0, 1.1, 2.0, 90.0f)

        /** 牌的目的地。 */
        val TO = MahjongTileWallPlacement(0.5, 1.0, 0.5, 0.0f)

        /** 牌列的主人。 */
        val OWNER: Uuid = Uuid.random()

        /** 縮小測試使用的牌縮放倍率。 */
        const val SCALE: Double = 0.8

        /** 浮點數比較的容許誤差。 */
        const val TOLERANCE: Double = 1e-9

        /** 朝向比較的容許誤差。 */
        const val YAW_TOLERANCE: Float = 1e-3f
    }
}
