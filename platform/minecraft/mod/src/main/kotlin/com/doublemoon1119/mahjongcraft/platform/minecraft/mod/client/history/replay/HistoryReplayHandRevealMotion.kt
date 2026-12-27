package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.replay

import com.doublemoon1119.mahjongcraft.logic.table.TilePose
import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.AnimationStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.MahjongTileSize
import com.doublemoon1119.mahjongcraft.platform.minecraft.history.HandReveal
import com.doublemoon1119.mahjongcraft.platform.minecraft.history.HistoryReplayHandReveals
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.celebration.HandRevealSteps
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.motion.MahjongTileMotionTimings
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.ArrangedTile

/**
 * 回放某一步開始攤牌的一家手牌。
 *
 * @property tiles 這一家要攤開的手牌，依局內牌索引，立牌在前、剛摸進的牌在最後。只倒和牌張時只有那一張。
 * @property reveal 攤牌方式。
 * @property flippedClosedKanTiles 和牌時在手牌倒下的同時翻開的暗槓牌，依局內牌索引，見 [HistoryReplayHandReveals.flippedClosedKanTiles]。
 *   不是和牌或沒有要翻開的暗槓時為空。
 */
internal data class HistoryReplayHandRevealMotion(
    val tiles: List<Int>,
    val reveal: HandReveal,
    val flippedClosedKanTiles: List<Int>,
) {
    /** 這一家攤牌時有動作的牌：手牌與翻開的暗槓。 */
    val animatedTiles: List<Int> get() = tiles + flippedClosedKanTiles

    /**
     * 照對局中同一套倒牌步驟展開每張牌的動作。
     *
     * @param before 這一步開始時的擺放。
     * @param after 這一步結束時的擺放，倒下或蓋下後的位置與姿態。
     * @param startTick 攤牌開始的 tick，例如這一步其他牌動完的時刻。
     * @param tileSize 這一局規則的桌上牌大小，決定翻開暗槓時抬起的高度。
     * @return 每張牌的動作與全部做完的 tick。
     */
    fun steps(before: Map<Int, ArrangedTile>, after: Map<Int, ArrangedTile>, startTick: Long, tileSize: MahjongTileSize): RevealSteps {
        val present = tiles.filter { it in before && it in after }
        fun startPose(index: Int): TilePose = before.getValue(index).pose
        val steps = mutableMapOf<Int, List<AnimationStep<TilePose>>>()
        val end = when (val reveal = reveal) {
            is HandReveal.Win -> {
                val flipped = flippedClosedKanTiles.filter { it in before }
                val timings = HandRevealSteps.winTimings(isTsumo = reveal.winningTile != null, flipsClosedKans = flipped.isNotEmpty())
                flipped.forEachIndexed { order, index ->
                    steps[index] = HandRevealSteps.closedKanFlip(before.getValue(index).placement, startTick + timings.handLaydown, tileSize, playSound = order == 0)
                }
                val standing = present.filter { it != reveal.winningTile }
                val soundIndex = HandRevealSteps.groupSoundIndex(standing.map(::startPose))
                standing.forEachIndexed { order, index ->
                    steps[index] = HandRevealSteps.reorder(after.getValue(index).placement, startTick + timings.reorder) +
                        HandRevealSteps.laydown(startPose(index), startTick + timings.handLaydown, playSound = order == soundIndex)
                }
                val winningTile = reveal.winningTile?.takeIf { it in present }
                val winningLaydown = timings.winningTileLaydown
                if (winningTile != null && winningLaydown != null) {
                    steps[winningTile] = HandRevealSteps.reorder(after.getValue(winningTile).placement, startTick + timings.reorder) +
                        HandRevealSteps.laydown(startPose(winningTile), startTick + winningLaydown, playSound = true)
                }
                startTick + timings.end
            }
            is HandReveal.WinningTile -> {
                val winningTile = reveal.winningTile
                val laydownStart = startTick + MahjongTileMotionTimings.WIN_WINNING_TILE_LAYDOWN_DELAY_TICKS
                if (winningTile in present) steps[winningTile] = HandRevealSteps.laydown(startPose(winningTile), laydownStart, playSound = true)
                laydownStart + MahjongTileMotionTimings.WIN_LAYDOWN_DURATION_TICKS
            }
            HandReveal.DrawRevealed -> {
                val soundIndex = HandRevealSteps.groupSoundIndex(present.map(::startPose))
                present.forEachIndexed { order, index ->
                    steps[index] = HandRevealSteps.reorder(after.getValue(index).placement, startTick + HandRevealSteps.DRAW_REORDER_TICK) +
                        HandRevealSteps.laydown(startPose(index), startTick + HandRevealSteps.DRAW_REVEAL_TICK, playSound = order == soundIndex)
                }
                startTick + HandRevealSteps.DRAW_REVEAL_TICK + MahjongTileMotionTimings.WIN_LAYDOWN_DURATION_TICKS
            }
            HandReveal.DrawConcealed -> {
                present.forEachIndexed { order, index ->
                    steps[index] = HandRevealSteps.conceal(startPose(index), startTick + HandRevealSteps.DRAW_REVEAL_TICK, playSound = order == present.size / 2)
                }
                startTick + HandRevealSteps.DRAW_REVEAL_TICK + MahjongTileMotionTimings.WIN_LAYDOWN_DURATION_TICKS
            }
        }
        return RevealSteps(steps.filterValues { it.isNotEmpty() }, end)
    }

    /**
     * 展開後的攤牌動作。
     *
     * @property steps 每張牌的動作，依局內牌索引。
     * @property endTick 全部做完的 tick。
     */
    data class RevealSteps(val steps: Map<Int, List<AnimationStep<TilePose>>>, val endTick: Long)
}
