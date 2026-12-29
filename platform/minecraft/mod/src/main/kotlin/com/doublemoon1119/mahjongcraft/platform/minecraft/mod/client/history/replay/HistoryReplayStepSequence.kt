package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.replay

import com.doublemoon1119.mahjongcraft.logic.table.TilePose
import com.doublemoon1119.mahjongcraft.logic.tile.component.TileRegion
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.motion.TileAnimationSample
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.motion.rotationDegrees
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.ArrangedTile
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.MahjongTileWallPlacement
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.TileLean

/**
 * 回放往後一步時依序播放的幾段動畫，與對局中一筆交易分成幾段呈現時相同：前一段的牌動完，下一段才開始。
 *
 * 整步只有一段時與單獨播放那一段相同。位置與整步結束時不同、目前這一段又沒有動作的牌，停在目前這一段開始時的位置；
 * 那時還不在桌上的牌不畫。只在中間出現、整步結束時已經不在桌上的牌，在它還在桌上的段落照常畫出。
 *
 * @property roundNumber 局序號。
 * @property toStep 動畫結束時的步數。
 * @param segments 依序播放的段落，至少一段。每一段的開始擺放是前一段的結束擺放。
 * @param calls 宣告語音，依 [segments] 中的段落位置，在那一段開始時播放。那一段沒有動作時改在下一個有動作的段落開始時播放。
 */
internal class HistoryReplayStepSequence(
    val roundNumber: Int,
    val toStep: Int,
    segments: List<HistoryReplayAnimation>,
    calls: Map<Int, List<HistoryReplaySound>> = emptyMap(),
) {
    /** 有動作的段落在傳入清單中的位置。全部沒有動作時保留最後一段，讓攤牌與特效的時間照常計算。 */
    private val activeIndexes: List<Int> = segments.indices.filter { segments[it].durationTicks > 0 }.ifEmpty { listOf(segments.lastIndex) }

    /** 有動作的段落。 */
    private val segments: List<HistoryReplayAnimation> = activeIndexes.map(segments::get)

    /** 還沒播放的宣告語音，依有動作的段落位置。 */
    private val pendingCalls: MutableMap<Int, List<HistoryReplaySound>> = calls.entries
        .sortedBy { it.key }
        .groupBy({ (segment, _) -> activeIndexes.indexOfFirst { it >= segment }.takeIf { it >= 0 } ?: activeIndexes.lastIndex }, { it.value })
        .mapValuesTo(mutableMapOf()) { it.value.flatten() }

    /** 整步結束時的擺放。 */
    private val final: Map<Int, ArrangedTile> = segments.last().after

    /** 目前播放的段落位置。 */
    private var current = 0

    /** 整步播完需要的 tick。 */
    val durationTicks: Double = this.segments.sumOf { it.durationTicks }

    /** 是否已經播完。 */
    val finished: Boolean
        get() = current >= segments.size || (current == segments.lastIndex && segments[current].finished)

    /** 目前播放的段落在傳入清單中的位置，播完時為最後一段。 */
    val segmentIndex: Int get() = activeIndexes[current.coerceAtMost(activeIndexes.lastIndex)]

    /** 任何一段有動作的牌，依局內牌索引。與對局中相同，動畫播放中這些牌不參與發光。 */
    val movingTiles: Set<Int> = this.segments.flatMapTo(mutableSetOf()) { it.movingTiles }

    /** 目前與之後的段落中有動作的牌，依局內牌索引。已經停在最後位置的牌不包含在內，整步播完時為空集合。 */
    val pendingTiles: Set<Int>
        get() = if (finished) emptySet() else segments.drop(current).flatMapTo(mutableSetOf()) { it.movingTiles }

    /**
     * 往前播放一段時間，一段播完時把剩下的時間接著給下一段。
     *
     * @param ticks 播放的 tick，可以有小數。
     * @return 這段時間內到了播放時刻的聲音。
     */
    fun advance(ticks: Double): List<HistoryReplaySound> {
        val sounds = mutableListOf<HistoryReplaySound>()
        var remaining = ticks
        while (current < segments.size) {
            val segment = segments[current]
            sounds += pendingCalls.remove(current).orEmpty()
            val before = segment.elapsedTicks
            sounds += segment.advance(remaining)
            remaining -= segment.elapsedTicks - before
            if (!segment.finished || current == segments.lastIndex) break
            current++
        }
        return sounds
    }

    /**
     * 某一家目前的揮手進度。
     *
     * @param initialSeatIndex 玩家的初始座位。
     * @return 揮手中為 0 到 1 之間的進度。沒有揮手或已經做完時為 0。
     */
    fun swingProgress(initialSeatIndex: Int): Float = segments.getOrNull(current)?.swingProgress(initialSeatIndex) ?: 0f

    /**
     * 胡牌特效在目前這一刻的進度。
     *
     * @return 每張和牌張的特效。還沒開始或已經結束時為空。
     */
    fun winEffects(): List<HistoryReplayWinEffectFrame> = segments.getOrNull(current)?.winEffects().orEmpty()

    /**
     * 這一刻要畫的牌的擺放：整步結束時的擺放，加上目前這一段結束時在桌上、整步結束時已經不在的牌。
     * 與對局中相同，牌在離開桌面的那一段一開始就不畫。
     *
     * @return 依局內牌索引的擺放。
     */
    fun placements(): Map<Int, ArrangedTile> {
        val segment = segments.getOrNull(current) ?: return final
        return segment.after.filterKeys { it !in final } + final
    }

    /** 目前這一段結束時的擺放，依局內牌索引。牌在這一段一開始就算在新的位置，與對局中相同。 */
    val arrangement: Map<Int, ArrangedTile> get() = segments.getOrNull(current)?.after ?: final

    /**
     * 有動作的牌在目前這一刻的樣子。
     *
     * @return 依局內牌索引的樣子：目前這一段有動作的牌照動畫；其他位置與整步結束時不同的牌停在這一段開始時的位置，
     *   這一段開始時還不在桌上、或這一段結束時已不在桌上的牌不畫。
     */
    fun samples(): Map<Int, TileAnimationSample> {
        val segment = segments.getOrNull(current) ?: return emptyMap()
        val playing = segment.samples()
        val resting = (placements().keys + movingTiles - playing.keys).mapNotNull { index ->
            val start = segment.before[index]
            when {
                // 這一段結束時不在桌上的牌（例如中途離開、最後又回來的牌）在這一段一開始就不畫。
                start == null || index !in segment.after -> index to HIDDEN
                start == final[index] -> null
                else -> index to TileAnimationSample(start.placement, start.pose.rotationDegrees, TileLean.NONE, invisible = false)
            }
        }.toMap()
        return resting + playing
    }

    /** 段落的判斷與不畫的牌。 */
    companion object {
        /**
         * 指定的牌離開手牌的段落，也就是用這些牌宣告的那一段。
         *
         * @param tiles 宣告直接涉及的牌，依局內牌索引。
         * @param arrangements 依序的擺放：第一段開始前，之後是每一段結束時。
         * @return 段落位置。沒有牌離開手牌時為第一段。
         */
        fun segmentLeavingHand(tiles: List<Int>, arrangements: List<Map<Int, ArrangedTile>>): Int = arrangements.zipWithNext()
            .indexOfFirst { (from, to) -> tiles.any { from[it].isInHand() && !to[it].isInHand() } }
            .coerceAtLeast(0)

        /**
         * 牌是否在手牌中，包含剛摸進的牌。
         *
         * @return 在手牌中時為 true。
         */
        private fun ArrangedTile?.isInHand(): Boolean = this?.row?.region == TileRegion.HAND || this?.row?.region == TileRegion.DRAWN

        /** 還不在桌上的牌：不畫，位置不使用。 */
        private val HIDDEN = TileAnimationSample(MahjongTileWallPlacement(0.0, 0.0, 0.0, 0f), TilePose.FACE_DOWN.rotationDegrees, TileLean.NONE, invisible = true)
    }
}
