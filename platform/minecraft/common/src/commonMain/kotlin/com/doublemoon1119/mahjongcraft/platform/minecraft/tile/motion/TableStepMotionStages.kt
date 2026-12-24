package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.motion

import com.doublemoon1119.mahjongcraft.logic.table.TilePose
import com.doublemoon1119.mahjongcraft.logic.tile.component.TileRegion
import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.AnimationStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.MahjongTileSize
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.ArrangedTile
import kotlin.uuid.Uuid

/**
 * 一步之中依序播放的動作，每一段在前一段全部播完後開始。
 *
 * 通常只有一段，與 [TableStepMotionPlanner.plan] 的結果相同。有牌移入移出區，同時攤開的手牌要收起來時分成兩段：先移牌，
 * 手牌與翻開的暗槓維持攤開；牌落定後才收起來。例如血戰到底的和牌張先移到贏家面前，手牌才蓋起來。
 *
 * @property stages 依播放順序排列的各段動作，至少一段。
 */
class TableStepMotionStages private constructor(val stages: List<List<PlannedTileMotion>>) {
    /** 第一段動作，牌在這一段移動到目的地。 */
    val first: List<PlannedTileMotion> get() = stages.first()

    /** 全部播完需要的時間（tick）。 */
    val durationTicks: Int get() = stages.sumOf(TableStepMotionPlanner::stepDurationTicks)

    /**
     * 展開各段的動畫步驟，見 [PlannedTileMotionSteps.forStep]。在好幾段都有動作的牌依序接續。
     *
     * @param startGameTime 第一段開始的絕對遊戲 tick。
     * @param size 桌上的牌大小。
     * @return 每張牌依序播放的步驟。
     */
    fun steps(startGameTime: Long, size: MahjongTileSize): Map<Uuid, List<AnimationStep<TilePose>>> {
        val steps = linkedMapOf<Uuid, List<AnimationStep<TilePose>>>()
        var start = startGameTime
        stages.forEach { motions ->
            PlannedTileMotionSteps.forStep(motions, start, size).forEach { (tileId, added) -> steps[tileId] = steps[tileId].orEmpty() + added }
            start += TableStepMotionPlanner.stepDurationTicks(motions)
        }
        return steps
    }

    /** 規劃各段動作。 */
    companion object {
        /** 收起來時要等移牌完成的區域。 */
        private val HELD_REGIONS = setOf(TileRegion.HAND, TileRegion.DRAWN, TileRegion.MELD)

        /**
         * 規劃這一步的各段動作。參數與 [TableStepMotionPlanner.plan] 相同。
         *
         * @param previous 這一步開始時的擺放。呈現端還沒有任何擺放時為 null。
         * @param next 這一步結束時的擺放。
         * @param excludedTileIds 由其他方式呈現、不規劃動作的牌。
         * @param dropsOnArrival 沒有先前位置的牌是否從目的地上方落下。
         * @return 各段動作。
         */
        fun plan(
            previous: Map<Uuid, ArrangedTile>?,
            next: Map<Uuid, ArrangedTile>,
            excludedTileIds: Set<Uuid> = emptySet(),
            dropsOnArrival: (Uuid) -> Boolean = { false },
        ): TableStepMotionStages {
            val stillRevealed = previous?.let { stillRevealed(it, next, excludedTileIds) }.orEmpty()
            if (stillRevealed.isEmpty()) return TableStepMotionStages(listOf(TableStepMotionPlanner.plan(previous, next, excludedTileIds, dropsOnArrival)))
            val moved = next + stillRevealed
            return TableStepMotionStages(
                stages = listOf(
                    TableStepMotionPlanner.plan(previous, moved, excludedTileIds, dropsOnArrival),
                    TableStepMotionPlanner.plan(moved, next, excludedTileIds),
                ),
            )
        }

        /**
         * 有牌移入移出區時，留在原排、從攤開變成其他姿態的牌在移牌期間的擺放：放在這一步結束時的位置，姿態維持攤開。
         *
         * @param previous 這一步開始時的擺放。
         * @param next 這一步結束時的擺放。
         * @param excludedTileIds 不規劃動作的牌。
         * @return 移牌期間仍攤開的牌。沒有牌移入移出區或沒有牌要收起來時為空。
         */
        private fun stillRevealed(previous: Map<Uuid, ArrangedTile>, next: Map<Uuid, ArrangedTile>, excludedTileIds: Set<Uuid>): Map<Uuid, ArrangedTile> {
            val setsAside = next.values.any { after ->
                after.tileId !in excludedTileIds && after.row.region == TileRegion.SET_ASIDE && previous[after.tileId]?.let { it.row != after.row } == true
            }
            if (!setsAside) return emptyMap()
            return next
                .filterValues { after ->
                    val before = previous[after.tileId]
                    after.tileId !in excludedTileIds &&
                        after.row.region in HELD_REGIONS &&
                        before?.row == after.row &&
                        before.pose == TilePose.FACE_UP &&
                        after.pose != TilePose.FACE_UP
                }
                .mapValues { (_, after) -> after.copy(pose = TilePose.FACE_UP) }
        }
    }
}
