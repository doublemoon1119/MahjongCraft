package com.doublemoon1119.mahjongcraft.platform.minecraft.settlement

import com.doublemoon1119.mahjongcraft.flow.common.game.model.ScoreRankingPresentation
import kotlin.math.roundToLong
import kotlin.uuid.Uuid

/** 流局與胡牌結算共用的純排行動畫計算。 */
object ScoreRankingAnimation {
    /** 將線性進度轉為 cubic ease-out，輸入與輸出皆限制於 0 至 1。 */
    fun easeOut(progress: Double): Double {
        val clamped = progress.coerceIn(0.0, 1.0)
        return 1.0 - (1.0 - clamped) * (1.0 - clamped) * (1.0 - clamped)
    }

    /** 依 [progress] 建立所有玩家當下的分數、變化量及連續排行位置。 */
    fun rows(presentation: ScoreRankingPresentation, progress: Double): List<AnimatedScoreRankingRow> {
        val eased = easeOut(progress)
        return presentation.players.map { player ->
            AnimatedScoreRankingRow(
                player = player,
                score = interpolate(player.previousScore.toLong(), player.currentScore.toLong(), eased).toInt(),
                delta = interpolate(0L, player.currentScore.toLong() - player.previousScore, eased),
                position = interpolate(player.previousRank.toDouble(), player.currentRank.toDouble(), eased),
            )
        }
    }

    /** 依連續排行位置取得呈現當下的一至多人名次，讓跨越多名時依序顯示中間名次。 */
    fun liveRanks(rows: List<AnimatedScoreRankingRow>): Map<Uuid, Int> = rows
        .sortedWith(compareBy<AnimatedScoreRankingRow> { it.position }.thenBy { it.player.previousRank })
        .mapIndexed { index, row -> row.player.playerId to index + 1 }
        .toMap()

    /** 以整數終點保證最後一幀精確收斂的線性插值。以 [Long] 計算，分數相差超出 [Int] 範圍時也不會溢位。 */
    private fun interpolate(start: Long, end: Long, progress: Double): Long = if (progress >= 1.0) {
        end
    } else {
        (start + (end - start) * progress).roundToLong()
    }

    /** 以雙精度保存排行列平滑位移的線性插值。 */
    private fun interpolate(start: Double, end: Double, progress: Double): Double = start + (end - start) * progress
}
